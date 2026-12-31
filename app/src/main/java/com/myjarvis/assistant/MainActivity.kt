package com.myjarvis.assistant

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.content.IntentCompat
import com.myjarvis.assistant.core.ServiceLocator
import com.myjarvis.assistant.ui.JarvisApp
import com.myjarvis.assistant.ui.MainViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ServiceLocator.init(applicationContext)
        enableEdgeToEdge()
        setContent {
            JarvisApp(viewModel = viewModel)
        }
        handleIntentExtras(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntentExtras(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissions()
    }

    override fun onDestroy() {
        // Release active mic & socket cleanly when activity is destroyed outside active floating pill mode.
        if (isFinishing && !(BuildConfig.ENABLE_SCREEN_CONTROL && ServiceLocator.settingsRepository.current.floatingPillEnabled)) {
            ServiceLocator.assistantController.stopSession()
        }
        super.onDestroy()
    }

    private fun handleIntentExtras(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra("auto_start_voice", false)) {
            intent.removeExtra("auto_start_voice")
            viewModel.controller.startSession()
        }
        if (intent.action == Intent.ACTION_SEND) {
            val type = intent.type.orEmpty().lowercase()
            when {
                type.startsWith("text/") -> {
                    val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty().trim()
                    if (sharedText.isNotEmpty()) {
                        viewModel.handleSharedText(sharedText)
                    }
                    intent.action = Intent.ACTION_MAIN
                }
                type.startsWith("image/") -> {
                    val imageUri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    if (imageUri != null) {
                        viewModel.handleSharedImage(imageUri)
                    }
                    intent.action = Intent.ACTION_MAIN
                }
            }
        }
    }
}
