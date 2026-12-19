package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.ViewQuilt
import androidx.compose.material.icons.filled.Architecture
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.StreamUiState
import com.example.ui.screens.BlueprintSheet
import com.example.ui.screens.DirectorStudioScreen
import com.example.ui.screens.ExportScreen
import com.example.ui.screens.PresetsScreen
import com.example.ui.screens.StageEditorScreen
import com.example.ui.screens.StoryboardScreen

private data class NavDestination(
    val tab: StudioTab,
    val labelRes: Int,
    val icon: ImageVector
)

private val STUDIO_DESTINATIONS = listOf(
    NavDestination(StudioTab.DIRECTOR, R.string.tab_director, Icons.Filled.AutoAwesome),
    NavDestination(StudioTab.STAGE, R.string.tab_stage, Icons.Filled.ViewInAr),
    NavDestination(StudioTab.STORYBOARD, R.string.tab_storyboard, Icons.AutoMirrored.Filled.ViewQuilt),
    NavDestination(StudioTab.PRESETS, R.string.tab_presets, Icons.Filled.Tune),
    NavDestination(StudioTab.EXPORT, R.string.tab_export, Icons.Filled.Movie)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioShell(
    viewModel: StudioViewModel,
    onSignedOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val snackbarHostState = remember { SnackbarHostState() }

    val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()
    val projectsState by viewModel.projectsState.collectAsStateWithLifecycle()
    val selectedProjectId by viewModel.selectedProjectId.collectAsStateWithLifecycle()
    val isListening by viewModel.voiceManager.isListening.collectAsStateWithLifecycle()
    val partialTranscript by viewModel.voiceManager.partialTranscript.collectAsStateWithLifecycle()
    val isInterpretingVoice by viewModel.isInterpretingVoice.collectAsStateWithLifecycle()
    val voiceStatusMessage by viewModel.voiceStatusMessage.collectAsStateWithLifecycle()
    val actionFeedback by viewModel.actionFeedback.collectAsStateWithLifecycle()

    var showBlueprint by remember { mutableStateOf(false) }
    var voiceInputText by remember { mutableStateOf("") }

    val activeProjectTitle = remember(projectsState, selectedProjectId) {
        val list = (projectsState as? StreamUiState.Success)?.data.orEmpty()
        list.firstOrNull { it.id == selectedProjectId }?.title ?: context.getString(R.string.app_name)
    }

    LaunchedEffect(partialTranscript, isListening) {
        if (isListening && partialTranscript.isNotBlank()) {
            voiceInputText = partialTranscript
        }
    }

    LaunchedEffect(actionFeedback) {
        val msg = actionFeedback
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearActionFeedback()
        }
    }

    var pendingVoicePermissionError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(pendingVoicePermissionError) {
        val err = pendingVoicePermissionError
        if (err != null) {
            snackbarHostState.showSnackbar(err)
            pendingVoicePermissionError = null
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.voiceManager.startListening(
                onFinalResult = { transcript ->
                    voiceInputText = transcript
                    viewModel.executeVoiceCommand(transcript)
                },
                onError = { err ->
                    pendingVoicePermissionError = err
                }
            )
        } else {
            pendingVoicePermissionError = "Microphone permission denied. Type a command in the bar below."
        }
    }

    val triggerMicFlow: () -> Unit = {
        if (isListening) {
            viewModel.voiceManager.stopListening()
        } else {
            val hasPermission = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (hasPermission) {
                viewModel.voiceManager.startListening(
                    onFinalResult = { transcript ->
                        voiceInputText = transcript
                        viewModel.executeVoiceCommand(transcript)
                    },
                    onError = { err ->
                        pendingVoicePermissionError = err
                    }
                )
            } else {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    BackHandler(enabled = activeTab != StudioTab.DIRECTOR && !showBlueprint) {
        viewModel.selectTab(StudioTab.DIRECTOR)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 720.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    title = {
                        Column {
                            Text(
                                text = activeProjectTitle,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = voiceStatusMessage ?: stringResource(R.string.studio_tagline),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { showBlueprint = true },
                            modifier = Modifier.testTag("open_blueprint_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Architecture,
                                contentDescription = stringResource(R.string.cd_blueprint),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(
                            onClick = {
                                signOut(
                                    credentialManager = credentialManager,
                                    scope = scope,
                                    onSignOutComplete = onSignedOut
                                )
                            },
                            modifier = Modifier.testTag("sign_out_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Logout,
                                contentDescription = stringResource(R.string.sign_out),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                )
            },
            bottomBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .imePadding()
                ) {
                    VoiceCommandBar(
                        commandText = voiceInputText,
                        onCommandTextChange = { voiceInputText = it },
                        isListening = isListening,
                        isInterpreting = isInterpretingVoice,
                        onMicClick = triggerMicFlow,
                        onSubmitCommand = {
                            val cmd = voiceInputText.trim()
                            if (cmd.isNotEmpty()) {
                                viewModel.executeVoiceCommand(cmd)
                                voiceInputText = ""
                            }
                        }
                    )
                    if (!useRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.navigationBarsPadding()
                        ) {
                            STUDIO_DESTINATIONS.forEach { dest ->
                                val label = stringResource(dest.labelRes)
                                NavigationBarItem(
                                    selected = activeTab == dest.tab,
                                    onClick = { viewModel.selectTab(dest.tab) },
                                    icon = { Icon(dest.icon, contentDescription = label) },
                                    label = {
                                        Text(
                                            text = label,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    modifier = Modifier.testTag("nav_tab_${dest.tab.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        STUDIO_DESTINATIONS.forEach { dest ->
                            val label = stringResource(dest.labelRes)
                            NavigationRailItem(
                                selected = activeTab == dest.tab,
                                onClick = { viewModel.selectTab(dest.tab) },
                                icon = { Icon(dest.icon, contentDescription = label) },
                                label = { Text(label) },
                                modifier = Modifier.testTag("rail_tab_${dest.tab.name.lowercase()}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (activeTab) {
                        StudioTab.DIRECTOR -> DirectorStudioScreen(
                            viewModel = viewModel,
                            onRequestMic = triggerMicFlow
                        )
                        StudioTab.STAGE -> StageEditorScreen(viewModel = viewModel)
                        StudioTab.STORYBOARD -> StoryboardScreen(viewModel = viewModel)
                        StudioTab.PRESETS -> PresetsScreen(viewModel = viewModel)
                        StudioTab.EXPORT -> ExportScreen(viewModel = viewModel)
                    }
                }
            }
        }
    }

    if (showBlueprint) {
        BlueprintSheet(onDismiss = { showBlueprint = false })
    }
}

@Composable
private fun VoiceCommandBar(
    commandText: String,
    onCommandTextChange: (String) -> Unit,
    isListening: Boolean,
    isInterpreting: Boolean,
    onMicClick: () -> Unit,
    onSubmitCommand: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            IconButton(
                onClick = onMicClick,
                modifier = Modifier.testTag("voice_bar_mic_button")
            ) {
                Icon(
                    imageVector = when {
                        isListening -> Icons.Filled.Stop
                        isInterpreting -> Icons.Filled.GraphicEq
                        else -> Icons.Filled.Mic
                    },
                    contentDescription = stringResource(R.string.cd_voice_mic),
                    tint = if (isListening) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                )
            }

            OutlinedTextField(
                value = commandText,
                onValueChange = onCommandTextChange,
                placeholder = {
                    Text(
                        text = if (isListening) "Listening..." else stringResource(R.string.voice_command_hint),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSubmitCommand() }),
                modifier = Modifier
                    .weight(1f)
                    .testTag("voice_command_input")
            )

            Spacer(Modifier.width(2.dp))

            if (isInterpreting) {
                Box(
                    modifier = Modifier.size(48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                }
            } else {
                IconButton(
                    onClick = onSubmitCommand,
                    enabled = commandText.isNotBlank(),
                    modifier = Modifier.testTag("voice_command_send_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Run voice command",
                        tint = if (commandText.isNotBlank()) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }
    }
}
