package com.example.engine

import com.example.data.CameraAngle
import com.example.data.JointId
import com.example.data.MotionStyle
import com.example.data.PoseKeyframe
import com.example.data.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

data class CameraTransform(
    val yawDeg: Float,
    val pitchDeg: Float,
    val zoom: Float,
    val panX: Float = 0f,
    val panY: Float = 0f
)

data class ProjectedPoint(
    val x: Float,
    val y: Float,
    val depth: Float,
    val scale: Float
)

data class BoneSegment(
    val from: JointId,
    val to: JointId,
    val thickness: Float,
    val isAccent: Boolean = false
)

object SkeletonRig {

    val bones: List<BoneSegment> = listOf(
        BoneSegment(JointId.PELVIS, JointId.CHEST, 12f),
        BoneSegment(JointId.CHEST, JointId.NECK, 10f),
        BoneSegment(JointId.NECK, JointId.HEAD, 8f, isAccent = true),
        BoneSegment(JointId.CHEST, JointId.L_SHOULDER, 8f),
        BoneSegment(JointId.L_SHOULDER, JointId.L_ELBOW, 7f),
        BoneSegment(JointId.L_ELBOW, JointId.L_HAND, 6f, isAccent = true),
        BoneSegment(JointId.CHEST, JointId.R_SHOULDER, 8f),
        BoneSegment(JointId.R_SHOULDER, JointId.R_ELBOW, 7f),
        BoneSegment(JointId.R_ELBOW, JointId.R_HAND, 6f, isAccent = true),
        BoneSegment(JointId.PELVIS, JointId.L_HIP, 9f),
        BoneSegment(JointId.L_HIP, JointId.L_KNEE, 8f),
        BoneSegment(JointId.L_KNEE, JointId.L_FOOT, 7f, isAccent = true),
        BoneSegment(JointId.PELVIS, JointId.R_HIP, 9f),
        BoneSegment(JointId.R_HIP, JointId.R_KNEE, 8f),
        BoneSegment(JointId.R_KNEE, JointId.R_FOOT, 7f, isAccent = true)
    )

