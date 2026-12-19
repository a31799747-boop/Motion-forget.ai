package com.example.export

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.view.Surface
import com.example.data.AspectRatioMode
import com.example.data.ExportArtifact
import com.example.data.ExportResolution
import com.example.data.MotionProject
import com.example.data.MotionScene
import com.example.engine.StageRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt

private const val TAG = "Mp4VideoExporter"

class Mp4VideoExporter(private val context: Context) {

    suspend fun exportProjectToMp4(
        project: MotionProject,
        scenes: List<MotionScene>,
        storyboardBitmaps: Map<String, Bitmap>,
        voiceoverWavFile: File?,
        onProgress: (Float, String) -> Unit
    ): ExportArtifact = withContext(Dispatchers.Default) {
        require(scenes.isNotEmpty()) { "Add at least one scene before exporting." }

        val targetRes = project.resolutionEnum
        val aspect = project.aspectRatioEnum
        val fps = if (project.fps in listOf(24, 30, 60)) project.fps else 30

        val (rawW, rawH) = computeDimensions(targetRes, aspect)
        val (encW, encH) = clampToEncoderCapabilities(rawW, rawH)
        val bitrate = when (targetRes) {
            ExportResolution.RES_4K -> 16_000_000
            ExportResolution.RES_1080P -> 8_000_000
            ExportResolution.RES_720P -> 4_500_000
        }

        val exportDir = File(context.filesDir, "exports").apply { mkdirs() }
        val safeName = project.title
            .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            .take(36)
            .ifEmpty { "motionforge" }
        val outFile = File(exportDir, "${safeName}_${System.currentTimeMillis()}.mp4")

        val totalFrames = scenes.sumOf { ((it.durationSec.coerceIn(1.0, 30.0)) * fps).roundToInt().coerceAtLeast(1) }
        var renderedFrames = 0

        onProgress(0.02f, "Initializing ${encW}x${encH} @ ${fps}fps H.264 encoder...")

        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var inputSurface: Surface? = null
        var muxerStarted = false

        try {
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, encW, encH).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }

            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            inputSurface = codec.createInputSurface()
            codec.start()

            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val bufferInfo = MediaCodec.BufferInfo()
            var trackIndex = -1
            val frameDurationUs = 1_000_000L / fps
            var ptsUs = 0L

