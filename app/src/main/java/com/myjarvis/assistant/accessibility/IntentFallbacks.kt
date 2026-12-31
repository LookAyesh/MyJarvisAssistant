package com.myjarvis.assistant.accessibility

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import com.myjarvis.assistant.core.SafeLogger

/**
 * Zero-permission Android Intent helpers so common tasks (dialer, SMS draft, share/WhatsApp draft,
 * launching apps, opening Settings) work without privileged permissions.
 */
object IntentFallbacks {

    fun openAppByName(context: Context, queryName: String): Boolean {
        val target = queryName.trim().lowercase()
        if (target.isEmpty()) return false
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val candidates = pm.queryIntentActivities(mainIntent, 0)
        val bestMatch = candidates.firstOrNull { ri ->
            val label = ri.loadLabel(pm).toString().lowercase()
            label == target
        } ?: candidates.firstOrNull { ri ->
            val label = ri.loadLabel(pm).toString().lowercase()
            val pkg = ri.activityInfo.packageName.lowercase()
            label.contains(target) || pkg.contains(target)
        } ?: return false

        val launch = pm.getLaunchIntentForPackage(bestMatch.activityInfo.packageName) ?: return false
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivity(launch)
            true
        }.getOrElse {
            SafeLogger.w("Intents", "Failed to launch app: ${it.javaClass.simpleName}")
            false
        }
    }

    fun openDialer(context: Context, phoneNumber: String): Boolean {
        val clean = phoneNumber.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startSafe(context, intent)
    }

    fun openSmsComposer(context: Context, phoneNumber: String, body: String): Boolean {
        val clean = phoneNumber.filter { it.isDigit() || it == '+' }
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$clean")).apply {
            putExtra("sms_body", body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startSafe(context, intent)
    }

    fun openShareDraft(context: Context, text: String, preferWhatsApp: Boolean = false): Boolean {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            if (preferWhatsApp) {
                setPackage("com.whatsapp")
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (preferWhatsApp && startSafe(context, intent)) {
            return true
        }
        val chooser = Intent.createChooser(
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            },
            "Share draft"
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        return startSafe(context, chooser)
    }

    /**
     * Opens Accessibility Settings with CLEAR_TASK to comply with Android 12-16 security guidelines.
     * Caller should hide any floating overlay BEFORE calling this.
     */
    fun openAccessibilitySettings(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        return startSafe(context, intent)
    }

    fun openOverlaySettings(context: Context): Boolean {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        return startSafe(context, intent)
    }

    fun openAppInfoSettings(context: Context): Boolean {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        return startSafe(context, intent)
    }

    fun openNotificationSettings(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        return startSafe(context, intent)
    }

    private fun startSafe(context: Context, intent: Intent): Boolean {
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrElse {
            SafeLogger.w("Intents", "Unable to start intent: ${it.javaClass.simpleName}")
            false
        }
    }
}
