package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.MotionScene
import com.example.data.StreamUiState
import com.example.ui.StudioTab
import com.example.ui.StudioViewModel

@Composable
fun StoryboardScreen(
    viewModel: StudioViewModel,
    modifier: Modifier = Modifier
) {
    val selectedProjectId by viewModel.selectedProjectId.collectAsStateWithLifecycle()
    val scenesState by viewModel.scenesState.collectAsStateWithLifecycle()
    val bitmaps by viewModel.storyboardBitmaps.collectAsStateWithLifecycle()
    val generatingArtSceneId by viewModel.generatingArtSceneId.collectAsStateWithLifecycle()
    val storyboardError by viewModel.storyboardError.collectAsStateWithLifecycle()
    val voicePitch by viewModel.voicePitch.collectAsStateWithLifecycle()
    val voiceRate by viewModel.voiceRate.collectAsStateWithLifecycle()
    val isSpeaking by viewModel.voiceManager.isSpeaking.collectAsStateWithLifecycle()

    val scenes = (scenesState as? StreamUiState.Success)?.data.orEmpty()
    val pid = selectedProjectId

    if (pid.isNullOrBlank() || scenes.isEmpty()) {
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
                Text("Storyboard & Voiceover Suite", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "Create or select a production in AI Studio to edit storyboard frames and synthesize voiceovers.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(onClick = { viewModel.selectTab(StudioTab.DIRECTOR) }) {
                    Text("Open AI Studio")
                }
            }
        }
        return
    }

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
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.GraphicEq,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "AI Voiceover Synthesizer",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            if (isSpeaking) {
                                OutlinedButton(
                                    onClick = { viewModel.voiceManager.stopSpeaking() },
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("Stop Audio")
                                }
                            }
                        }

                        Text(
                            text = "Voice Pitch: ${"%.2f".format(voicePitch)}x",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Slider(
                            value = voicePitch,
                            onValueChange = { viewModel.setVoiceSettings(it, voiceRate) },
                            valueRange = 0.6f..1.6f
                        )

                        Text(
                            text = "Speaking Rate: ${"%.2f".format(voiceRate)}x",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Slider(
                            value = voiceRate,
                            onValueChange = { viewModel.setVoiceSettings(voicePitch, it) },
                            valueRange = 0.6f..1.6f
                        )
                    }
                }
            }

            if (storyboardError != null) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = storyboardError!!,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                onClick = { viewModel.clearStoryboardError() },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("Dismiss")
                            }
                        }
                    }
                }
            }

            itemsIndexed(scenes, key = { _, s -> s.id }) { index, scene ->
                StoryboardSceneCard(
                    index = index,
                    scene = scene,
                    bitmap = bitmaps[scene.id],
                    isGeneratingArt = generatingArtSceneId == scene.id,
                    canDelete = scenes.size > 1,
                    onSaveEdits = { title, narration, visualPrompt, duration ->
                        viewModel.updateSceneById(
                            projectId = pid,
                            sceneId = scene.id,
                            title = title,
                            narration = narration,
                            visualPrompt = visualPrompt,
                            durationSec = duration
                        )
                    },
                    onGenerateArt = { viewModel.generateStoryboardArtForScene(scene) },
                    onSpeakNarration = { viewModel.speakSceneNarration(scene) },
                    onDeleteScene = { viewModel.deleteScene(scene) }
                )
            }

            item {
                OutlinedButton(
                    onClick = { viewModel.addBlankSceneToActiveProject() },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("storyboard_add_scene_button")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Add Storyboard Scene")
                }
            }
        }
    }
}

@Composable
private fun StoryboardSceneCard(
    index: Int,
    scene: MotionScene,
    bitmap: Bitmap?,
    isGeneratingArt: Boolean,
    canDelete: Boolean,
    onSaveEdits: (String, String, String, Double) -> Unit,
    onGenerateArt: () -> Unit,
    onSpeakNarration: () -> Unit,
    onDeleteScene: () -> Unit
) {
    var title by remember(scene.id) { mutableStateOf(scene.title) }
    var narration by remember(scene.id) { mutableStateOf(scene.narration) }
    var visualPrompt by remember(scene.id) { mutableStateOf(scene.visualPrompt) }
    var duration by remember(scene.id) { mutableStateOf(scene.durationSec.toFloat()) }

    LaunchedEffect(scene.title, scene.narration, scene.visualPrompt, scene.durationSec) {
        title = scene.title
        narration = scene.narration
        visualPrompt = scene.visualPrompt
        duration = scene.durationSec.toFloat()
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = "SCENE ${index + 1} • ${scene.cameraAngleEnum.label} • ${scene.motionStyleEnum.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                if (canDelete) {
                    IconButton(onClick = onDeleteScene) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = "Delete scene",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) {
                if (bitmap != null && !bitmap.isRecycled) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "Storyboard illustration for ${scene.title}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Image,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(32.dp)
                        )
                        Text(
                            text = "No AI Storyboard Art Rendered Yet",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Scene Title") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = narration,
                onValueChange = { narration = it },
                label = { Text("Voiceover Narration Script") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = visualPrompt,
                onValueChange = { visualPrompt = it },
                label = { Text("AI Storyboard Visual Prompt") },
                minLines = 2,
                maxLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = "Duration: ${"%.1f".format(duration)} sec",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Slider(
                value = duration,
                onValueChange = { duration = it },
                valueRange = 2f..15f
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onGenerateArt,
                    enabled = !isGeneratingArt,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("generate_art_button_${scene.id}")
                ) {
                    if (isGeneratingArt) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Rendering...")
                    } else {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Generate AI Art", fontWeight = FontWeight.SemiBold)
                    }
                }

                OutlinedButton(
                    onClick = onSpeakNarration,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("speak_voiceover_button_${scene.id}")
                ) {
                    Icon(Icons.Filled.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Speak")
                }
            }

            OutlinedButton(
                onClick = { onSaveEdits(title, narration, visualPrompt, duration.toDouble()) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text("Save Scene Changes to Cloud")
            }
        }
    }
}
