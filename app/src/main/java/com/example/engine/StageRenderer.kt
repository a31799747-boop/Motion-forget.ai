package com.example.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.example.data.CameraAngle
import com.example.data.JointId
import com.example.data.MotionScene
import com.example.data.MotionStyle
import com.example.data.RenderMode
import com.example.data.Vec3

object StageRenderer {

    fun renderFrame(
        canvas: Canvas,
        width: Int,
        height: Int,
        scene: MotionScene,
        normalizedTime: Float,
        userYawOffset: Float = 0f,
        userPitchOffset: Float = 0f,
        showGrid: Boolean = true,
        showOnionSkin: Boolean = false,
        selectedJoint: JointId? = null,
        storyboardBitmap: Bitmap? = null,
        showSubtitles: Boolean = true
    ) {
        val w = width.toFloat().coerceAtLeast(1f)
        val h = height.toFloat().coerceAtLeast(1f)
        val t = normalizedTime.coerceIn(0f, 1f)

        val primaryColor = parseHexSafe(scene.primaryColorHex, Color.parseColor("#00E5FF"))
        val accentColor = parseHexSafe(scene.accentColorHex, Color.parseColor("#FF4D6D"))
        val bgColor = parseHexSafe(scene.bgColorHex, Color.parseColor("#0B0E17"))

        val mode = scene.renderStyleEnum
        val motion = scene.motionStyleEnum
        val cameraAngle = scene.cameraAngleEnum

        drawStudioBackground(canvas, w, h, bgColor, primaryColor, accentColor, storyboardBitmap, mode, t)

        val cam = if (mode == RenderMode.STICKMAN_2D) {
            CameraTransform(
                yawDeg = userYawOffset * 0.25f,
                pitchDeg = 4f + userPitchOffset * 0.2f,
                zoom = when (cameraAngle) {
                    CameraAngle.CLOSE_UP -> 1.35f
                    CameraAngle.WIDE -> 0.85f
                    else -> 1.05f
                }
            )
        } else {
            SkeletonRig.cameraForScene(cameraAngle, t, userYawOffset, userPitchOffset)
        }

        if (showGrid) {
            drawStageGrid(canvas, w, h, cam, primaryColor, mode)
        }

        if (showOnionSkin && t > 0.08f) {
            val ghostPose = SkeletonRig.evaluatePose(motion, (t - 0.10f).coerceAtLeast(0f), scene.poseKeyframes)
            drawSkeleton(
                canvas = canvas,
                w = w,
                h = h,
                pose = ghostPose,
                cam = cam,
                mode = mode,
                primaryColor = withAlpha(primaryColor, 65),
                accentColor = withAlpha(accentColor, 65),
                isGhost = true,
                selectedJoint = null
            )
        }

        val pose = SkeletonRig.evaluatePose(motion, t, scene.poseKeyframes)
        if (mode != RenderMode.STICKMAN_2D) {
            drawGroundShadow(canvas, w, h, pose, cam)
        }

        drawMotionTrail(canvas, w, h, scene, pose, cam, t, accentColor)

        drawSkeleton(
            canvas = canvas,
            w = w,
            h = h,
            pose = pose,
            cam = cam,
            mode = mode,
            primaryColor = primaryColor,
            accentColor = accentColor,
            isGhost = false,
            selectedJoint = selectedJoint
        )

        if (showSubtitles && scene.narration.isNotBlank()) {
            drawSubtitleOverlay(canvas, w, h, scene.narration, primaryColor)
        }
    }