    // Coordinates in world units: Y is up (0 = floor, ~1.75 = head top), X right, Z forward
    fun evaluatePose(
        motionStyle: MotionStyle,
        normalizedTime: Float,
        keyframes: List<PoseKeyframe> = emptyList()
    ): Map<JointId, Vec3> {
        val t = normalizedTime.coerceIn(0f, 1f)
        val cycle = t * 2f * PI.toFloat() * 2f // two full motion cycles per scene by default
        val s = sin(cycle)
        val c = cos(cycle)

        val base = mutableMapOf(
            JointId.PELVIS to Vec3(0f, 0.92f, 0f),
            JointId.CHEST to Vec3(0f, 1.32f, 0f),
            JointId.NECK to Vec3(0f, 1.48f, 0f),
            JointId.HEAD to Vec3(0f, 1.66f, 0f),
            JointId.L_SHOULDER to Vec3(-0.20f, 1.38f, 0f),
            JointId.L_ELBOW to Vec3(-0.30f, 1.12f, 0.04f),
            JointId.L_HAND to Vec3(-0.34f, 0.88f, 0.08f),
            JointId.R_SHOULDER to Vec3(0.20f, 1.38f, 0f),
            JointId.R_ELBOW to Vec3(0.30f, 1.12f, 0.04f),
            JointId.R_HAND to Vec3(0.34f, 0.88f, 0.08f),
            JointId.L_HIP to Vec3(-0.12f, 0.88f, 0f),
            JointId.L_KNEE to Vec3(-0.14f, 0.48f, 0.04f),
            JointId.L_FOOT to Vec3(-0.15f, 0.06f, 0.05f),
            JointId.R_HIP to Vec3(0.12f, 0.88f, 0f),
            JointId.R_KNEE to Vec3(0.14f, 0.48f, 0.04f),
            JointId.R_FOOT to Vec3(0.15f, 0.06f, 0.05f)
        )

        when (motionStyle) {
            MotionStyle.IDLE -> {
                val breathe = sin(t * 2f * PI.toFloat()) * 0.025f
                base[JointId.CHEST] = base[JointId.CHEST]!! + Vec3(0f, breathe, 0f)
                base[JointId.HEAD] = base[JointId.HEAD]!! + Vec3(sin(t * PI.toFloat()) * 0.02f, breathe, 0.02f)
                base[JointId.L_HAND] = base[JointId.L_HAND]!! + Vec3(0f, breathe * 1.2f, 0.04f)
                base[JointId.R_HAND] = base[JointId.R_HAND]!! + Vec3(0f, breathe * 1.2f, 0.04f)
            }
            MotionStyle.WALK -> {
                val bob = abs(s) * 0.04f
                shiftBody(base, Vec3(0f, bob, 0f))
                base[JointId.L_KNEE] = Vec3(-0.13f, 0.48f + maxZero(s) * 0.10f, s * 0.22f)
                base[JointId.L_FOOT] = Vec3(-0.14f, 0.06f + maxZero(s) * 0.14f, s * 0.34f)
                base[JointId.R_KNEE] = Vec3(0.13f, 0.48f + maxZero(-s) * 0.10f, -s * 0.22f)
                base[JointId.R_FOOT] = Vec3(0.14f, 0.06f + maxZero(-s) * 0.14f, -s * 0.34f)
                base[JointId.L_ELBOW] = Vec3(-0.28f, 1.13f, -s * 0.18f)
                base[JointId.L_HAND] = Vec3(-0.30f, 0.90f + maxZero(-s) * 0.08f, -s * 0.32f)
                base[JointId.R_ELBOW] = Vec3(0.28f, 1.13f, s * 0.18f)
                base[JointId.R_HAND] = Vec3(0.30f, 0.90f + maxZero(s) * 0.08f, s * 0.32f)
            }
            MotionStyle.RUN -> {
                val fast = sin(t * 2f * PI.toFloat() * 3f)
                val bob = abs(fast) * 0.09f
                shiftBody(base, Vec3(0f, bob, 0f))
                // Forward lean
                base[JointId.CHEST] = base[JointId.CHEST]!! + Vec3(0f, -0.02f, 0.14f)
                base[JointId.NECK] = base[JointId.NECK]!! + Vec3(0f, -0.03f, 0.18f)
                base[JointId.HEAD] = base[JointId.HEAD]!! + Vec3(0f, -0.04f, 0.22f)
                base[JointId.L_SHOULDER] = base[JointId.L_SHOULDER]!! + Vec3(0f, 0f, 0.14f)
                base[JointId.R_SHOULDER] = base[JointId.R_SHOULDER]!! + Vec3(0f, 0f, 0.14f)

                base[JointId.L_KNEE] = Vec3(-0.14f, 0.52f + maxZero(fast) * 0.22f, fast * 0.34f)
                base[JointId.L_FOOT] = Vec3(-0.14f, 0.12f + maxZero(fast) * 0.26f, fast * 0.48f - 0.10f)
                base[JointId.R_KNEE] = Vec3(0.14f, 0.52f + maxZero(-fast) * 0.22f, -fast * 0.34f)
                base[JointId.R_FOOT] = Vec3(0.14f, 0.12f + maxZero(-fast) * 0.26f, -fast * 0.48f - 0.10f)

                base[JointId.L_ELBOW] = Vec3(-0.27f, 1.15f, 0.12f - fast * 0.24f)
                base[JointId.L_HAND] = Vec3(-0.26f, 1.12f + maxZero(-fast) * 0.16f, 0.28f - fast * 0.36f)
                base[JointId.R_ELBOW] = Vec3(0.27f, 1.15f, 0.12f + fast * 0.24f)
                base[JointId.R_HAND] = Vec3(0.26f, 1.12f + maxZero(fast) * 0.16f, 0.28f + fast * 0.36f)
            }
            MotionStyle.JUMP -> {
                val arc = sin(t * PI.toFloat())
                val lift = arc * 0.55f
                shiftBody(base, Vec3(0f, lift, (t - 0.5f) * 0.4f))
                base[JointId.L_KNEE] = base[JointId.L_KNEE]!! + Vec3(-0.04f, arc * 0.24f, arc * 0.25f)
                base[JointId.L_FOOT] = base[JointId.L_FOOT]!! + Vec3(-0.04f, arc * 0.34f, -arc * 0.12f)
                base[JointId.R_KNEE] = base[JointId.R_KNEE]!! + Vec3(0.04f, arc * 0.34f, arc * 0.32f)
                base[JointId.R_FOOT] = base[JointId.R_FOOT]!! + Vec3(0.04f, arc * 0.40f, arc * 0.08f)
                base[JointId.L_ELBOW] = base[JointId.L_ELBOW]!! + Vec3(-0.18f, arc * 0.35f, 0.10f)
                base[JointId.L_HAND] = base[JointId.L_HAND]!! + Vec3(-0.24f, arc * 0.65f, 0.16f)
                base[JointId.R_ELBOW] = base[JointId.R_ELBOW]!! + Vec3(0.18f, arc * 0.35f, 0.10f)
                base[JointId.R_HAND] = base[JointId.R_HAND]!! + Vec3(0.24f, arc * 0.65f, 0.16f)
            }
            MotionStyle.FIGHT_KICK -> {
                val strike = maxZero(sin(t * PI.toFloat() * 1.3f))
                base[JointId.PELVIS] = Vec3(-0.06f * strike, 0.90f, 0f)
                base[JointId.CHEST] = Vec3(-0.18f * strike, 1.30f, -0.06f * strike)
                base[JointId.HEAD] = Vec3(-0.24f * strike, 1.62f, -0.04f * strike)
                // Guard arms
                base[JointId.L_ELBOW] = Vec3(-0.28f, 1.24f, 0.18f)
                base[JointId.L_HAND] = Vec3(-0.14f, 1.44f, 0.34f)
                base[JointId.R_ELBOW] = Vec3(0.28f, 1.22f, 0.18f)
                base[JointId.R_HAND] = Vec3(0.20f, 1.38f, 0.36f)
                // High roundhouse kick with right leg
                base[JointId.R_KNEE] = Vec3(0.24f + strike * 0.30f, 0.48f + strike * 0.68f, 0.24f * strike)
                base[JointId.R_FOOT] = Vec3(0.30f + strike * 0.62f, 0.08f + strike * 1.18f, 0.42f * strike)
                base[JointId.L_FOOT] = Vec3(-0.18f, 0.06f, 0f)
            }
            MotionStyle.WAVE -> {
                val waveOsc = sin(t * 2f * PI.toFloat() * 3f)
                base[JointId.R_ELBOW] = Vec3(0.36f, 1.48f, 0.10f)
                base[JointId.R_HAND] = Vec3(0.42f + waveOsc * 0.16f, 1.78f + cos(t * 12f) * 0.04f, 0.14f)
                base[JointId.L_HAND] = Vec3(-0.28f, 0.94f, 0.14f)
                base[JointId.HEAD] = Vec3(waveOsc * 0.03f, 1.66f, 0.03f)
            }
            MotionStyle.DANCE -> {
                val groove = sin(t * 2f * PI.toFloat() * 2f)
                val bounce = abs(cos(t * 2f * PI.toFloat() * 2f)) * 0.08f
                shiftBody(base, Vec3(groove * 0.08f, -bounce, 0f))
                base[JointId.CHEST] = base[JointId.CHEST]!! + Vec3(groove * 0.06f, 0f, 0f)
                base[JointId.L_ELBOW] = Vec3(-0.34f, 1.32f + groove * 0.16f, 0.14f)
                base[JointId.L_HAND] = Vec3(-0.46f, 1.56f + groove * 0.22f, 0.20f)
                base[JointId.R_ELBOW] = Vec3(0.34f, 1.32f - groove * 0.16f, 0.14f)
                base[JointId.R_HAND] = Vec3(0.46f, 1.56f - groove * 0.22f, 0.20f)
                base[JointId.L_KNEE] = Vec3(-0.18f + groove * 0.08f, 0.50f, 0.12f)
                base[JointId.R_KNEE] = Vec3(0.18f + groove * 0.08f, 0.50f, 0.12f)
            }
            MotionStyle.CINEMATIC_PAN -> {
                val hero = sin(t * PI.toFloat())
                base[JointId.CHEST] = Vec3(0f, 1.34f, 0.04f)
                base[JointId.HEAD] = Vec3(hero * 0.06f, 1.68f, 0.06f)
                base[JointId.L_HAND] = Vec3(-0.40f, 1.12f + hero * 0.14f, 0.18f)
                base[JointId.R_HAND] = Vec3(0.40f, 1.24f + hero * 0.20f, 0.22f)
                base[JointId.L_FOOT] = Vec3(-0.22f, 0.06f, -0.08f)
                base[JointId.R_FOOT] = Vec3(0.22f, 0.06f, 0.12f)
            }
        }

        // Apply user-edited PoseKeyframe delta overrides interpolated across normalizedTime
        if (keyframes.isNotEmpty()) {
            val overrideOffsets = interpolateKeyframes(keyframes, t)
            overrideOffsets.forEach { (joint, offset) ->
                base[joint] = (base[joint] ?: Vec3(0f, 0f, 0f)) + offset
            }
        }

        return base
    }

