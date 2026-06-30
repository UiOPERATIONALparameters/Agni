package com.agni.agent.core.agent

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * The action protocol — the structured JSON the LLM returns each step.
 *
 * Inspired by Doubao's `OpClickUI / OpTypeText / OpSwipeUI / OpScrollWheelAction / OpOpenApp`
 * atomic ops, but normalized to a single tagged-union JSON.
 *
 * The LLM is instructed (see [com.agni.agent.core.agent.PromptBuilder]) to ALWAYS reply
 * with one of these. The [ActionExecutor] parses and dispatches.
 */
@Serializable
data class AgentAction(
    /** LLM's internal reasoning (shown to user for transparency). */
    val thought: String = "",
    /** The kind of action to take. See [ActionKind]. */
    val action: String,
    /** Target element index (from the numbered UI tree we sent to the LLM) — optional. */
    @SerialName("element_id") val elementId: Int? = null,
    /** Target absolute screen coordinate — alternative to elementId. */
    val coord: List<Int>? = null,
    /** Text to type (only for [ActionKind.TYPE_TEXT]). */
    @SerialName("type_text") val typeText: String? = null,
    /** Swipe direction / vector (only for [ActionKind.SWIPE]). */
    val swipe: SwipeSpec? = null,
    /** Package name to launch (only for [ActionKind.OPEN_APP]). */
    @SerialName("app_package") val appPackage: String? = null,
    /** App display name (only for [ActionKind.OPEN_APP] when package unknown). */
    @SerialName("app_name") val appName: String? = null,
    /** How long to wait after this action (ms) before re-screenshotting. */
    @SerialName("wait_after_ms") val waitAfterMs: Long = 800L,
    /** Confidence 0..1. Below 0.4 we ask the user to confirm. */
    val confidence: Float = 0.8f,
    /** Optional message to ask the user (only for [ActionKind.ASK_USER]). */
    @SerialName("ask_user") val askUser: String? = null,
    /** Optional final result (only for [ActionKind.STOP]). */
    val result: String? = null,
    /** Extra metadata the LLM may emit. */
    val meta: JsonElement? = null,
)

@Serializable
data class SwipeSpec(
    val direction: String? = null,    // "up" | "down" | "left" | "right"
    val start: List<Int>? = null,     // [x, y]
    val end: List<Int>? = null,       // [x, y]
)

/** All action kinds the agent can perform. */
object ActionKind {
    const val TAP = "tap"
    const val LONG_PRESS = "long_press"
    const val SWIPE = "swipe"
    const val SCROLL_DOWN = "scroll_down"
    const val SCROLL_UP = "scroll_up"
    const val TYPE_TEXT = "type_text"
    const val PRESS_BACK = "press_back"
    const val PRESS_HOME = "press_home"
    const val PRESS_RECENT = "press_recent"
    const val OPEN_APP = "open_app"
    const val WAIT = "wait"
    const val STOP = "stop"
    const val ASK_USER = "ask_user"
    const val TAKE_SCREENSHOT = "take_screenshot"
}
