package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Architecture
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

private data class BlueprintModule(
    val icon: ImageVector,
    val layer: String,
    val title: String,
    val spec: String
)

private val SYSTEM_BLUEPRINT = listOf(
    BlueprintModule(
        icon = Icons.Filled.AutoAwesome,
        layer = "1. AI DIRECTOR & PROMPT PIPELINE",
        title = "Universal Prompt-to-Production Engine",
        spec = "Streams structured JSON scene breakdowns (camera angles, motion choreography, narration, color palettes) via Firebase AI Logic with automatic primary/failover model routing."
    ),
    BlueprintModule(
        icon = Icons.Filled.RecordVoiceOver,
        layer = "2. VOICE COMMANDS & TTS SYNTHESIS",
        title = "Hands-Free Voice Director + WAV Synthesizer",
        spec = "Captures speech via Android SpeechRecognizer, parses intent into studio actions (generate, camera, mode, export, presets), and synthesizes narration via TextToSpeech (live + WAV file output)."
    ),
    BlueprintModule(
        icon = Icons.Filled.ViewInAr,
        layer = "3. 2D STICKMAN & 3D REAL-TIME ENGINE",
        title = "16-Joint Kinematic Rig & Perspective Stage",
        spec = "Evaluates procedural motion cycles blended with custom pose keyframes, projects 3D coordinates with yaw/pitch/zoom camera transforms, ground shadows, motion trails, and onion skinning."
    ),
    BlueprintModule(
        icon = Icons.Filled.Movie,
        layer = "4. STORYBOARD & H.264 MP4 EXPORTER",
        title = "AI Storyboard Frames + Hardware MediaCodec",
        spec = "Generates 16:9 / 1:1 storyboard plates via Gemini image generation and renders every frame onto a hardware MediaCodec surface muxed to 720p, 1080p, or 4K MP4 in Movies/MotionForge."
    ),
    BlueprintModule(
        icon = Icons.Filled.CloudSync,
        layer = "5. CLOUD SYNC & ZERO-TRUST SECURITY",
        title = "Google Sign-In + Firestore Rules & App Check",
        spec = "Authenticates creators via Jetpack Credential Manager, persists projects/scenes/presets under /users/{uid}/... with strict schema-validated Firestore rules, and enforces App Check."
    )
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlueprintSheet(
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    BackHandler(onBack = onDismiss)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Architecture,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp)
                )
                Column {
                    Text("MotionForge System Blueprint", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "Complete 5-layer architecture powering this studio",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            SYSTEM_BLUEPRINT.forEach { mod ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = mod.icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = mod.layer,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(mod.title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = mod.spec,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text("Close Blueprint")
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
