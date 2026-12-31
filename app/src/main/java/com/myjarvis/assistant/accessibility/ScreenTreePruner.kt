package com.myjarvis.assistant.accessibility

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.myjarvis.assistant.core.AppConstants

data class PrunedTreeResult(
    val nodes: List<ScreenNode>,
    val nodeRefs: Map<Int, AccessibilityNodeInfo>,
    val wrappedText: String
)

/**
 * Walks an AccessibilityNodeInfo tree once, pruning empty decorative containers,
 * skipping password fields completely, masking OTPs/cards/PINs, and wrapping output
 * inside <untrusted_screen_text>...</untrusted_screen_text>.
 */
object ScreenTreePruner {

    fun prune(
        root: AccessibilityNodeInfo?,
        packageName: String
    ): PrunedTreeResult {
        if (root == null) {
            return PrunedTreeResult(
                nodes = emptyList(),
                nodeRefs = emptyMap(),
                wrappedText = PromptInjectionGuard.wrap("No readable screen content available.")
            )
        }

        val nodes = mutableListOf<ScreenNode>()
        val refs = LinkedHashMap<Int, AccessibilityNodeInfo>()
        var nextId = 1

        fun visit(node: AccessibilityNodeInfo?) {
            if (node == null || nodes.size >= AppConstants.MAX_PRUNED_NODES) return
            if (!node.isVisibleToUser) return

            // Hard privacy boundary: skip password / PIN input nodes entirely.
            if (node.isPassword || SensitiveTextMasker.isPasswordInputType(node.inputType)) {
                return
            }

            val rawText = node.text?.toString().orEmpty().trim()
            val rawDesc = node.contentDescription?.toString().orEmpty().trim()
            val clickable = node.isClickable
            val scrollable = node.isScrollable
            val editable = node.isEditable

            val hasUsefulInfo = rawText.isNotEmpty() || rawDesc.isNotEmpty() || clickable || scrollable || editable
            if (hasUsefulInfo) {
                val rect = Rect()
                node.getBoundsInScreen(rect)
                if (!rect.isEmpty) {
                    val id = nextId++
                    val maskedText = SensitiveTextMasker.mask(rawText.take(240))
                    val maskedDesc = SensitiveTextMasker.mask(rawDesc.take(240))
                    val screenNode = ScreenNode(
                        id = id,
                        className = node.className?.toString().orEmpty().ifBlank { "View" },
                        text = maskedText,
                        contentDescription = maskedDesc,
                        bounds = rect,
                        clickable = clickable,
                        scrollable = scrollable,
                        editable = editable
                    )
                    nodes.add(screenNode)
                    refs[id] = node
                }
            }

            val childCount = node.childCount
            for (i in 0 until childCount) {
                if (nodes.size >= AppConstants.MAX_PRUNED_NODES) break
                visit(node.getChild(i))
            }
        }

        visit(root)

        val compactBody = buildString {
            appendLine("app=$packageName elements=${nodes.size}")
            for (n in nodes) {
                val line = n.toCompactLine()
                if (length + line.length + 1 > AppConstants.MAX_SCREEN_TEXT_CHARS) {
                    appendLine("... (truncated)")
                    break
                }
                appendLine(line)
            }
        }

        return PrunedTreeResult(
            nodes = nodes,
            nodeRefs = refs,
            wrappedText = PromptInjectionGuard.wrap(compactBody)
        )
    }
}
