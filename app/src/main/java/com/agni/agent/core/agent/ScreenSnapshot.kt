package com.agni.agent.core.agent

import android.graphics.Rect

/**
 * A simplified view of an on-screen UI element as seen by the accessibility service.
 *
 * Sent to the LLM as part of the numbered UI tree (AppAgent-style labeling).
 */
data class UiElement(
    val id: Int,                  // assigned index, used as elementId in actions
    val type: String,             // TextView | Button | EditText | Image | Checkbox | ...
    val text: String?,            // visible text
    val contentDescription: String?,
    val resourceId: String?,
    val className: String?,
    val bounds: Rect,
    val isClickable: Boolean,
    val isScrollable: Boolean,
    val isEditable: Boolean,
    val packageName: String?,
)

/**
 * A serialized snapshot of the current screen, sent to the LLM each step.
 */
data class ScreenSnapshot(
    val packageName: String,
    val activityName: String?,
    val orientation: String,            // "portrait" | "landscape"
    val width: Int,
    val height: Int,
    val elements: List<UiElement>,
    val screenshotPath: String? = null, // path to JPEG on disk, if vision enabled
) {
    /** Compact numbered text representation for the LLM (no screenshot needed). */
    fun toTreeText(): String {
        val sb = StringBuilder()
        sb.appendLine("App: $packageName (${activityName ?: "?"})")
        sb.appendLine("Orientation: $orientation  Size: ${width}x${height}")
        sb.appendLine("Tappable elements:")
        for (e in elements) {
            if (!e.isClickable && !e.isScrollable && !e.isEditable) continue
            val tag = buildString {
                append("[${e.id}] (${e.type}")
                if (e.isClickable) append(" T")
                if (e.isScrollable) append(" S")
                if (e.isEditable) append(" E")
                append(")")
            }
            val label = e.text?.take(80) ?: e.contentDescription?.take(80) ?: e.resourceId?.take(60) ?: ""
            val b = e.bounds
            sb.appendLine("  $tag \"$label\" bounds=[${b.left},${b.top}][${b.right},${b.bottom}]")
        }
        return sb.toString()
    }
}
