package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.AspectRatioMode
import com.example.data.CameraAngle
import com.example.data.MotionScene
import com.example.data.MotionStyle
import com.example.data.PoseKeyframe
import com.example.data.RenderMode
import com.example.data.StreamUiState
import com.example.engine.StageRenderer
import com.example.ui.StudioTab
import com.example.ui.StudioViewModel

private data class PalettePair(
    val label: String,
    val primaryHex: String,
    val accentHex: String
)

private val STUDIO_PALETTES = listOf(
    PalettePair("Neon Cyan", "#00E5FF", "#FF4D6D"),
    PalettePair("Solar Gold", "#FFB703", "#FB8500"),
    PalettePair("Kinetic Mint", "#22D3A6", "#38BDF8"),
    PalettePair("Plasma Violet", "#C084FC", "#F472B6"),
    PalettePair("Crimson Strike", "#FB7185", "#FACC15")
)

@Composable
fun StageEditorScreen(
    viewModel: StudioViewModel,
    modifier: Modifier = Modifier
) {
    val projectsState by viewModel.projectsState.collectAsStateWithLifecycle()
    val selectedProjectId by viewModel.selectedProjectId.collectAsStateWithLifecycle()
    val scenesState by viewModel.scenesState.collectAsStateWithLifecycle()
    val selectedSceneIndex by viewModel.selectedSceneIndex.collectAsStateWithLifecycle()
    val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
    val timelineProgress by viewModel.timelineProgress.collectAsStateWithLifecycle()
    val yawOffset by viewModel.stageYawOffset.collectAsStateWithLifecycle()
    val pitchOffset by viewModel.stagePitchOffset.collectAsStateWithLifecycle()
    val showOnionSkin by viewModel.showOnionSkin.collectAsStateWithLifecycle()
    val showGrid by viewModel.showGrid.collectAsStateWithLifecycle()
    val selectedJoint by viewModel.selectedJoint.collectAsStateWithLifecycle()
    val localPoseOffsets by viewModel.localPoseOffsets.collectAsStateWithLifecycle()
    val storyboardBitmaps by viewModel.storyboardBitmaps.collectAsStateWithLifecycle()

    val projects = (projectsState as? StreamUiState.Success)?.data.orEmpty()
    val activeProject = projects.firstOrNull { it.id == selectedProjectId }
    val scenes = (scenesState as? StreamUiState.Success)?.data.orEmpty()
    val activeScene = scenes.getOrNull(selectedSceneIndex)

    if (activeProject == null || activeScene == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "No Active Stage Timeline",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Generate an AI production in AI Studio to unlock real-time 3D & Stickman rigging.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = { viewModel.selectTab(StudioTab.DIRECTOR) },
                    modifier = Modifier.testTag("go_to_director_button")
                ) {
                    Text("Open AI Studio")
                }
            }
        }
        return
    }

    val previewScene = remember(activeScene, localPoseOffsets, timelineProgress) {
        if (localPoseOffsets.isEmpty()) {
            activeScene
        } else {
            val merged = activeScene.poseKeyframes.toMutableList()
            merged.removeAll { kotlin.math.abs(it.timeNorm - timelineProgress) < 0.06f }
            merged.add(PoseKeyframe(timeNorm = timelineProgress, jointOffsets = localPoseOffsets))
            activeScene.copy(poseKeyframesJson = PoseKeyframe.listToJson(merged.sortedBy { it.timeNorm }))
        }
    }

    val aspectRatio = when (activeProject.aspectRatioEnum) {
        AspectRatioMode.RATIO_16_9 -> 16f / 9f
        AspectRatioMode.RATIO_9_16 -> 0.85f
        AspectRatioMode.RATIO_1_1 -> 1f
    }

    var canvasSize by remember { mutableStateOf(IntSize(800, 450)) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 820.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(aspectRatio)
                                .clip(RoundedCornerShape(16.dp))
                                .onSizeChanged { canvasSize = it }
                                .pointerInput(
                                    previewScene.id,
                                    previewScene.renderStyleEnum,
                                    timelineProgress,
                                    yawOffset,
                                    pitchOffset
                                ) {
                                    detectDragGestures(
                                        onDragStart = { offset ->
                                            if (previewScene.renderStyleEnum == RenderMode.STICKMAN_2D) {
                                                val joint = StageRenderer.findNearestJoint(
                                                    touchX = offset.x,
                                                    touchY = offset.y,
                                                    width = canvasSize.width.toFloat(),
                                                    height = canvasSize.height.toFloat(),
                                                    scene = previewScene,
                                                    normalizedTime = timelineProgress,
                                                    userYawOffset = yawOffset,
                                                    userPitchOffset = pitchOffset
                                                )
                                                viewModel.selectJoint(joint)
                                            }
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            val currentJoint = selectedJoint
                                            if (previewScene.renderStyleEnum == RenderMode.STICKMAN_2D && currentJoint != null) {
                                                val delta = StageRenderer.screenDeltaToWorldOffset(
                                                    dxPx = dragAmount.x,
                                                    dyPx = dragAmount.y,
                                                    width = canvasSize.width.toFloat(),
                                                    height = canvasSize.height.toFloat()
                                                )
                                                viewModel.nudgeJointOffset(currentJoint, delta)
                                            } else {
                                                viewModel.orbitCamera(
                                                    deltaYaw = dragAmount.x * 0.35f,
                                                    deltaPitch = dragAmount.y * 0.25f
                                                )
                                            }
                                        },
                                        onDragEnd = {
                                            viewModel.selectJoint(null)
                                        }
                                    )
                                }
                        ) {
                            Canvas(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("stage_live_canvas")
                            ) {
                                val bmp = storyboardBitmaps[activeScene.id]
                                drawIntoCanvas { composeCanvas ->
                                    StageRenderer.renderFrame(
                                        canvas = composeCanvas.nativeCanvas,
                                        width = size.width.toInt(),
                                        height = size.height.toInt(),
                                        scene = previewScene,
                                        normalizedTime = timelineProgress,
                                        userYawOffset = yawOffset,
                                        userPitchOffset = pitchOffset,
                                        showGrid = showGrid,
                                        showOnionSkin = showOnionSkin,
                                        selectedJoint = selectedJoint,
                                        storyboardBitmap = bmp,
                                        showSubtitles = true
                                    )
                                }
                            }

                            Surface(
                                color = MaterialTheme.colorScheme.background.copy(alpha = 0.78f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(10.dp)
                            ) {
                                val gestureHint = if (activeScene.renderStyleEnum == RenderMode.STICKMAN_2D) {
                                    selectedJoint?.let { "Posing: ${it.label}" } ?: "Drag any stickman joint to pose"
                                } else {
                                    "Drag stage to orbit 3D camera"
                                }
                                Text(
                                    text = "${activeScene.renderStyleEnum.label} • $gestureHint",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }

                        Spacer(Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            IconButton(
                                onClick = { viewModel.togglePlayback() },
                                modifier = Modifier.testTag("stage_play_pause_button")
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = stringResource(R.string.cd_play_pause),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            Slider(
                                value = timelineProgress,
                                onValueChange = { viewModel.setTimelineProgress(it) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("stage_timeline_slider")
                            )
                            IconButton(onClick = { viewModel.toggleOnionSkin() }) {
                                Icon(
                                    imageVector = Icons.Filled.Layers,
                                    contentDescription = "Toggle onion skin",
                                    tint = if (showOnionSkin) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { viewModel.toggleGrid() }) {
                                Icon(
                                    imageVector = Icons.Filled.GridOn,
                                    contentDescription = "Toggle stage grid",
                                    tint = if (showGrid) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { viewModel.resetCameraOrbit() }) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = "Reset camera orbit",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    scenes.forEachIndexed { idx, scene ->
                        val selected = idx == selectedSceneIndex
                        FilterChip(
                            selected = selected,
                            onClick = { viewModel.selectScene(idx) },
                            label = {
                                Text(
                                    text = "${idx + 1}. ${scene.title}",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                    OutlinedButton(
                        onClick = { viewModel.addBlankSceneToActiveProject() },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(Icons.Filled.AddCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add Scene")
                    }
                }
            }

            if (activeScene.renderStyleEnum == RenderMode.STICKMAN_2D || localPoseOffsets.isNotEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = { viewModel.saveKeyframeToActiveScene() },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("save_keyframe_button")
                            ) {
                                Icon(Icons.Filled.BookmarkAdd, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Save Keyframe (${activeScene.poseKeyframes.size})")
                            }
                            OutlinedButton(
                                onClick = { viewModel.resetSceneKeyframes() },
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("reset_keyframes_button")
                            ) {
                                Icon(Icons.Filled.Restore, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Reset")
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Render Mode", style = MaterialTheme.typography.titleMedium)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            RenderMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = activeScene.renderStyleEnum == mode,
                                    onClick = { viewModel.updateActiveSceneStyle(renderStyle = mode) },
                                    label = { Text(mode.label) }
                                )
                            }
                        }

                        Text("Camera Rig", style = MaterialTheme.typography.titleMedium)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CameraAngle.entries.forEach { cam ->
                                FilterChip(
                                    selected = activeScene.cameraAngleEnum == cam,
                                    onClick = { viewModel.updateActiveSceneStyle(cameraAngle = cam) },
                                    label = { Text(cam.label) }
                                )
                            }
                        }

                        Text("Motion Choreography", style = MaterialTheme.typography.titleMedium)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MotionStyle.entries.forEach { motion ->
                                FilterChip(
                                    selected = activeScene.motionStyleEnum == motion,
                                    onClick = { viewModel.updateActiveSceneStyle(motionStyle = motion) },
                                    label = { Text(motion.label) }
                                )
                            }
                        }

                        Text("Rig Color Palette", style = MaterialTheme.typography.titleMedium)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            STUDIO_PALETTES.forEach { palette ->
                                val selected = activeScene.primaryColorHex.equals(palette.primaryHex, true)
                                val pColor = remember(palette.primaryHex) {
                                    Color(android.graphics.Color.parseColor(palette.primaryHex))
                                }
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clickable {
                                            viewModel.updateActiveSceneStyle(
                                                primaryColorHex = palette.primaryHex,
                                                accentColorHex = palette.accentHex
                                            )
                                        }
                                        .padding(4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(pColor)
                                            .border(
                                                width = if (selected) 3.dp else 1.dp,
                                                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                                                shape = CircleShape
                                            )
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = palette.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
