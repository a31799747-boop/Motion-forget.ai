package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class MotionRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    private fun sanitizeHex(hex: String, fallback: String): String {
        val cleaned = hex.trim()
        return if (Regex("^#[0-9A-Fa-f]{6,8}$").matches(cleaned)) cleaned else fallback
    }

    fun observeProjects(userId: String): Flow<List<MotionProject>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user changed; refusing cross-user query." }
        val path = "users/$uid/projects"
        emitAll(
            db.collection("users").document(uid).collection("projects")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        MotionProject::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeScenes(userId: String, projectId: String): Flow<List<MotionScene>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user changed; refusing cross-user query." }
        if (projectId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$uid/projects/$projectId/scenes"
        emitAll(
            db.collection("users").document(uid)
                .collection("projects").document(projectId)
                .collection("scenes")
                .orderBy("orderIndex", Query.Direction.ASCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        MotionScene::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observePresets(userId: String): Flow<List<StudioPreset>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Signed-in user changed; refusing cross-user query." }
        val path = "users/$uid/presets"
        emitAll(
            db.collection("users").document(uid).collection("presets")
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        StudioPreset::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    val toLog = fsErr ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createProjectWithScenes(
        project: MotionProject,
        scenes: List<MotionScene>
    ): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects"
        return try {
            val uid = requireUserId()
            val projRef = db.collection("users").document(uid).collection("projects").document()
            val projId = projRef.id
            docPath = projRef.path

            val safeTitle = project.title.trim().take(80).ifEmpty { "Untitled Motion" }
            val safePrompt = project.prompt.trim().take(2000).ifEmpty { "Custom animation scene" }
            val safeFps = if (project.fps in listOf(24, 30, 60)) project.fps else 30
            val clippedScenes = scenes.take(24)
            val totalDur = clippedScenes.sumOf { it.durationSec.coerceIn(1.0, 60.0) }.coerceIn(0.0, 600.0)

            val batch = db.batch()
            val projectMap = mapOf(
                "userId" to uid,
                "title" to safeTitle,
                "prompt" to safePrompt,
                "renderMode" to RenderMode.fromWire(project.renderMode).wireName,
                "aspectRatio" to AspectRatioMode.fromWire(project.aspectRatio).wireName,
                "resolution" to ExportResolution.fromWire(project.resolution).wireName,
                "fps" to safeFps,
                "voiceTone" to project.voiceTone.trim().take(40).ifEmpty { "Cinematic" },
                "presetName" to project.presetName.trim().take(60),
                "sceneCount" to clippedScenes.size,
                "totalDurationSec" to totalDur,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            batch.set(projRef, projectMap)

            clippedScenes.forEachIndexed { idx, scene ->
                val sceneRef = projRef.collection("scenes").document()
                val sceneMap = buildSceneCreateMap(uid, projId, idx, scene)
                batch.set(sceneRef, sceneMap)
            }

            batch.commit().await()
            Result.success(projId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    private fun buildSceneCreateMap(
        uid: String,
        projectId: String,
        orderIndex: Int,
        scene: MotionScene
    ): Map<String, Any> {
        val raw = mutableMapOf<String, Any?>(
            "userId" to uid,
            "projectId" to projectId,
            "orderIndex" to orderIndex.coerceIn(0, 50),
            "title" to scene.title.trim().take(80).ifEmpty { "Scene ${orderIndex + 1}" },
            "narration" to scene.narration.trim().take(1000),
            "visualPrompt" to scene.visualPrompt.trim().take(1000),
            "cameraAngle" to CameraAngle.fromWire(scene.cameraAngle).wireName,
            "motionStyle" to MotionStyle.fromWire(scene.motionStyle).wireName,
            "renderStyle" to RenderMode.fromWire(scene.renderStyle).wireName,
            "durationSec" to scene.durationSec.coerceIn(1.0, 60.0),
            "primaryColorHex" to sanitizeHex(scene.primaryColorHex, "#00E5FF"),
            "accentColorHex" to sanitizeHex(scene.accentColorHex, "#FF4D6D"),
            "bgColorHex" to sanitizeHex(scene.bgColorHex, "#0B0E17"),
            "poseKeyframesJson" to scene.poseKeyframesJson.take(16000).ifEmpty { "[]" },
            "storyboardUri" to scene.storyboardUri?.take(400)?.takeIf { it.isNotBlank() },
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }

    suspend fun addScene(projectId: String, scene: MotionScene): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects/$projectId/scenes"
        return try {
            val uid = requireUserId()
            require(projectId.isNotBlank()) { "Project ID cannot be blank." }
            val projRef = db.collection("users").document(uid).collection("projects").document(projectId)
            val sceneRef = projRef.collection("scenes").document()
            docPath = sceneRef.path
            val sceneMap = buildSceneCreateMap(uid, projectId, scene.orderIndex, scene)
            sceneRef.set(sceneMap).await()
            Result.success(sceneRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateProjectSettings(
        projectId: String,
        title: String? = null,
        renderMode: RenderMode? = null,
        aspectRatio: AspectRatioMode? = null,
        resolution: ExportResolution? = null,
        fps: Int? = null,
        voiceTone: String? = null,
        presetName: String? = null,
        sceneCount: Int? = null,
        totalDurationSec: Double? = null
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects/$projectId"
        return try {
            val uid = requireUserId()
            require(projectId.isNotBlank()) { "Project ID cannot be blank." }
            val docRef = db.collection("users").document(uid).collection("projects").document(projectId)
            docPath = docRef.path
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            title?.let { updates["title"] = it.trim().take(80).ifEmpty { "Motion Project" } }
            renderMode?.let { updates["renderMode"] = it.wireName }
            aspectRatio?.let { updates["aspectRatio"] = it.wireName }
            resolution?.let { updates["resolution"] = it.wireName }
            fps?.let { updates["fps"] = if (it in listOf(24, 30, 60)) it else 30 }
            voiceTone?.let { updates["voiceTone"] = it.trim().take(40).ifEmpty { "Cinematic" } }
            presetName?.let { updates["presetName"] = it.trim().take(60) }
            sceneCount?.let { updates["sceneCount"] = it.coerceIn(0, 24) }
            totalDurationSec?.let { updates["totalDurationSec"] = it.coerceIn(0.0, 600.0) }
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateScene(
        projectId: String,
        sceneId: String,
        title: String? = null,
        narration: String? = null,
        visualPrompt: String? = null,
        cameraAngle: CameraAngle? = null,
        motionStyle: MotionStyle? = null,
        renderStyle: RenderMode? = null,
        durationSec: Double? = null,
        primaryColorHex: String? = null,
        accentColorHex: String? = null,
        bgColorHex: String? = null,
        poseKeyframesJson: String? = null,
        storyboardUri: String? = null,
        orderIndex: Int? = null
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects/$projectId/scenes/$sceneId"
        return try {
            val uid = requireUserId()
            require(projectId.isNotBlank() && sceneId.isNotBlank()) { "Project and Scene ID required." }
            val docRef = db.collection("users").document(uid)
                .collection("projects").document(projectId)
                .collection("scenes").document(sceneId)
            docPath = docRef.path
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            orderIndex?.let { updates["orderIndex"] = it.coerceIn(0, 50) }
            title?.let { updates["title"] = it.trim().take(80).ifEmpty { "Scene" } }
            narration?.let { updates["narration"] = it.trim().take(1000) }
            visualPrompt?.let { updates["visualPrompt"] = it.trim().take(1000) }
            cameraAngle?.let { updates["cameraAngle"] = it.wireName }
            motionStyle?.let { updates["motionStyle"] = it.wireName }
            renderStyle?.let { updates["renderStyle"] = it.wireName }
            durationSec?.let { updates["durationSec"] = it.coerceIn(1.0, 60.0) }
            primaryColorHex?.let { updates["primaryColorHex"] = sanitizeHex(it, "#00E5FF") }
            accentColorHex?.let { updates["accentColorHex"] = sanitizeHex(it, "#FF4D6D") }
            bgColorHex?.let { updates["bgColorHex"] = sanitizeHex(it, "#0B0E17") }
            poseKeyframesJson?.let { updates["poseKeyframesJson"] = it.take(16000).ifEmpty { "[]" } }
            storyboardUri?.takeIf { it.isNotBlank() }?.let { updates["storyboardUri"] = it.take(400) }
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteScene(projectId: String, sceneId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects/$projectId/scenes/$sceneId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
                .collection("projects").document(projectId)
                .collection("scenes").document(sceneId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteProject(projectId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/projects/$projectId"
        return try {
            val uid = requireUserId()
            val projRef = db.collection("users").document(uid).collection("projects").document(projectId)
            docPath = projRef.path
            val scenesSnap = projRef.collection("scenes").get().await()
            val batch = db.batch()
            scenesSnap.documents.forEach { batch.delete(it.reference) }
            batch.delete(projRef)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun savePreset(preset: StudioPreset): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/presets"
        return try {
            val uid = requireUserId()
            val col = db.collection("users").document(uid).collection("presets")
            val isUpdate = preset.id.isNotBlank()
            val docRef = if (isUpdate) col.document(preset.id) else col.document()
            docPath = docRef.path

            val safeFps = if (preset.fps in listOf(24, 30, 60)) preset.fps else 30
            if (isUpdate) {
                docRef.update(
                    mapOf(
                        "name" to preset.name.trim().take(60).ifEmpty { "Custom Preset" },
                        "category" to PresetCategory.fromWire(preset.category).wireName,
                        "renderMode" to RenderMode.fromWire(preset.renderMode).wireName,
                        "cameraAngle" to CameraAngle.fromWire(preset.cameraAngle).wireName,
                        "motionStyle" to MotionStyle.fromWire(preset.motionStyle).wireName,
                        "resolution" to ExportResolution.fromWire(preset.resolution).wireName,
                        "fps" to safeFps,
                        "aspectRatio" to AspectRatioMode.fromWire(preset.aspectRatio).wireName,
                        "voicePitch" to preset.voicePitch.coerceIn(0.5, 2.0),
                        "voiceRate" to preset.voiceRate.coerceIn(0.5, 2.0),
                        "primaryColorHex" to sanitizeHex(preset.primaryColorHex, "#00E5FF"),
                        "accentColorHex" to sanitizeHex(preset.accentColorHex, "#FF4D6D"),
                        "systemPromptTemplate" to preset.systemPromptTemplate.trim().take(1000),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "name" to preset.name.trim().take(60).ifEmpty { "Custom Preset" },
                        "category" to PresetCategory.fromWire(preset.category).wireName,
                        "renderMode" to RenderMode.fromWire(preset.renderMode).wireName,
                        "cameraAngle" to CameraAngle.fromWire(preset.cameraAngle).wireName,
                        "motionStyle" to MotionStyle.fromWire(preset.motionStyle).wireName,
                        "resolution" to ExportResolution.fromWire(preset.resolution).wireName,
                        "fps" to safeFps,
                        "aspectRatio" to AspectRatioMode.fromWire(preset.aspectRatio).wireName,
                        "voicePitch" to preset.voicePitch.coerceIn(0.5, 2.0),
                        "voiceRate" to preset.voiceRate.coerceIn(0.5, 2.0),
                        "primaryColorHex" to sanitizeHex(preset.primaryColorHex, "#00E5FF"),
                        "accentColorHex" to sanitizeHex(preset.accentColorHex, "#FF4D6D"),
                        "systemPromptTemplate" to preset.systemPromptTemplate.trim().take(1000),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deletePreset(presetId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/presets/$presetId"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("presets").document(presetId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun seedStarterPresetsIfEmpty(): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/presets"
        return try {
            val uid = requireUserId()
            val col = db.collection("users").document(uid).collection("presets")
            docPath = col.path
            val existingSnap = col.limit(1).get().await()
            if (!existingSnap.isEmpty) return Result.success(Unit)

            val defaults = listOf(
                StudioPreset(
                    userId = uid,
                    name = "Stickman Dojo Action",
                    category = PresetCategory.STICKMAN.wireName,
                    renderMode = RenderMode.STICKMAN_2D.wireName,
                    cameraAngle = CameraAngle.LOW_ANGLE.wireName,
                    motionStyle = MotionStyle.FIGHT_KICK.wireName,
                    resolution = ExportResolution.RES_1080P.wireName,
                    fps = 60,
                    aspectRatio = AspectRatioMode.RATIO_16_9.wireName,
                    voicePitch = 0.92,
                    voiceRate = 1.08,
                    primaryColorHex = "#00E5FF",
                    accentColorHex = "#FF4D6D",
                    systemPromptTemplate = "High-energy martial arts stickman choreography with kinetic trails"
                ),
                StudioPreset(
                    userId = uid,
                    name = "3D Cinema Orbit 4K",
                    category = PresetCategory.CINEMATIC_3D.wireName,
                    renderMode = RenderMode.STAGE_3D.wireName,
                    cameraAngle = CameraAngle.ORBIT.wireName,
                    motionStyle = MotionStyle.CINEMATIC_PAN.wireName,
                    resolution = ExportResolution.RES_4K.wireName,
                    fps = 60,
                    aspectRatio = AspectRatioMode.RATIO_16_9.wireName,
                    voicePitch = 0.95,
                    voiceRate = 0.96,
                    primaryColorHex = "#38BDF8",
                    accentColorHex = "#FFB703",
                    systemPromptTemplate = "3D studio stage with dramatic volumetric rim lighting and smooth orbital camera"
                ),
                StudioPreset(
                    userId = uid,
                    name = "Vertical Reels Storyboard",
                    category = PresetCategory.STORYBOARD.wireName,
                    renderMode = RenderMode.HYBRID.wireName,
                    cameraAngle = CameraAngle.TRACKING.wireName,
                    motionStyle = MotionStyle.RUN.wireName,
                    resolution = ExportResolution.RES_1080P.wireName,
                    fps = 30,
                    aspectRatio = AspectRatioMode.RATIO_9_16.wireName,
                    voicePitch = 1.05,
                    voiceRate = 1.12,
                    primaryColorHex = "#22D3A6",
                    accentColorHex = "#FF4D6D",
                    systemPromptTemplate = "Fast-paced 9:16 storyboard video with crisp hook narration"
                )
            )

            val batch = db.batch()
            defaults.forEach { preset ->
                val ref = col.document()
                batch.set(
                    ref,
                    mapOf(
                        "userId" to uid,
                        "name" to preset.name,
                        "category" to preset.category,
                        "renderMode" to preset.renderMode,
                        "cameraAngle" to preset.cameraAngle,
                        "motionStyle" to preset.motionStyle,
                        "resolution" to preset.resolution,
                        "fps" to preset.fps,
                        "aspectRatio" to preset.aspectRatio,
                        "voicePitch" to preset.voicePitch,
                        "voiceRate" to preset.voiceRate,
                        "primaryColorHex" to preset.primaryColorHex,
                        "accentColorHex" to preset.accentColorHex,
                        "systemPromptTemplate" to preset.systemPromptTemplate,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }
}
