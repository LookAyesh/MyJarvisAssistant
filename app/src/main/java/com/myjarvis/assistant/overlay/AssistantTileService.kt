package com.myjarvis.assistant.overlay

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.myjarvis.assistant.MainActivity
import com.myjarvis.assistant.core.ServiceLocator
import com.myjarvis.assistant.voice.VoiceSessionState

/**
 * Android Quick Settings Tile letting the user trigger or stop MyJarvis from any app.
 */
class AssistantTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        ServiceLocator.init(applicationContext)
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        ServiceLocator.init(applicationContext)
        val controller = ServiceLocator.assistantController
        val isActive = controller.sessionState.value != VoiceSessionState.IDLE &&
            controller.sessionState.value != VoiceSessionState.ERROR

        if (isActive) {
            controller.stopSession()
            refreshTile()
        } else {
            // Open companion cleanly (Android 14+ requires PendingIntent overload) so mic FGS starts safely.
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra("auto_start_voice", true)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pi = PendingIntent.getActivity(
                    this,
                    100,
                    intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                startActivityAndCollapse(pi)
            } else {
                startLegacyTileActivity(intent)
            }
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    private fun startLegacyTileActivity(intent: Intent) {
        startActivityAndCollapse(intent)
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val state = ServiceLocator.assistantController.sessionState.value
        val active = state != VoiceSessionState.IDLE && state != VoiceSessionState.ERROR
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = ServiceLocator.settingsRepository.current.assistantName
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (active) state.label else "Tap to talk"
        }
        tile.updateTile()
    }
}