            fun drainEncoder(endOfStream: Boolean) {
                val activeCodec = codec ?: return
                if (endOfStream) {
                    activeCodec.signalEndOfInputStream()
                }
                while (true) {
                    val outIndex = activeCodec.dequeueOutputBuffer(bufferInfo, 10_000L)
                    when {
                        outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) break
                        }
                        outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            check(!muxerStarted) { "Encoder output format changed twice" }
                            trackIndex = muxer!!.addTrack(activeCodec.outputFormat)
                            muxer!!.start()
                            muxerStarted = true
                        }
                        outIndex >= 0 -> {
                            val encodedData = activeCodec.getOutputBuffer(outIndex)
                                ?: throw RuntimeException("Encoder output buffer $outIndex was null")
                            if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                                bufferInfo.size = 0
                            }
                            if (bufferInfo.size != 0) {
                                check(muxerStarted) { "Muxer has not started" }
                                encodedData.position(bufferInfo.offset)
                                encodedData.limit(bufferInfo.offset + bufferInfo.size)
                                muxer!!.writeSampleData(trackIndex, encodedData, bufferInfo)
                            }
                            activeCodec.releaseOutputBuffer(outIndex, false)
                            if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                                break
                            }
                        }
                    }
                }
            }

            scenes.forEachIndexed { sceneIdx, scene ->
                val sceneFrames = ((scene.durationSec.coerceIn(1.0, 30.0)) * fps).roundToInt().coerceAtLeast(1)
                val sceneBmp = storyboardBitmaps[scene.id]
                for (f in 0 until sceneFrames) {
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    val tNorm = if (sceneFrames <= 1) 0f else f.toFloat() / (sceneFrames - 1).toFloat()

                    val canvas: Canvas = inputSurface.lockCanvas(null)
                    try {
                        StageRenderer.renderFrame(
                            canvas = canvas,
                            width = encW,
                            height = encH,
                            scene = scene,
                            normalizedTime = tNorm,
                            showGrid = true,
                            showOnionSkin = false,
                            selectedJoint = null,
                            storyboardBitmap = sceneBmp,
                            showSubtitles = true
                        )
                    } finally {
                        inputSurface.unlockCanvasAndPost(canvas)
                    }

                    // Surface timestamps are driven by presentation loop; drain available packets
                    drainEncoder(false)
                    ptsUs += frameDurationUs
                    renderedFrames++
                    if (renderedFrames % 6 == 0 || renderedFrames == totalFrames) {
                        val frac = (renderedFrames.toFloat() / totalFrames.toFloat()).coerceIn(0.05f, 0.94f)
                        onProgress(frac, "Rendering Scene ${sceneIdx + 1}/${scenes.size} ($renderedFrames/$totalFrames frames)")
                    }
                }
            }

            onProgress(0.96f, "Finalizing MP4 container...")
            drainEncoder(true)
        } finally {
            try {
                inputSurface?.release()
            } catch (_: Exception) {
            }
            try {
                codec?.stop()
                codec?.release()
            } catch (_: Exception) {
            }
            try {
                if (muxerStarted) muxer?.stop()
                muxer?.release()
            } catch (_: Exception) {
            }
        }

        val mediaUri = saveToMediaStore(outFile, project.title)
        onProgress(1.0f, "Export complete (${encW}x${encH})")

        ExportArtifact(
            id = UUID.randomUUID().toString(),
            title = project.title,
            resolutionLabel = "${encW}x${encH} (${targetRes.label})",
            fps = fps,
            aspectRatio = aspect.label,
            durationSec = scenes.sumOf { it.durationSec },
            filePath = outFile.absolutePath,
            mediaStoreUri = mediaUri,
            fileSizeBytes = outFile.length(),
            voiceoverWavPath = voiceoverWavFile?.takeIf { it.exists() }?.absolutePath
        )
    }

    private fun computeDimensions(res: ExportResolution, aspect: AspectRatioMode): Pair<Int, Int> {
        val longEdge = res.longEdge
        val (w, h) = when (aspect) {
            AspectRatioMode.RATIO_16_9 -> longEdge to (longEdge * 9f / 16f).roundToInt()
            AspectRatioMode.RATIO_9_16 -> (longEdge * 9f / 16f).roundToInt() to longEdge
            AspectRatioMode.RATIO_1_1 -> {
                val sq = when (res) {
                    ExportResolution.RES_4K -> 2160
                    ExportResolution.RES_1080P -> 1080
                    ExportResolution.RES_720P -> 720
                }
                sq to sq
            }
        }
        return align16(w) to align16(h)
    }

    private fun clampToEncoderCapabilities(targetW: Int, targetH: Int): Pair<Int, Int> {
        try {
            val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            val info = list.codecInfos.firstOrNull {
                it.isEncoder && it.supportedTypes.any { t -> t.equals(MediaFormat.MIMETYPE_VIDEO_AVC, true) }
            } ?: return targetW to targetH

            val caps = info.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).videoCapabilities
                ?: return targetW to targetH

            val maxW = caps.supportedWidths.upper
            val maxH = caps.supportedHeights.upper
            if (targetW <= maxW && targetH <= maxH && caps.isSizeSupported(targetW, targetH)) {
                return targetW to targetH
            }

            val scale = minOf(maxW.toFloat() / targetW, maxH.toFloat() / targetH, 1f)
            val fittedW = align16((targetW * scale).roundToInt().coerceAtLeast(320))
            val fittedH = align16((targetH * scale).roundToInt().coerceAtLeast(320))
            return fittedW to fittedH
        } catch (e: Exception) {
            Log.w(TAG, "Encoder capability lookup failed; using fallback 1280x720", e)
            return 1280 to 720
        }
    }

    private fun align16(value: Int): Int = ((value + 8) / 16) * 16

    private fun saveToMediaStore(sourceFile: File, title: String): String {
        return try {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, sourceFile.name)
                put(MediaStore.Video.Media.TITLE, title.take(60))
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/MotionForge")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
            }
            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }
            val uri = resolver.insert(collection, values) ?: return ""
            resolver.openOutputStream(uri)?.use { out ->
                sourceFile.inputStream().use { input -> input.copyTo(out) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            uri.toString()
        } catch (e: Exception) {
            Log.w(TAG, "MediaStore copy skipped: ${e.message}")
            ""
        }
    }
}
