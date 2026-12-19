package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import org.json.JSONArray
import org.json.JSONObject

enum class RenderMode(val wireName: String, val label: String) {
    STICKMAN_2D("STICKMAN_2D", "Stickman 2D"),
    STAGE_3D("STAGE_3D", "3D Animated"),
    HYBRID("HYBRID", "Hybrid Stage");

    companion object {
        fun fromWire(raw: String?): RenderMode =
            entries.firstOrNull { it.wireName == raw } ?: STAGE_3D
    }
}

enum class AspectRatioMode(val wireName: String, val label: String, val ratio: Float) {
    RATIO_16_9("16:9", "16:9 Wide", 16f / 9f),
    RATIO_9_16("9:16", "9:16 Reels", 9f / 16f),
    RATIO_1_1("1:1", "1:1 Square", 1f);

    companion object {
        fun fromWire(raw: String?): AspectRatioMode =
            entries.firstOrNull { it.wireName == raw } ?: RATIO_16_9
    }
}

enum class ExportResolution(val wireName: String, val label: String, val longEdge: Int) {
    RES_720P("720P", "720p HD", 1280),
    RES_1080P("1080P", "1080p FHD", 1920),
    RES_4K("4K", "4K UHD", 3840);

    companion object {
        fun fromWire(raw: String?): ExportResolution =
            entries.firstOrNull { it.wireName == raw } ?: RES_1080P
    }
}

enum class CameraAngle(val wireName: String, val label: String, val yawDeg: Float, val pitchDeg: Float, val zoom: Float) {
    WIDE("WIDE", "Wide", 18f, 16f, 0.85f),
    MEDIUM("MEDIUM", "Medium", 12f, 10f, 1.05f),
    CLOSE_UP("CLOSE_UP", "Close-Up", 8f, 6f, 1.45f),
    ORBIT("ORBIT", "3D Orbit", 35f, 20f, 1.0f),
    LOW_ANGLE("LOW_ANGLE", "Low Hero", -18f, -10f, 1.2f),
    TRACKING("TRACKING", "Tracking", 26f, 12f, 1.1f);

    companion object {
        fun fromWire(raw: String?): CameraAngle =
            entries.firstOrNull { it.wireName == raw } ?: ORBIT
    }
}

enum class MotionStyle(val wireName: String, val label: String) {
    IDLE("IDLE", "Idle"),
    WALK("WALK", "Walk"),
    RUN("RUN", "Run"),
    JUMP("JUMP", "Parkour Leap"),
    FIGHT_KICK("FIGHT_KICK", "Action Kick"),
    WAVE("WAVE", "Presenter"),
    DANCE("DANCE", "Groove"),
    CINEMATIC_PAN("CINEMATIC_PAN", "Hero Stance");

    companion object {
        fun fromWire(raw: String?): MotionStyle =
            entries.firstOrNull { it.wireName == raw } ?: RUN
    }
}

enum class PresetCategory(val wireName: String, val label: String) {
    STICKMAN("STICKMAN", "Stickman"),
    CINEMATIC_3D("CINEMATIC_3D", "3D Cinema"),
    STORYBOARD("STORYBOARD", "Storyboard"),
    VOICEOVER("VOICEOVER", "Voiceover"),
    WORKFLOW("WORKFLOW", "Workflow");

    companion object {
        fun fromWire(raw: String?): PresetCategory =
            entries.firstOrNull { it.wireName == raw } ?: CINEMATIC_3D
    }
}

enum class JointId(val label: String) {
    HEAD("Head"),
    NECK("Neck"),
    CHEST("Chest"),
    PELVIS("Pelvis"),
    L_SHOULDER("L Shoulder"),
    L_ELBOW("L Elbow"),
    L_HAND("L Hand"),
    R_SHOULDER("R Shoulder"),
    R_ELBOW("R Elbow"),
    R_HAND("R Hand"),
    L_HIP("L Hip"),
    L_KNEE("L Knee"),
    L_FOOT("L Foot"),
    R_HIP("R Hip"),
    R_KNEE("R Knee"),
    R_FOOT("R Foot")
}

data class Vec3(val x: Float, val y: Float, val z: Float = 0f) {
    operator fun plus(other: Vec3) = Vec3(x + other.x, y + other.y, z + other.z)
    operator fun minus(other: Vec3) = Vec3(x - other.x, y - other.y, z - other.z)
    operator fun times(s: Float) = Vec3(x * s, y * s, z * s)
    fun lerp(target: Vec3, t: Float) = Vec3(
        x + (target.x - x) * t,
        y + (target.y - y) * t,
        z + (target.z - z) * t
    )
}

