package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.AspectRatioMode
import com.example.data.CameraAngle
import com.example.data.MotionProject
import com.example.data.MotionScene
import com.example.data.MotionStyle
import com.example.data.RenderMode
import com.example.data.StudioPreset
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "AiDirectorService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val IMAGE_TIMEOUT_MS = 60_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

data class GeneratedProduction(
    val project: MotionProject,
    val scenes: List<MotionScene>
)

enum class VoiceAction {
    GENERATE_PRODUCTION,
    SET_RENDER_MODE,
    SET_CAMERA,
    SET_MOTION,
    SET_RESOLUTION,
    PLAY,
    PAUSE,
    NEXT_SCENE,
    PREV_SCENE,
    GENERATE_STORYBOARD_ART,
    SYNTHESIZE_VOICEOVER,
    EXPORT_VIDEO,
    SAVE_PRESET,
    UNKNOWN
}

data class VoiceCommandIntent(
    val action: VoiceAction,
    val parameter: String,
    val promptPayload: String,
    val spokenFeedback: String
)

class AiDirectorService {

    private val productionSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Concise production title (max 60 chars)"),
            "voiceTone" to Schema.string(description = "Voiceover delivery tone, e.g. Energetic, Cinematic, Documentary"),
            "recommendedRenderMode" to Schema.enumeration(
                values = listOf("STICKMAN_2D", "STAGE_3D", "HYBRID"),
                description = "Best visual engine for this prompt"
            ),
            "scenes" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Short scene title"),
                        "narration" to Schema.string(description = "Voiceover script line for this scene (1-2 punchy sentences)"),
                        "visualPrompt" to Schema.string(description = "Detailed visual storyboard prompt describing framing, lighting, subject"),
                        "cameraAngle" to Schema.enumeration(
                            values = listOf("WIDE", "MEDIUM", "CLOSE_UP", "ORBIT", "LOW_ANGLE", "TRACKING")
                        ),
                        "motionStyle" to Schema.enumeration(
                            values = listOf("IDLE", "WALK", "RUN", "JUMP", "FIGHT_KICK", "WAVE", "DANCE", "CINEMATIC_PAN")
                        ),
                        "durationSec" to Schema.double(description = "Duration between 2.5 and 10.0 seconds"),
                        "primaryColorHex" to Schema.string(description = "Hex color #RRGGBB for main subject"),
                        "accentColorHex" to Schema.string(description = "Hex color #RRGGBB for energy/accent"),
                        "bgColorHex" to Schema.string(description = "Dark atmospheric stage hex color #RRGGBB")
                    )
                ),
                description = "3 to 6 sequential animation & storyboard scenes"
            )
        )
    )

    private val voiceIntentSchema = Schema.obj(
        properties = mapOf(
            "action" to Schema.enumeration(
                values = VoiceAction.entries.map { it.name },
                description = "Mapped studio command action"
            ),
            "parameter" to Schema.string(description = "Enum value if applicable: STICKMAN_2D/STAGE_3D/HYBRID, 720P/1080P/4K, WIDE/MEDIUM/CLOSE_UP/ORBIT/LOW_ANGLE/TRACKING, or preset name"),
            "promptPayload" to Schema.string(description = "Full creative prompt if GENERATE_PRODUCTION"),
            "spokenFeedback" to Schema.string(description = "Short 1-sentence studio confirmation")
        )
    )

    private fun productionConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = productionSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun voiceConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = voiceIntentSchema
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryProductionModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = productionConfig(ThinkingLevel.LOW),
            systemInstruction = content {
                text(
                    "You are MotionForge AI Director, a master 3D animation, stickman choreography, and storyboard video director. " +
                        "Transform ANY user prompt (action fight, product reveal, explainer, music visual, sci-fi trailer, comedy sketch) into a tight, production-ready multi-scene animation breakdown with vivid narration and cohesive dark-studio hex palettes."
                )
            }
        )
    }

    private val fallbackProductionModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = productionConfig(ThinkingLevel.MINIMAL),
            systemInstruction = content {
                text(
                    "You are MotionForge AI Director, a master 3D animation, stickman choreography, and storyboard video director. " +
                        "Transform ANY user prompt into a tight, production-ready multi-scene animation breakdown."
                )
            }
        )
    }

    private val voicePrimaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = voiceConfig(ThinkingLevel.MINIMAL),
            systemInstruction = content {
                text(
                    "Interpret spoken commands for a mobile 3D/Stickman animation studio. " +
                        "Map creative ideas ('make a stickman ninja battle', 'animate a 3D rocket launch') to GENERATE_PRODUCTION. " +
                        "Map playback/camera/export/preset commands to their exact VoiceAction."
                )
            }
        )
    }

    private val voiceFallbackModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = voiceConfig(ThinkingLevel.LOW)
        )
    }

    private val storyboardLandscapeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-nano-banana-2.1",
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
                imageConfig = ImageConfig.builder()
                    .setAspectRatio(AspectRatio.LANDSCAPE_16x9)
                    .build()
            }
        )
    }

    private val storyboardSquareModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-nano-banana-2.1",
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
            }
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; failing over", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; failing over", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun generateProduction(
        userId: String,
        prompt: String,
        renderModeOverride: RenderMode?,
        activePreset: StudioPreset?,
        onProgressChunk: (Int) -> Unit = {}
    ): GeneratedProduction {
        val presetHint = activePreset?.let {
            " Apply preset '${it.name}' (${it.category}, style: ${it.systemPromptTemplate}, mode: ${it.renderMode}, camera: ${it.cameraAngle})."
        }.orEmpty()

        val modeHint = renderModeOverride?.let {
            " Prefer renderStyle '${it.wireName}' for the scenes."
        }.orEmpty()

        val fullPrompt = "Creator Prompt: $prompt.$presetHint$modeHint Create 4 cohesive scenes."

        val rawJson = runWithFallback(primaryProductionModel, fallbackProductionModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(fullPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onProgressChunk(buffer.length)
                }
            }
            buffer.toString()
        }

        if (rawJson.isBlank()) {
            throw IllegalStateException("AI Director returned an empty production response.")
        }

        val root = JSONObject(rawJson)
        val title = root.optString("title", "AI Motion Production").trim().take(80).ifEmpty { "AI Motion Production" }
        val voiceTone = root.optString("voiceTone", "Cinematic Narrator").trim().take(40).ifEmpty { "Cinematic Narrator" }
        val recommendedMode = renderModeOverride
            ?: RenderMode.fromWire(root.optString("recommendedRenderMode", activePreset?.renderMode ?: RenderMode.STAGE_3D.wireName))

        val scenesArray = root.optJSONArray("scenes")
        val parsedScenes = mutableListOf<MotionScene>()
        if (scenesArray != null) {
            for (i in 0 until scenesArray.length().coerceAtMost(12)) {
                val sObj = scenesArray.getJSONObject(i)
                val primaryHex = normalizeHex(sObj.optString("primaryColorHex", activePreset?.primaryColorHex ?: "#00E5FF"), "#00E5FF")
                val accentHex = normalizeHex(sObj.optString("accentColorHex", activePreset?.accentColorHex ?: "#FF4D6D"), "#FF4D6D")
                val bgHex = normalizeHex(sObj.optString("bgColorHex", "#0B0E17"), "#0B0E17")
                val duration = sObj.optDouble("durationSec", 4.0).coerceIn(1.5, 25.0)
                parsedScenes.add(
                    MotionScene(
                        userId = userId,
                        orderIndex = i,
                        title = sObj.optString("title", "Scene ${i + 1}").take(80).ifBlank { "Scene ${i + 1}" },
                        narration = sObj.optString("narration", "").take(1000),
                        visualPrompt = sObj.optString("visualPrompt", prompt).take(1000),
                        cameraAngle = CameraAngle.fromWire(sObj.optString("cameraAngle", activePreset?.cameraAngle ?: CameraAngle.ORBIT.wireName)).wireName,
                        motionStyle = MotionStyle.fromWire(sObj.optString("motionStyle", activePreset?.motionStyle ?: MotionStyle.RUN.wireName)).wireName,
                        renderStyle = recommendedMode.wireName,
                        durationSec = duration,
                        primaryColorHex = primaryHex,
                        accentColorHex = accentHex,
                        bgColorHex = bgHex,
                        poseKeyframesJson = "[]"
                    )
                )
            }
        }

        if (parsedScenes.isEmpty()) {
            throw IllegalStateException("AI Director did not produce any scenes.")
        }

        val totalDuration = parsedScenes.sumOf { it.durationSec }
        val project = MotionProject(
            userId = userId,
            title = title,
            prompt = prompt.trim().take(2000),
            renderMode = recommendedMode.wireName,
            aspectRatio = activePreset?.aspectRatio ?: AspectRatioMode.RATIO_16_9.wireName,
            resolution = activePreset?.resolution ?: "1080P",
            fps = activePreset?.fps ?: 30,
            voiceTone = voiceTone,
            presetName = activePreset?.name ?: "AI Auto Director",
            sceneCount = parsedScenes.size,
            totalDurationSec = totalDuration
        )
        return GeneratedProduction(project = project, scenes = parsedScenes)
    }

    suspend fun interpretVoiceCommand(spokenText: String): VoiceCommandIntent {
        val rawJson = runWithFallback(voicePrimaryModel, voiceFallbackModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream("Spoken studio command: \"$spokenText\"").collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) buffer.append(delta)
            }
            buffer.toString()
        }
        if (rawJson.isBlank()) {
            return VoiceCommandIntent(
                action = VoiceAction.UNKNOWN,
                parameter = "",
                promptPayload = "",
                spokenFeedback = "Could not parse voice command."
            )
        }
        val obj = JSONObject(rawJson)
        val actionRaw = obj.optString("action", "UNKNOWN")
        val action = VoiceAction.entries.firstOrNull { it.name == actionRaw } ?: VoiceAction.UNKNOWN
        return VoiceCommandIntent(
            action = action,
            parameter = obj.optString("parameter", ""),
            promptPayload = obj.optString("promptPayload", spokenText),
            spokenFeedback = obj.optString("spokenFeedback", "Command applied.")
        )
    }

    suspend fun generateStoryboardArt(
        visualPrompt: String,
        aspectRatio: AspectRatioMode
    ): Bitmap {
        val model = if (aspectRatio == AspectRatioMode.RATIO_16_9) {
            storyboardLandscapeModel
        } else {
            storyboardSquareModel
        }
        val styledPrompt = "High-contrast cinematic animation storyboard concept frame, dynamic composition, volumetric rim lighting, no text overlays: $visualPrompt"
        val response = withTimeout(IMAGE_TIMEOUT_MS) {
            model.generateContent(styledPrompt)
        }
        val imagePart = response.candidates.firstOrNull()
            ?.content?.parts?.filterIsInstance<ImagePart>()
            ?.firstOrNull()
        return imagePart?.image
            ?: throw IllegalStateException("Image model returned no bitmap for storyboard frame.")
    }

    private fun normalizeHex(raw: String, fallback: String): String {
        val trimmed = raw.trim()
        return if (Regex("^#[0-9A-Fa-f]{6}$").matches(trimmed)) trimmed else fallback
    }
}