    private fun interpolateKeyframes(keyframes: List<PoseKeyframe>, t: Float): Map<JointId, Vec3> {
        val sorted = keyframes.sortedBy { it.timeNorm }
        if (sorted.size == 1) return sorted.first().jointOffsets
        val afterIdx = sorted.indexOfFirst { it.timeNorm >= t }
        if (afterIdx <= 0) return sorted.first().jointOffsets
        val prev = sorted[afterIdx - 1]
        val next = sorted[afterIdx]
        val span = (next.timeNorm - prev.timeNorm).coerceAtLeast(0.0001f)
        val alpha = ((t - prev.timeNorm) / span).coerceIn(0f, 1f)
        val result = mutableMapOf<JointId, Vec3>()
        JointId.entries.forEach { j ->
            val a = prev.jointOffsets[j] ?: Vec3(0f, 0f, 0f)
            val b = next.jointOffsets[j] ?: Vec3(0f, 0f, 0f)
            val lerped = a.lerp(b, alpha)
            if (lerped.x != 0f || lerped.y != 0f || lerped.z != 0f) {
                result[j] = lerped
            }
        }
        return result
    }

    private fun shiftBody(pose: MutableMap<JointId, Vec3>, delta: Vec3) {
        pose.keys.toList().forEach { key ->
            pose[key] = pose[key]!! + delta
        }
    }

