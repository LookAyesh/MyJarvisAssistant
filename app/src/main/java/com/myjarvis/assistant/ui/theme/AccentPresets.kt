package com.myjarvis.assistant.ui.theme

import androidx.compose.ui.graphics.Color

object AccentUtils {
    fun parseHexColor(hexInput: String): Color? {
        val clean = hexInput.trim().removePrefix("#")
        if (clean.length != 6 && clean.length != 8) return null
        val fullHex = if (clean.length == 6) "FF$clean" else clean
        val argb = fullHex.toLongOrNull(16) ?: return null
        return Color(argb)
    }

    fun toHexString(argb: Long): String {
        val rgb = argb and 0x00FFFFFFL
        return "#%06X".format(rgb)
    }
}