data class PoseKeyframe(
    val timeNorm: Float = 0f,
    val jointOffsets: Map<JointId, Vec3> = emptyMap()
) {
    companion object {
        fun listToJson(list: List<PoseKeyframe>): String {
            val arr = JSONArray()
            list.forEach { kf ->
                val obj = JSONObject()
                obj.put("t", kf.timeNorm.toDouble())
                val jointsObj = JSONObject()
                kf.jointOffsets.forEach { (joint, vec) ->
                    val vObj = JSONObject()
                    vObj.put("x", vec.x.toDouble())
                    vObj.put("y", vec.y.toDouble())
                    vObj.put("z", vec.z.toDouble())
                    jointsObj.put(joint.name, vObj)
                }
                obj.put("j", jointsObj)
                arr.put(obj)
            }
            return arr.toString()
        }

        fun listFromJson(raw: String): List<PoseKeyframe> {
            if (raw.isBlank() || raw == "[]") return emptyList()
            return try {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        val t = obj.optDouble("t", 0.0).toFloat().coerceIn(0f, 1f)
                        val jObj = obj.optJSONObject("j")
                        val map = mutableMapOf<JointId, Vec3>()
                        if (jObj != null) {
                            JointId.entries.forEach { joint ->
                                val v = jObj.optJSONObject(joint.name)
                                if (v != null) {
                                    map[joint] = Vec3(
                                        x = v.optDouble("x", 0.0).toFloat(),
                                        y = v.optDouble("y", 0.0).toFloat(),
                                        z = v.optDouble("z", 0.0).toFloat()
                                    )
                                }
                            }
                        }
                        add(PoseKeyframe(timeNorm = t, jointOffsets = map))
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}

@Keep
@IgnoreExtraProperties
data class MotionProject(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val prompt: String = "",
    val renderMode: String = RenderMode.STAGE_3D.wireName,
    val aspectRatio: String = AspectRatioMode.RATIO_16_9.wireName,
    val resolution: String = ExportResolution.RES_1080P.wireName,
    val fps: Int = 30,
    val voiceTone: String = "Cinematic Narrator",
    val presetName: String = "Default Studio",
    val sceneCount: Int = 0,
    val totalDurationSec: Double = 0.0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val renderModeEnum: RenderMode get() = RenderMode.fromWire(renderMode)
    val aspectRatioEnum: AspectRatioMode get() = AspectRatioMode.fromWire(aspectRatio)
    val resolutionEnum: ExportResolution get() = ExportResolution.fromWire(resolution)
}

@Keep
@IgnoreExtraProperties
data class MotionScene(
    @DocumentId val id: String = "",
    val userId: String = "",
    val projectId: String = "",
    val orderIndex: Int = 0,
    val title: String = "",
    val narration: String = "",
    val visualPrompt: String = "",
    val cameraAngle: String = CameraAngle.ORBIT.wireName,
    val motionStyle: String = MotionStyle.RUN.wireName,
    val renderStyle: String = RenderMode.STAGE_3D.wireName,
    val durationSec: Double = 4.0,
    val primaryColorHex: String = "#00E5FF",
    val accentColorHex: String = "#FF4D6D",
    val bgColorHex: String = "#0B0E17",
    val poseKeyframesJson: String = "[]",
    val storyboardUri: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val cameraAngleEnum: CameraAngle get() = CameraAngle.fromWire(cameraAngle)
    val motionStyleEnum: MotionStyle get() = MotionStyle.fromWire(motionStyle)
    val renderStyleEnum: RenderMode get() = RenderMode.fromWire(renderStyle)
    val poseKeyframes: List<PoseKeyframe> get() = PoseKeyframe.listFromJson(poseKeyframesJson)
}

@Keep
@IgnoreExtraProperties
data class StudioPreset(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val category: String = PresetCategory.CINEMATIC_3D.wireName,
    val renderMode: String = RenderMode.STAGE_3D.wireName,
    val cameraAngle: String = CameraAngle.ORBIT.wireName,
    val motionStyle: String = MotionStyle.CINEMATIC_PAN.wireName,
    val resolution: String = ExportResolution.RES_1080P.wireName,
    val fps: Int = 30,
    val aspectRatio: String = AspectRatioMode.RATIO_16_9.wireName,
    val voicePitch: Double = 1.0,
    val voiceRate: Double = 1.0,
    val primaryColorHex: String = "#00E5FF",
    val accentColorHex: String = "#FF4D6D",
    val systemPromptTemplate: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val categoryEnum: PresetCategory get() = PresetCategory.fromWire(category)
    val renderModeEnum: RenderMode get() = RenderMode.fromWire(renderMode)
    val cameraAngleEnum: CameraAngle get() = CameraAngle.fromWire(cameraAngle)
    val motionStyleEnum: MotionStyle get() = MotionStyle.fromWire(motionStyle)
    val resolutionEnum: ExportResolution get() = ExportResolution.fromWire(resolution)
    val aspectRatioEnum: AspectRatioMode get() = AspectRatioMode.fromWire(aspectRatio)
}

sealed interface StreamUiState<out T> {
    data object Loading : StreamUiState<Nothing>
    data class Success<T>(val data: T) : StreamUiState<T>
    data class Error(val message: String) : StreamUiState<Nothing>
}

data class WorkflowStepStatus(
    val title: String,
    val isDone: Boolean,
    val isActive: Boolean
)

data class ExportArtifact(
    val id: String,
    val title: String,
    val resolutionLabel: String,
    val fps: Int,
    val aspectRatio: String,
    val durationSec: Double,
    val filePath: String,
    val mediaStoreUri: String,
    val fileSizeBytes: Long,
    val voiceoverWavPath: String?
)
