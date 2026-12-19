package com.example.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiDirectorService
import com.example.ai.VoiceAction
import com.example.audio.VoiceDirectorManager
import com.example.data.AspectRatioMode
import com.example.data.CameraAngle
import com.example.data.ExportArtifact
import com.example.data.ExportResolution
import com.example.data.JointId
import com.example.data.MotionProject
import com.example.data.MotionRepository
import com.example.data.MotionScene
import com.example.data.MotionStyle
import com.example.data.PoseKeyframe
import com.example.data.PresetCategory
import com.example.data.RenderMode
import com.example.data.StreamUiState
import com.example.data.StudioPreset
import com.example.data.Vec3
import com.example.data.WorkflowStepStatus
import com.example.export.Mp4VideoExporter
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

private const val TAG = "StudioViewModel"

enum class StudioTab {
    DIRECTOR,
    STAGE,
    STORYBOARD,
    PRESETS,
    EXPORT
}

sealed interface GenerationUiState {
    data object Idle : GenerationUiState
    data class Generating(val charsReceived: Int, val steps: List<WorkflowStepStatus>) : GenerationUiState
    data class Success(val projectTitle: String, val sceneCount: Int) : GenerationUiState
    data class Error(val message: String) : GenerationUiState
}

@OptIn(ExperimentalCoroutinesApi::class)
class StudioViewModel(
    private val repository: MotionRepository,
    private val aiDirector: AiDirectorService,
    val voiceManager: VoiceDirectorManager,
    private val exporter: Mp4VideoExporter,
    private val filesDir: File,
    val currentUserId: String
) : ViewModel() {

    private val _activeTab = MutableStateFlow(StudioTab.DIRECTOR)
    val activeTab: StateFlow<StudioTab> = _activeTab.asStateFlow()

    private val _selectedProjectId = MutableStateFlow<String?>(null)
    val selectedProjectId: StateFlow<String?> = _selectedProjectId.asStateFlow()

    private val _selectedSceneIndex = MutableStateFlow(0)
    val selectedSceneIndex: StateFlow<Int> = _selectedSceneIndex.asStateFlow()

    private val _activePreset = MutableStateFlow<StudioPreset?>(null)
    val activePreset: StateFlow<StudioPreset?> = _activePreset.asStateFlow()

    private val _generationState = MutableStateFlow<GenerationUiState>(GenerationUiState.Idle)
    val generationState: StateFlow<GenerationUiState> = _generationState.asStateFlow()

    private val _voiceStatusMessage = MutableStateFlow<String?>(null)
    val voiceStatusMessage: StateFlow<String?> = _voiceStatusMessage.asStateFlow()

    private val _isInterpretingVoice = MutableStateFlow(false)
    val isInterpretingVoice: StateFlow<Boolean> = _isInterpretingVoice.asStateFlow()

    private val _isPlaying = MutableStateFlow(true)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _timelineProgress = MutableStateFlow(0f)
    val timelineProgress: StateFlow<Float> = _timelineProgress.asStateFlow()

    private val _stageYawOffset = MutableStateFlow(0f)
    val stageYawOffset: StateFlow<Float> = _stageYawOffset.asStateFlow()

    private val _stagePitchOffset = MutableStateFlow(0f)
    val stagePitchOffset: StateFlow<Float> = _stagePitchOffset.asStateFlow()

    private val _showOnionSkin = MutableStateFlow(true)
    val showOnionSkin: StateFlow<Boolean> = _showOnionSkin.asStateFlow()

    private val _showGrid = MutableStateFlow(true)
    val showGrid: StateFlow<Boolean> = _showGrid.asStateFlow()

    private val _selectedJoint = MutableStateFlow<JointId?>(null)
    val selectedJoint: StateFlow<JointId?> = _selectedJoint.asStateFlow()

    private val _localPoseOffsets = MutableStateFlow<Map<JointId, Vec3>>(emptyMap())
    val localPoseOffsets: StateFlow<Map<JointId, Vec3>> = _localPoseOffsets.asStateFlow()

    private val _storyboardBitmaps = MutableStateFlow<Map<String, Bitmap>>(emptyMap())
    val storyboardBitmaps: StateFlow<Map<String, Bitmap>> = _storyboardBitmaps.asStateFlow()

    private val _generatingArtSceneId = MutableStateFlow<String?>(null)
    val generatingArtSceneId: StateFlow<String?> = _generatingArtSceneId.asStateFlow()

    private val _storyboardError = MutableStateFlow<String?>(null)
    val storyboardError: StateFlow<String?> = _storyboardError.asStateFlow()

    private val _voicePitch = MutableStateFlow(1.0f)
    val voicePitch: StateFlow<Float> = _voicePitch.asStateFlow()

    private val _voiceRate = MutableStateFlow(1.0f)
    val voiceRate: StateFlow<Float> = _voiceRate.asStateFlow()

    private val _isExporting = MutableStateFlow(false)
    val isExporting: StateFlow<Boolean> = _isExporting.asStateFlow()

    private val _exportProgress = MutableStateFlow(0f)
    val exportProgress: StateFlow<Float> = _exportProgress.asStateFlow()

    private val _exportStatus = MutableStateFlow("")
    val exportStatus: StateFlow<String> = _exportStatus.asStateFlow()

    private val _exportError = MutableStateFlow<String?>(null)
    val exportError: StateFlow<String?> = _exportError.asStateFlow()

    private val _exportedArtifacts = MutableStateFlow<List<ExportArtifact>>(emptyList())
    val exportedArtifacts: StateFlow<List<ExportArtifact>> = _exportedArtifacts.asStateFlow()

    private val _actionFeedback = MutableStateFlow<String?>(null)
    val actionFeedback: StateFlow<String?> = _actionFeedback.asStateFlow()

    val projectsState: StateFlow<StreamUiState<List<MotionProject>>> = repository.observeProjects(currentUserId)
        .map<List<MotionProject>, StreamUiState<List<MotionProject>>> { list ->
            if (_selectedProjectId.value == null && list.isNotEmpty()) {
                _selectedProjectId.value = list.first().id
            }
            StreamUiState.Success(list)
        }
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            val root = fsErr ?: error
            Log.w(TAG, "Error observing projects", root)
            emit(StreamUiState.Error(root.message ?: "Failed to load projects"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = StreamUiState.Loading
        )

    val presetsState: StateFlow<StreamUiState<List<StudioPreset>>> = repository.observePresets(currentUserId)
        .map<List<StudioPreset>, StreamUiState<List<StudioPreset>>> { StreamUiState.Success(it) }
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            val root = fsErr ?: error
            Log.w(TAG, "Error observing presets", root)
            emit(StreamUiState.Error(root.message ?: "Failed to load presets"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = StreamUiState.Loading
        )

    val scenesState: StateFlow<StreamUiState<List<MotionScene>>> = _selectedProjectId
        .flatMapLatest { pid ->
            if (pid.isNullOrBlank()) {
                flowOf(StreamUiState.Success(emptyList()))
            } else {
                repository.observeScenes(currentUserId, pid)
                    .map<List<MotionScene>, StreamUiState<List<MotionScene>>> { scenes ->
                        loadCachedStoryboards(scenes)
                        StreamUiState.Success(scenes)
                    }
                    .catch { error ->
                        val fsErr = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (fsErr == null && error is CancellationException) throw error
                        val root = fsErr ?: error
                        Log.w(TAG, "Error observing scenes", root)
                        emit(StreamUiState.Error(root.message ?: "Failed to load scenes"))
                    }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = StreamUiState.Loading
        )

    init {
        viewModelScope.launch {
            repository.seedStarterPresetsIfEmpty()
        }
        startStageTicker()
    }

    private fun startStageTicker() {
        viewModelScope.launch {
            while (true) {
                delay(16L)
                if (_isPlaying.value) {
                    val scenes = (scenesState.value as? StreamUiState.Success)?.data.orEmpty()
                    val activeScene = scenes.getOrNull(_selectedSceneIndex.value)
                    val durationSec = activeScene?.durationSec?.toFloat()?.coerceIn(1f, 60f) ?: 4f
                    val step = 0.016f / durationSec
                    val next = _timelineProgress.value + step
                    if (next >= 1f) {
                        _timelineProgress.value = 0f
                        if (scenes.size > 1) {
                            _selectedSceneIndex.value = (_selectedSceneIndex.value + 1) % scenes.size
                            _localPoseOffsets.value = emptyMap()
                        }
                    } else {
                        _timelineProgress.value = next
                    }
                }
            }
        }
    }

    private fun loadCachedStoryboards(scenes: List<MotionScene>) {
        val currentMap = _storyboardBitmaps.value
        val missing = scenes.filter { !it.storyboardUri.isNullOrBlank() && !currentMap.containsKey(it.id) }
        if (missing.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val loaded = mutableMapOf<String, Bitmap>()
            missing.forEach { scene ->
                val path = scene.storyboardUri ?: return@forEach
                val file = File(path)
                if (file.exists()) {
                    BitmapFactory.decodeFile(file.absolutePath)?.let { bmp ->
                        loaded[scene.id] = bmp
                    }
                }
            }
            if (loaded.isNotEmpty()) {
                _storyboardBitmaps.value = _storyboardBitmaps.value + loaded
            }
        }
    }

    fun selectTab(tab: StudioTab) {
        _activeTab.value = tab
    }

    fun selectProject(projectId: String) {
        _selectedProjectId.value = projectId
        _selectedSceneIndex.value = 0
        _timelineProgress.value = 0f
        _localPoseOffsets.value = emptyMap()
    }

    fun selectScene(index: Int) {
        val scenes = (scenesState.value as? StreamUiState.Success)?.data.orEmpty()
        if (scenes.isEmpty()) return
        _selectedSceneIndex.value = index.coerceIn(0, scenes.lastIndex)
        _timelineProgress.value = 0f
        _localPoseOffsets.value = emptyMap()
        _selectedJoint.value = null
    }

    fun togglePlayback() {
        _isPlaying.value = !_isPlaying.value
    }

    fun setTimelineProgress(progress: Float) {
        _timelineProgress.value = progress.coerceIn(0f, 1f)
    }

    fun orbitCamera(deltaYaw: Float, deltaPitch: Float) {
        _stageYawOffset.value = (_stageYawOffset.value + deltaYaw) % 360f
        _stagePitchOffset.value = (_stagePitchOffset.value + deltaPitch).coerceIn(-40f, 55f)
    }

    fun resetCameraOrbit() {
        _stageYawOffset.value = 0f
        _stagePitchOffset.value = 0f
    }

    fun toggleOnionSkin() {
        _showOnionSkin.value = !_showOnionSkin.value
    }

    fun toggleGrid() {
        _showGrid.value = !_showGrid.value
    }

    fun selectJoint(joint: JointId?) {
        _selectedJoint.value = joint
    }

    fun nudgeJointOffset(joint: JointId, deltaWorld: Vec3) {
        val curr = _localPoseOffsets.value[joint] ?: Vec3(0f, 0f, 0f)
        val updated = Vec3(
            (curr.x + deltaWorld.x).coerceIn(-0.9f, 0.9f),
            (curr.y + deltaWorld.y).coerceIn(-0.9f, 0.9f),
            (curr.z + deltaWorld.z).coerceIn(-0.9f, 0.9f)
        )
        _localPoseOffsets.value = _localPoseOffsets.value + (joint to updated)
    }

    fun clearLocalPoseOffsets() {
        _localPoseOffsets.value = emptyMap()
    }

    fun saveKeyframeToActiveScene() {
        val projectId = _selectedProjectId.value ?: return
        val scenes = (scenesState.value as? StreamUiState.Success)?.data.orEmpty()
        val scene = scenes.getOrNull(_selectedSceneIndex.value) ?: return
        val offsets = _localPoseOffsets.value
        if (offsets.isEmpty()) {
            _actionFeedback.value = "Drag a stickman joint on the stage first to pose a keyframe."
            return
        }
        val existing = scene.poseKeyframes.toMutableList()
        val t = _timelineProgress.value
        existing.removeAll { kotlin.math.abs(it.timeNorm - t) < 0.06f }
        existing.add(PoseKeyframe(timeNorm = t, jointOffsets = offsets))
        val json = PoseKeyframe.listToJson(existing.sortedBy { it.timeNorm }.take(12))

        viewModelScope.launch {
            val res = repository.updateScene(
                projectId = projectId,
                sceneId = scene.id,
                poseKeyframesJson = json
            )
            if (res.isSuccess) {
                _localPoseOffsets.value = emptyMap()
                _actionFeedback.value = "Saved pose keyframe at ${(t * 100).toInt()}%."
            } else {
                _actionFeedback.value = res.exceptionOrNull()?.localizedMessage ?: "Failed to save keyframe."
            }
        }
    }

    fun resetSceneKeyframes() {
        val projectId = _selectedProjectId.value ?: return
        val scenes = (scenesState.value as? StreamUiState.Success)?.data.orEmpty()
        val scene = scenes.getOrNull(_selectedSceneIndex.value) ?: return
        viewModelScope.launch {
            val res = repository.updateScene(projectId = projectId, sceneId = scene.id, poseKeyframesJson = "[]")
            if (res.isSuccess) {
                _localPoseOffsets.value = emptyMap()
                _actionFeedback.value = "Reset custom pose keyframes."
            }
        }
    }

    fun generateProductionFromPrompt(
        promptText: String,
        renderModeOverride: RenderMode? = null
    ) {
        val cleanPrompt = promptText.trim()
        if (cleanPrompt.isEmpty()) {
            _generationState.value = GenerationUiState.Error("Enter a creative prompt or speak a voice command first.")
            return
        }
        viewModelScope.launch {
            val stepsStep1 = listOf(
                WorkflowStepStatus("1. AI Director Script Breakdown", isDone = false, isActive = true),
                WorkflowStepStatus("2. Kinematic Rig & Camera Staging", isDone = false, isActive = false),
                WorkflowStepStatus("3. Voiceover Script & Timing", isDone = false, isActive = false),
                WorkflowStepStatus("4. Cloud Project Synchronization", isDone = false, isActive = false)
            )
            _generationState.value = GenerationUiState.Generating(0, stepsStep1)

            try {
                val generated = aiDirector.generateProduction(
                    userId = currentUserId,
                    prompt = cleanPrompt,
                    renderModeOverride = renderModeOverride,
                    activePreset = _activePreset.value,
                    onProgressChunk = { chars ->
                        _generationState.value = GenerationUiState.Generating(
                            charsReceived = chars,
                            steps = listOf(
                                WorkflowStepStatus("1. AI Director Script Breakdown", isDone = chars > 120, isActive = chars <= 120),
                                WorkflowStepStatus("2. Kinematic Rig & Camera Staging", isDone = chars > 450, isActive = chars in 121..450),
                                WorkflowStepStatus("3. Voiceover Script & Timing", isDone = false, isActive = chars > 450),
                                WorkflowStepStatus("4. Cloud Project Synchronization", isDone = false, isActive = false)
                            )
                        )
                    }
                )

                _generationState.value = GenerationUiState.Generating(
                    charsReceived = 1000,
                    steps = listOf(
                        WorkflowStepStatus("1. AI Director Script Breakdown", isDone = true, isActive = false),
                        WorkflowStepStatus("2. Kinematic Rig & Camera Staging", isDone = true, isActive = false),
                        WorkflowStepStatus("3. Voiceover Script & Timing", isDone = true, isActive = false),
                        WorkflowStepStatus("4. Cloud Project Synchronization", isDone = false, isActive = true)
                    )
                )

                val saveResult = repository.createProjectWithScenes(generated.project, generated.scenes)
                if (saveResult.isSuccess) {
                    val newId = saveResult.getOrNull()!!
                    _selectedProjectId.value = newId
                    _selectedSceneIndex.value = 0
                    _timelineProgress.value = 0f
                    _generationState.value = GenerationUiState.Success(
                        projectTitle = generated.project.title,
                        sceneCount = generated.scenes.size
                    )
                    _activeTab.value = StudioTab.STAGE
                    _isPlaying.value = true
                } else {
                    val err = saveResult.exceptionOrNull()?.localizedMessage ?: "Failed to sync project to cloud."
                    _generationState.value = GenerationUiState.Error(err)
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI production timed out", e)
                _generationState.value = GenerationUiState.Error("AI generation timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI production failed", e)
                _generationState.value = GenerationUiState.Error(
                    e.localizedMessage ?: "AI production failed."
                )
            }
        }
    }

    fun executeVoiceCommand(spokenText: String) {
        val text = spokenText.trim()
        if (text.isEmpty()) return
        viewModelScope.launch {
            _isInterpretingVoice.value = true
            _voiceStatusMessage.value = "Interpreting: \"$text\"..."
            try {
                val intent = aiDirector.interpretVoiceCommand(text)
                _voiceStatusMessage.value = intent.spokenFeedback
                voiceManager.speak(intent.spokenFeedback, _voicePitch.value, _voiceRate.value)

                when (intent.action) {
                    VoiceAction.GENERATE_PRODUCTION -> {
                        val payload = intent.promptPayload.ifBlank { text }
                        generateProductionFromPrompt(payload)
                    }
                    VoiceAction.SET_RENDER_MODE -> {
                        val mode = RenderMode.fromWire(intent.parameter.uppercase())
                        updateActiveSceneStyle(renderStyle = mode)
                        _activeTab.value = StudioTab.STAGE
                    }
                    VoiceAction.SET_CAMERA -> {
                        val cam = CameraAngle.fromWire(intent.parameter.uppercase())
                        updateActiveSceneStyle(cameraAngle = cam)
                        _activeTab.value = StudioTab.STAGE
                    }
                    VoiceAction.SET_MOTION -> {
                        val motion = MotionStyle.fromWire(intent.parameter.uppercase())
                        updateActiveSceneStyle(motionStyle = motion)
                        _activeTab.value = StudioTab.STAGE
                    }
                    VoiceAction.SET_RESOLUTION -> {
                        val res = ExportResolution.fromWire(intent.parameter.uppercase())
                        updateActiveProjectConfig(resolution = res)
                        _activeTab.value = StudioTab.EXPORT
                    }
                    VoiceAction.PLAY -> {
                        _isPlaying.value = true
                        _activeTab.value = StudioTab.STAGE
                    }
                    VoiceAction.PAUSE -> {
                        _isPlaying.value = false
                    }
                    VoiceAction.NEXT_SCENE -> {
                        val scenes = (scenesState.value as? StreamUiState.Success)?.data.orEmpty()
                        if (scenes.isNotEmpty()) {
                            selectScene((_selectedSceneIndex.value + 1) % scenes.size)
                        }
                    }
                    VoiceAction.PREV_SCENE -> {
                        val scenes = (scenesState.value as? StreamUiState.Success)?.data.orEmpty()
                        if (scenes.isNotEmpty()) {
                            selectScene((_selectedSceneIndex.value - 1 + scenes.size) % scenes.size)
                        }
                    }
                    VoiceAction.GENERATE_STORYBOARD_ART -> {
                        val scenes = (scenesState.value as? StreamUiState.Success)?.data.orEmpty()
                        scenes.getOrNull(_selectedSceneIndex.value)?.let {
                            _activeTab.value = StudioTab.STORYBOARD
                            generateStoryboardArtForScene(it)
                        }
                    }
                    VoiceAction.SYNTHESIZE_VOICEOVER -> {
                        val scenes = (scenesState.value as? StreamUiState.Success)?.data.orEmpty()
                        scenes.getOrNull(_selectedSceneIndex.value)?.let {
                            speakSceneNarration(it)
                        }
                    }
                    VoiceAction.EXPORT_VIDEO -> {
                        _activeTab.value = StudioTab.EXPORT
                        exportActiveProject()
                    }
                    VoiceAction.SAVE_PRESET -> {
                        val presetName = intent.parameter.ifBlank { "Voice Preset" }
                        saveCurrentAsPreset(
                            name = presetName,
                            category = PresetCategory.WORKFLOW,
                            promptTemplate = "Voice-created studio workflow preset"
                        )
                        _activeTab.value = StudioTab.PRESETS
                    }
                    VoiceAction.UNKNOWN -> Unit
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Voice command failed", e)
                _voiceStatusMessage.value = e.localizedMessage ?: "Voice command failed."
            } finally {
                _isInterpretingVoice.value = false
            }
        }
    }

    fun updateActiveProjectConfig(
        title: String? = null,
        renderMode: RenderMode? = null,
        aspectRatio: AspectRatioMode? = null,
        resolution: ExportResolution? = null,
        fps: Int? = null,
        voiceTone: String? = null
    ) {
        val pid = _selectedProjectId.value ?: return
        viewModelScope.launch {
            val res = repository.updateProjectSettings(
                projectId = pid,
                title = title,
                renderMode = renderMode,
                aspectRatio = aspectRatio,
                resolution = resolution,
                fps = fps,
                voiceTone = voiceTone
            )
            if (res.isFailure) {
                _actionFeedback.value = res.exceptionOrNull()?.localizedMessage ?: "Project update failed."
            }
        }
    }

    fun updateActiveSceneStyle(
        renderStyle: RenderMode? = null,
        cameraAngle: CameraAngle? = null,
        motionStyle: MotionStyle? = null,
        primaryColorHex: String? = null,
        accentColorHex: String? = null,
        durationSec: Double? = null,
        title: String? = null,
        narration: String? = null
    ) {
        val pid = _selectedProjectId.value ?: return
        val scenes = (scenesState.value as? StreamUiState.Success)?.data.orEmpty()
        val scene = scenes.getOrNull(_selectedSceneIndex.value) ?: return
        updateSceneById(
            projectId = pid,
            sceneId = scene.id,
            renderStyle = renderStyle,
            cameraAngle = cameraAngle,
            motionStyle = motionStyle,
            primaryColorHex = primaryColorHex,
            accentColorHex = accentColorHex,
            durationSec = durationSec,
            title = title,
            narration = narration
        )
    }

    fun updateSceneById(
        projectId: String,
        sceneId: String,
        renderStyle: RenderMode? = null,
        cameraAngle: CameraAngle? = null,
        motionStyle: MotionStyle? = null,
        primaryColorHex: String? = null,
        accentColorHex: String? = null,
        durationSec: Double? = null,
        title: String? = null,
        narration: String? = null,
        visualPrompt: String? = null
    ) {
        viewModelScope.launch {
            val res = repository.updateScene(
                projectId = projectId,
                sceneId = sceneId,
                title = title,
                narration = narration,
                visualPrompt = visualPrompt,
                cameraAngle = cameraAngle,
                motionStyle = motionStyle,
                renderStyle = renderStyle,
                durationSec = durationSec,
                primaryColorHex = primaryColorHex,
                accentColorHex = accentColorHex
            )
            if (res.isFailure) {
                _actionFeedback.value = res.exceptionOrNull()?.localizedMessage ?: "Scene update failed."
            }
        }
    }

    fun addBlankSceneToActiveProject() {
        val pid = _selectedProjectId.value ?: return
        val scenes = (scenesState.value as? StreamUiState.Success)?.data.orEmpty()
        val nextIndex = scenes.size
        val newScene = MotionScene(
            userId = currentUserId,
            projectId = pid,
            orderIndex = nextIndex,
            title = "Scene ${nextIndex + 1}",
            narration = "New animated beat in the sequence.",
            visualPrompt = "Dynamic studio animation shot",
            cameraAngle = CameraAngle.ORBIT.wireName,
            motionStyle = MotionStyle.RUN.wireName,
            renderStyle = RenderMode.STAGE_3D.wireName,
            durationSec = 4.0
        )
        viewModelScope.launch {
            val res = repository.addScene(pid, newScene)
            if (res.isSuccess) {
                val totalDur = scenes.sumOf { it.durationSec } + newScene.durationSec
                repository.updateProjectSettings(
                    projectId = pid,
                    sceneCount = nextIndex + 1,
                    totalDurationSec = totalDur
                )
                _selectedSceneIndex.value = nextIndex
            }
        }
    }

    fun deleteScene(scene: MotionScene) {
        val pid = _selectedProjectId.value ?: return
        viewModelScope.launch {
            val res = repository.deleteScene(pid, scene.id)
            if (res.isSuccess) {
                val scenes = (scenesState.value as? StreamUiState.Success)?.data.orEmpty()
                val remaining = scenes.filter { it.id != scene.id }
                _selectedSceneIndex.value = (_selectedSceneIndex.value).coerceIn(0, (remaining.size - 1).coerceAtLeast(0))
                repository.updateProjectSettings(
                    projectId = pid,
                    sceneCount = remaining.size,
                    totalDurationSec = remaining.sumOf { it.durationSec }
                )
            }
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            val res = repository.deleteProject(projectId)
            if (res.isSuccess && _selectedProjectId.value == projectId) {
                _selectedProjectId.value = null
            }
        }
    }

    fun generateStoryboardArtForScene(scene: MotionScene) {
        val pid = _selectedProjectId.value ?: return
        val projects = (projectsState.value as? StreamUiState.Success)?.data.orEmpty()
        val aspect = projects.firstOrNull { it.id == pid }?.aspectRatioEnum ?: AspectRatioMode.RATIO_16_9

        viewModelScope.launch {
            _generatingArtSceneId.value = scene.id
            _storyboardError.value = null
            try {
                val bitmap = aiDirector.generateStoryboardArt(
                    visualPrompt = scene.visualPrompt.ifBlank { scene.title },
                    aspectRatio = aspect
                )
                val outFile = withContext(Dispatchers.IO) {
                    val dir = File(filesDir, "storyboards").apply { mkdirs() }
                    val file = File(dir, "sb_${scene.id}.png")
                    FileOutputStream(file).use { out ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
                    }
                    file
                }
                _storyboardBitmaps.value = _storyboardBitmaps.value + (scene.id to bitmap)
                repository.updateScene(
                    projectId = pid,
                    sceneId = scene.id,
                    storyboardUri = outFile.absolutePath
                )
                _actionFeedback.value = "Storyboard frame generated for '${scene.title}'."
            } catch (e: TimeoutCancellationException) {
                _storyboardError.value = "Storyboard image timed out after 60s. Please retry."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Storyboard art generation failed", e)
                _storyboardError.value = e.localizedMessage ?: "Storyboard generation failed."
            } finally {
                _generatingArtSceneId.value = null
            }
        }
    }

    fun setVoiceSettings(pitch: Float, rate: Float) {
        _voicePitch.value = pitch.coerceIn(0.5f, 2.0f)
        _voiceRate.value = rate.coerceIn(0.5f, 2.0f)
    }

    fun speakSceneNarration(scene: MotionScene) {
        val text = scene.narration.ifBlank { scene.title }
        voiceManager.speak(text, _voicePitch.value, _voiceRate.value)
    }

    fun applyPreset(preset: StudioPreset) {
        _activePreset.value = preset
        _voicePitch.value = preset.voicePitch.toFloat().coerceIn(0.5f, 2.0f)
        _voiceRate.value = preset.voiceRate.toFloat().coerceIn(0.5f, 2.0f)
        val pid = _selectedProjectId.value
        if (pid != null) {
            viewModelScope.launch {
                repository.updateProjectSettings(
                    projectId = pid,
                    renderMode = preset.renderModeEnum,
                    aspectRatio = preset.aspectRatioEnum,
                    resolution = preset.resolutionEnum,
                    fps = preset.fps,
                    presetName = preset.name
                )
                val scenes = (scenesState.value as? StreamUiState.Success)?.data.orEmpty()
                scenes.getOrNull(_selectedSceneIndex.value)?.let { scene ->
                    repository.updateScene(
                        projectId = pid,
                        sceneId = scene.id,
                        renderStyle = preset.renderModeEnum,
                        cameraAngle = preset.cameraAngleEnum,
                        motionStyle = preset.motionStyleEnum,
                        primaryColorHex = preset.primaryColorHex,
                        accentColorHex = preset.accentColorHex
                    )
                }
            }
        }
        _actionFeedback.value = "Applied preset '${preset.name}'."
    }

    fun saveCurrentAsPreset(
        name: String,
        category: PresetCategory,
        promptTemplate: String
    ) {
        val projects = (projectsState.value as? StreamUiState.Success)?.data.orEmpty()
        val proj = projects.firstOrNull { it.id == _selectedProjectId.value }
        val scenes = (scenesState.value as? StreamUiState.Success)?.data.orEmpty()
        val scene = scenes.getOrNull(_selectedSceneIndex.value)

        val preset = StudioPreset(
            userId = currentUserId,
            name = name.trim().take(60).ifEmpty { "Studio Preset" },
            category = category.wireName,
            renderMode = scene?.renderStyle ?: proj?.renderMode ?: RenderMode.STAGE_3D.wireName,
            cameraAngle = scene?.cameraAngle ?: CameraAngle.ORBIT.wireName,
            motionStyle = scene?.motionStyle ?: MotionStyle.RUN.wireName,
            resolution = proj?.resolution ?: ExportResolution.RES_1080P.wireName,
            fps = proj?.fps ?: 30,
            aspectRatio = proj?.aspectRatio ?: AspectRatioMode.RATIO_16_9.wireName,
            voicePitch = _voicePitch.value.toDouble(),
            voiceRate = _voiceRate.value.toDouble(),
            primaryColorHex = scene?.primaryColorHex ?: "#00E5FF",
            accentColorHex = scene?.accentColorHex ?: "#FF4D6D",
            systemPromptTemplate = promptTemplate.trim().take(1000)
        )
        viewModelScope.launch {
            val res = repository.savePreset(preset)
            _actionFeedback.value = if (res.isSuccess) {
                "Synced preset '${preset.name}' to cloud."
            } else {
                res.exceptionOrNull()?.localizedMessage ?: "Failed to save preset."
            }
        }
    }

    fun deletePreset(presetId: String) {
        viewModelScope.launch {
            val res = repository.deletePreset(presetId)
            if (res.isSuccess && _activePreset.value?.id == presetId) {
                _activePreset.value = null
            }
        }
    }

    fun exportActiveProject(includeVoiceoverWav: Boolean = true) {
        val projects = (projectsState.value as? StreamUiState.Success)?.data.orEmpty()
        val project = projects.firstOrNull { it.id == _selectedProjectId.value }
        val scenes = (scenesState.value as? StreamUiState.Success)?.data.orEmpty()
        if (project == null || scenes.isEmpty()) {
            _exportError.value = "Select or generate a project with at least one scene before exporting."
            return
        }
        if (_isExporting.value) return

        viewModelScope.launch {
            _isExporting.value = true
            _exportProgress.value = 0f
            _exportError.value = null
            _exportStatus.value = "Preparing export pipeline..."
            try {
                var wavFile: File? = null
                if (includeVoiceoverWav) {
                    val fullNarration = scenes.mapNotNull { it.narration.takeIf { n -> n.isNotBlank() } }.joinToString(". ")
                    if (fullNarration.isNotBlank()) {
                        _exportStatus.value = "Synthesizing AI voiceover WAV track..."
                        val audioDir = File(filesDir, "voiceovers").apply { mkdirs() }
                        val candidate = File(audioDir, "vo_${project.id}_${System.currentTimeMillis()}.wav")
                        val ok = voiceManager.synthesizeToWav(fullNarration, candidate, _voicePitch.value, _voiceRate.value)
                        if (ok && candidate.exists()) wavFile = candidate
                    }
                }

                val artifact = exporter.exportProjectToMp4(
                    project = project,
                    scenes = scenes,
                    storyboardBitmaps = _storyboardBitmaps.value,
                    voiceoverWavFile = wavFile,
                    onProgress = { progress, status ->
                        _exportProgress.value = progress
                        _exportStatus.value = status
                    }
                )
                _exportedArtifacts.value = listOf(artifact) + _exportedArtifacts.value
                _actionFeedback.value = "Exported ${artifact.resolutionLabel} MP4!"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "MP4 export failed", e)
                _exportError.value = e.localizedMessage ?: "Video export failed."
            } finally {
                _isExporting.value = false
            }
        }
    }

    fun clearActionFeedback() {
        _actionFeedback.value = null
    }

    fun clearStoryboardError() {
        _storyboardError.value = null
    }

    override fun onCleared() {
        super.onCleared()
        voiceManager.release()
    }
}
