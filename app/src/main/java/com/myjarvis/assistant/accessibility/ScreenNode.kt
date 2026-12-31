package com.myjarvis.assistant.accessibility

import android.graphics.Rect

data class ScreenNode(
    val id: Int,
    val className: String,
    val text: String,
    val contentDescription: String,
    val bounds: Rect,
    val clickable: Boolean,
    val scrollable: Boolean,
    val editable: Boolean
) {
    val label: String
        get() = listOf(text, contentDescription).filter { it.isNotBlank() }.joinToString(" | ")

    fun toCompactLine(): String {
        val flags = buildList {
            if (clickable) add("click")
            if (scrollable) add("scroll")
            if (editable) add("edit")
        }.joinToString(",")
        val simpleClass = className.substringAfterLast('.')
        val rectStr = "[${bounds.left},${bounds.top},${bounds.right},${bounds.bottom}]"
        val flagStr = if (flags.isNotEmpty()) " {$flags}" else ""
        return "#$id $simpleClass$flagStr $rectStr: $label"
    }
}

data class ScreenSnapshot(
    val packageName: String,
    val nodes: List<ScreenNode>,
    val wrappedText: String,
    val screenshotJpegBase64: String? = null,
    val blockedReason: String? = null
)