    private fun drawStudioBackground(
        canvas: Canvas,
        w: Float,
        h: Float,
        bgColor: Int,
        primaryColor: Int,
        accentColor: Int,
        storyboardBitmap: Bitmap?,
        mode: RenderMode,
        t: Float
    ) {
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, h,
                blendColors(bgColor, Color.BLACK, 0.2f),
                blendColors(bgColor, primaryColor, 0.12f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w, h, bgPaint)

        if (storyboardBitmap != null && !storyboardBitmap.isRecycled) {
            val scaleBase = maxOf(w / storyboardBitmap.width, h / storyboardBitmap.height)
            val kenBurnsScale = scaleBase * (1.0f + 0.08f * t)
            val drawW = storyboardBitmap.width * kenBurnsScale
            val drawH = storyboardBitmap.height * kenBurnsScale
            val offsetX = (w - drawW) * 0.5f - (w * 0.03f * (t - 0.5f))
            val offsetY = (h - drawH) * 0.5f
            val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                alpha = if (mode == RenderMode.HYBRID) 215 else 115
            }
            canvas.drawBitmap(
                storyboardBitmap,
                null,
                RectF(offsetX, offsetY, offsetX + drawW, offsetY + drawH),
                bmpPaint
            )
            val scrimPaint = Paint().apply {
                color = Color.argb(if (mode == RenderMode.HYBRID) 115 else 155, 11, 14, 23)
            }
            canvas.drawRect(0f, 0f, w, h, scrimPaint)
        } else {
            val spotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    w * 0.5f, h * 0.42f, maxOf(w, h) * 0.55f,
                    intArrayOf(withAlpha(primaryColor, 46), withAlpha(accentColor, 20), Color.TRANSPARENT),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, w, h, spotPaint)
        }
    }

    private fun drawStageGrid(
        canvas: Canvas,
        w: Float,
        h: Float,
        cam: CameraTransform,
        primaryColor: Int,
        mode: RenderMode
    ) {
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(primaryColor, if (mode == RenderMode.STICKMAN_2D) 45 else 75)
            strokeWidth = maxOf(1.2f, minOf(w, h) * 0.0022f)
        }

        if (mode == RenderMode.STICKMAN_2D) {
            val floorLeft = SkeletonRig.project3D(Vec3(-1.8f, 0f, 0f), cam, w, h)
            val floorRight = SkeletonRig.project3D(Vec3(1.8f, 0f, 0f), cam, w, h)
            canvas.drawLine(0f, floorLeft.y, w, floorRight.y, gridPaint)
            return
        }

        val gridExtent = 2.0f
        val step = 0.4f
        var v = -gridExtent
        while (v <= gridExtent + 0.01f) {
            val p1 = SkeletonRig.project3D(Vec3(v, 0f, -gridExtent), cam, w, h)
            val p2 = SkeletonRig.project3D(Vec3(v, 0f, gridExtent), cam, w, h)
            canvas.drawLine(p1.x, p1.y, p2.x, p2.y, gridPaint)

            val q1 = SkeletonRig.project3D(Vec3(-gridExtent, 0f, v), cam, w, h)
            val q2 = SkeletonRig.project3D(Vec3(gridExtent, 0f, v), cam, w, h)
            canvas.drawLine(q1.x, q1.y, q2.x, q2.y, gridPaint)
            v += step
        }
    }

    private fun drawGroundShadow(
        canvas: Canvas,
        w: Float,
        h: Float,
        pose: Map<JointId, Vec3>,
        cam: CameraTransform
    ) {
        val pelvis = pose[JointId.PELVIS] ?: return
        val shadowCenter = SkeletonRig.project3D(Vec3(pelvis.x, 0.01f, pelvis.z), cam, w, h)
        val rx = shadowCenter.scale * 0.34f
        val ry = shadowCenter.scale * 0.13f
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                shadowCenter.x, shadowCenter.y, rx.coerceAtLeast(8f),
                intArrayOf(Color.argb(135, 0, 0, 0), Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.save()
        canvas.scale(1f, (ry / rx.coerceAtLeast(1f)).coerceIn(0.25f, 0.8f), shadowCenter.x, shadowCenter.y)
        canvas.drawCircle(shadowCenter.x, shadowCenter.y, rx, shadowPaint)
        canvas.restore()
    }

    private fun drawMotionTrail(
        canvas: Canvas,
        w: Float,
        h: Float,
        scene: MotionScene,
        currentPose: Map<JointId, Vec3>,
        cam: CameraTransform,
        t: Float,
        accentColor: Int
    ) {
        if (scene.motionStyleEnum == MotionStyle.IDLE) return
        val trailJoints = listOf(JointId.R_HAND, JointId.L_HAND, JointId.R_FOOT)
        val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        val baseStroke = minOf(w, h) * 0.012f
        trailJoints.forEach { joint ->
            var prev = SkeletonRig.project3D(currentPose[joint] ?: return@forEach, cam, w, h)
            for (step in 1..5) {
                val sampleT = (t - step * 0.025f).coerceAtLeast(0f)
                val pastPose = SkeletonRig.evaluatePose(scene.motionStyleEnum, sampleT, scene.poseKeyframes)
                val curr = SkeletonRig.project3D(pastPose[joint] ?: continue, cam, w, h)
                trailPaint.color = withAlpha(accentColor, (140 - step * 24).coerceAtLeast(15))
                trailPaint.strokeWidth = (baseStroke * (1f - step * 0.14f)).coerceAtLeast(1.5f)
                canvas.drawLine(prev.x, prev.y, curr.x, curr.y, trailPaint)
                prev = curr
            }
        }
    }

    private fun drawSkeleton(
        canvas: Canvas,
        w: Float,
        h: Float,
        pose: Map<JointId, Vec3>,
        cam: CameraTransform,
        mode: RenderMode,
        primaryColor: Int,
        accentColor: Int,
        isGhost: Boolean,
        selectedJoint: JointId?
    ) {
        val projected = pose.mapValues { (_, vec) -> SkeletonRig.project3D(vec, cam, w, h) }
        val unitScale = minOf(w, h) / 480f

        val sortedBones = SkeletonRig.bones.sortedByDescending { bone ->
            val d1 = projected[bone.from]?.depth ?: 0f
            val d2 = projected[bone.to]?.depth ?: 0f
            (d1 + d2) * 0.5f
        }

        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }

        sortedBones.forEach { bone ->
            val p1 = projected[bone.from] ?: return@forEach
            val p2 = projected[bone.to] ?: return@forEach
            val baseColor = if (bone.isAccent) accentColor else primaryColor
            val thickness = bone.thickness * unitScale * (if (mode == RenderMode.STAGE_3D) 1.45f else 0.95f)

            if (bone.to == JointId.HEAD) return@forEach

            if (!isGhost) {
                glowPaint.color = withAlpha(baseColor, 58)
                glowPaint.strokeWidth = thickness * 1.9f
                canvas.drawLine(p1.x, p1.y, p2.x, p2.y, glowPaint)
            }

            bodyPaint.color = if (mode == RenderMode.STAGE_3D && !isGhost) {
                blendColors(baseColor, Color.BLACK, 0.25f)
            } else {
                baseColor
            }
            bodyPaint.strokeWidth = thickness
            canvas.drawLine(p1.x, p1.y, p2.x, p2.y, bodyPaint)

            if (mode != RenderMode.STICKMAN_2D && !isGhost) {
                highlightPaint.color = withAlpha(Color.WHITE, 130)
                highlightPaint.strokeWidth = (thickness * 0.28f).coerceAtLeast(1.5f)
                canvas.drawLine(
                    p1.x - thickness * 0.14f,
                    p1.y - thickness * 0.14f,
                    p2.x - thickness * 0.14f,
                    p2.y - thickness * 0.14f,
                    highlightPaint
                )
            }
        }

        val head = projected[JointId.HEAD]
        val neck = projected[JointId.NECK]
        if (head != null && neck != null) {
            val headR = (22f * unitScale * (head.scale / 350f).coerceIn(0.65f, 1.8f))
                .coerceAtLeast(10f)
            if (mode == RenderMode.STICKMAN_2D) {
                val headFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = withAlpha(primaryColor, if (isGhost) 50 else 36)
                }
                val headStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 6f * unitScale
                    color = primaryColor
                }
                canvas.drawCircle(head.x, head.y, headR, headFill)
                canvas.drawCircle(head.x, head.y, headR, headStroke)
            } else {
                val head3dPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        head.x - headR * 0.3f,
                        head.y - headR * 0.3f,
                        headR * 1.3f,
                        intArrayOf(
                            Color.WHITE,
                            primaryColor,
                            blendColors(primaryColor, Color.BLACK, 0.55f)
                        ),
                        floatArrayOf(0f, 0.45f, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
                canvas.drawCircle(head.x, head.y, headR, head3dPaint)
            }
        }

        if (!isGhost) {
            val jointPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            projected.forEach { (joint, p) ->
                val isSelected = joint == selectedJoint
                val r = (if (isSelected) 9.5f else 4.8f) * unitScale
                jointPaint.color = if (isSelected) Color.WHITE else accentColor
                if (mode == RenderMode.STICKMAN_2D || isSelected) {
                    canvas.drawCircle(p.x, p.y, r, jointPaint)
                }
                if (isSelected) {
                    val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = 3f * unitScale
                        color = primaryColor
                    }
                    canvas.drawCircle(p.x, p.y, r * 1.85f, halo)
                }
            }
        }
    }

    private fun drawSubtitleOverlay(
        canvas: Canvas,
        w: Float,
        h: Float,
        narration: String,
        primaryColor: Int
    ) {
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = (minOf(w, h) * 0.040f).coerceIn(22f, 54f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val padH = w * 0.06f
        val maxWidth = (w - padH * 2f).coerceAtLeast(100f)
        val lines = wrapText(narration.trim(), textPaint, maxWidth).take(2)
        if (lines.isEmpty()) return

        val lineHeight = textPaint.textSize * 1.32f
        val boxHeight = lines.size * lineHeight + textPaint.textSize * 0.7f
        val boxTop = h - boxHeight - h * 0.055f
        val boxRect = RectF(padH * 0.75f, boxTop, w - padH * 0.75f, boxTop + boxHeight)

        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(180, 10, 14, 24)
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = withAlpha(primaryColor, 130)
        }
        canvas.drawRoundRect(boxRect, 18f, 18f, pillPaint)
        canvas.drawRoundRect(boxRect, 18f, 18f, borderPaint)

        var y = boxTop + textPaint.textSize * 1.15f
        lines.forEach { line ->
            canvas.drawText(line, w * 0.5f, y, textPaint)
            y += lineHeight
        }
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        val words = text.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        val lines = mutableListOf<String>()
        var current = StringBuilder()
        words.forEach { word ->
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth) {
                current = StringBuilder(candidate)
            } else {
                if (current.isNotEmpty()) lines.add(current.toString())
                current = StringBuilder(word)
            }
        }
        if (current.isNotEmpty()) lines.add(current.toString())
        return lines
    }

    fun findNearestJoint(
        touchX: Float,
        touchY: Float,
        width: Float,
        height: Float,
        scene: MotionScene,
        normalizedTime: Float,
        userYawOffset: Float,
        userPitchOffset: Float,
        maxRadiusPx: Float = 68f
    ): JointId? {
        val cam = CameraTransform(
            yawDeg = userYawOffset * 0.25f,
            pitchDeg = 4f + userPitchOffset * 0.2f,
            zoom = when (scene.cameraAngleEnum) {
                CameraAngle.CLOSE_UP -> 1.35f
                CameraAngle.WIDE -> 0.85f
                else -> 1.05f
            }
        )
        val pose = SkeletonRig.evaluatePose(scene.motionStyleEnum, normalizedTime, scene.poseKeyframes)
        var best: JointId? = null
        var bestDist = maxRadiusPx * maxRadiusPx
        pose.forEach { (joint, vec) ->
            val p = SkeletonRig.project3D(vec, cam, width, height)
            val dx = p.x - touchX
            val dy = p.y - touchY
            val d2 = dx * dx + dy * dy
            if (d2 < bestDist) {
                bestDist = d2
                best = joint
            }
        }
        return best
    }

    fun screenDeltaToWorldOffset(
        dxPx: Float,
        dyPx: Float,
        width: Float,
        height: Float
    ): Vec3 {
        val scale = minOf(width, height) * 0.30f
        return Vec3(dxPx / scale.coerceAtLeast(1f), -dyPx / scale.coerceAtLeast(1f), 0f)
    }

    private fun parseHexSafe(hex: String, fallback: Int): Int =
        try {
            Color.parseColor(hex)
        } catch (_: Exception) {
            fallback
        }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    private fun blendColors(c1: Int, c2: Int, ratio: Float): Int {
        val r = (Color.red(c1) * (1f - ratio) + Color.red(c2) * ratio).toInt().coerceIn(0, 255)
        val g = (Color.green(c1) * (1f - ratio) + Color.green(c2) * ratio).toInt().coerceIn(0, 255)
        val b = (Color.blue(c1) * (1f - ratio) + Color.blue(c2) * ratio).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }
}
