package com.myjarvis.assistant

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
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
        if (isFinishing && !ServiceLocator.settingsRepository.current.floatingPillEnabled) {
            ServiceLocator.assistantController.stopSession()
        }
        super.onDestroy()
    }

    private fun handleIntentExtras(intent: Intent?) {
        if (intent?.getBooleanExtra("auto_start_voice", false) == true) {
            intent.removeExtra("auto_start_voice")
            viewModel.controller.startSession()
        }
    }
}
