package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.AiDirectorService
import com.example.audio.VoiceDirectorManager
import com.example.data.MotionRepository
import com.example.export.Mp4VideoExporter
import com.example.security.configureAppCheck
import com.example.ui.AuthScreen
import com.example.ui.StudioShell
import com.example.ui.StudioViewModel
import com.example.ui.theme.MotionForgeTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // App Check MUST be configured before Firebase AI Logic or Firestore ViewModels initialize.
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            MotionForgeTheme {
                MotionForgeRoot()
            }
        }
    }
}

@Composable
private fun MotionForgeRoot() {
    val auth = remember { Firebase.auth }
    var currentUser by remember { mutableStateOf(auth.currentUser) }

    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUser = firebaseAuth.currentUser
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            val appContext = LocalContext.current.applicationContext
            val studioViewModel: StudioViewModel = viewModel(
                key = user.uid,
                factory = viewModelFactory {
                    initializer {
                        StudioViewModel(
                            repository = MotionRepository(appContext),
                            aiDirector = AiDirectorService(),
                            voiceManager = VoiceDirectorManager(appContext),
                            exporter = Mp4VideoExporter(appContext),
                            filesDir = appContext.filesDir,
                            currentUserId = user.uid
                        )
                    }
                }
            )
            StudioShell(
                viewModel = studioViewModel,
                onSignedOut = { currentUser = null }
            )
        }
    }
}