    private fun maxZero(v: Float): Float = if (v > 0f) v else 0f

    fun cameraForScene(
        angle: CameraAngle,
        normalizedTime: Float,
        userYawOffset: Float,
        userPitchOffset: Float
    ): CameraTransform {
        val t = normalizedTime.coerceIn(0f, 1f)
        val dynamicYaw = when (angle) {
            CameraAngle.ORBIT -> angle.yawDeg + (t * 95f) - 45f
            CameraAngle.TRACKING -> angle.yawDeg + sin(t * PI.toFloat()) * 22f
            CameraAngle.LOW_ANGLE -> angle.yawDeg + t * 18f
            else -> angle.yawDeg
        }
        val dynamicZoom = when (angle) {
            CameraAngle.CLOSE_UP -> angle.zoom + sin(t * PI.toFloat()) * 0.12f
            CameraAngle.WIDE -> angle.zoom
            else -> angle.zoom
        }
        return CameraTransform(
            yawDeg = dynamicYaw + userYawOffset,
            pitchDeg = (angle.pitchDeg + userPitchOffset).coerceIn(-35f, 65f),
            zoom = dynamicZoom
        )
    }

    fun project3D(
        point: Vec3,
        camera: CameraTransform,
        viewportW: Float,
        viewportH: Float
    ): ProjectedPoint {
        val yawRad = Math.toRadians(camera.yawDeg.toDouble()).toFloat()
        val pitchRad = Math.toRadians(camera.pitchDeg.toDouble()).toFloat()

        // Center skeleton vertically around y = 0.9m
        val cx = point.x
        val cy = point.y - 0.88f
        val cz = point.z

        // Rotate around Y (yaw)
        val rx = cx * cos(yawRad) - cz * sin(yawRad)
        val rz0 = cx * sin(yawRad) + cz * cos(yawRad)

        // Rotate around X (pitch)
        val ry = cy * cos(pitchRad) - rz0 * sin(pitchRad)
        val rz = cy * sin(pitchRad) + rz0 * cos(pitchRad)

        val camDist = 3.4f / camera.zoom.coerceAtLeast(0.4f)
        val depth = (camDist - rz).coerceAtLeast(0.6f)
        val focal = minOf(viewportW, viewportH) * 0.95f
        val scale = focal / depth

        val screenX = viewportW * 0.5f + rx * scale + camera.panX
        val screenY = viewportH * 0.54f - ry * scale + camera.panY
        return ProjectedPoint(screenX, screenY, depth, scale)
    }
}
