package com.agni.agent.core.agent

import com.agni.agent.core.accessibility.AgentAccessibilityService
import com.agni.agent.core.accessibility.ServiceHub
import com.agni.agent.core.llm.ChatMessage
import com.agni.agent.core.llm.LlmProvider
import com.agni.agent.core.llm.VisionEncoder
import com.agni.agent.core.security.PiiRedactor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Events emitted by the agent loop while a task runs. Subscribed to by the UI
 * (running screen) and by the foreground service notification controller.
 */
sealed class AgentEvent {
    data class TaskStarted(val taskPrompt: String, val taskId: Long) : AgentEvent()
    data class StepStarted(val stepNumber: Int) : AgentEvent()
    data class Snapshot(val snapshot: ScreenSnapshot) : AgentEvent()
    data class LlmThinking(val partial: String) : AgentEvent()
    data class ActionDecided(val action: AgentAction) : AgentEvent()
    data class ActionExecuting(val action: AgentAction) : AgentEvent()
    data class ActionDone(val action: AgentAction, val success: Boolean, val note: String? = null) : AgentEvent()
    data class StepCompleted(val stepNumber: Int, val tokensIn: Long, val tokensOut: Long) : AgentEvent()
    data class AskUser(val message: String) : AgentEvent()
    data class Finished(val taskId: Long, val success: Boolean, val result: String?, val error: String? = null) : AgentEvent()
    data class Error(val message: String) : AgentEvent()
}

/**
 * The agent loop: observe → plan → act → reflect.
 *
 * One [runTask] call = one full task execution. It loops until the LLM returns a "stop"
 * action, the user cancels, the safety guard halts, or a hard step limit is reached.
 */
@Singleton
class AgentEngine @Inject constructor(
    private val llmProvider: LlmProvider,
    private val actionExecutor: ActionExecutor,
) {

    private val _events = MutableSharedFlow<AgentEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<AgentEvent> = _events.asSharedFlow()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    /**
     * Run a single task. Suspends until the task finishes or fails.
     *
     * Caller is responsible for:
     *   - ensuring the accessibility service is enabled & connected (check [ServiceHub])
     *   - providing a valid [providerConfig]
     *   - catching CancellationException (user-initiated cancel)
     */
    suspend fun runTask(
        taskId: Long,
        taskPrompt: String,
        providerConfig: ProviderConfig,
        maxSteps: Int = 25,
        onUserQuestion: suspend (String) -> String?,
    ): AgentEvent.Finished = withContext(Dispatchers.Default) {

        val svc = ServiceHub.instance
            ?: return@withContext AgentEvent.Finished(taskId, false, null, "Accessibility service not enabled. Please enable Agni in Settings → Accessibility.")

        _events.emit(AgentEvent.TaskStarted(taskPrompt, taskId))

        val history = mutableListOf<String>()
        var tokensInTotal = 0L
        var tokensOutTotal = 0L

        try {
            for (step in 1..maxSteps) {
                _events.emit(AgentEvent.StepStarted(step))

                // 1) Observe — take a snapshot of the current screen
                val snapshot = svc.snapshot()
                _events.emit(AgentEvent.Snapshot(snapshot))

                // 2) Build the LLM turn
                val includeScreenshot = providerConfig.visionSupported
                val userMsg = PromptBuilder.buildUserTurn(snapshot, taskPrompt, history, includeScreenshot)
                val messages = mutableListOf<ChatMessage>()
                messages += ChatMessage(role = ChatMessage.Role.SYSTEM, content = PromptBuilder.SYSTEM_PROMPT)
                // Append screenshot as image if vision enabled
                if (includeScreenshot && snapshot.screenshotPath != null) {
                    val dataUri = VisionEncoder.encodeScreenshotFromPath(snapshot.screenshotPath)
                    if (dataUri != null) {
                        userMsg.images
                        // Move screenshot to a separate message with image+text — most providers
                        // expect images in their own user message slot. We'll merge below.
                        val withImage = userMsg.copy(images = listOf(dataUri))
                        messages += withImage
                    } else {
                        messages += userMsg
                    }
                } else {
                    messages += userMsg
                }

                // 3) Plan — ask LLM
                val turn = try {
                    llmProvider.streamChat(
                        baseUrl = providerConfig.baseUrl,
                        apiKey = providerConfig.apiKey,
                        model = providerConfig.model,
                        messages = messages,
                        temperature = 0.2,
                        maxTokens = 1024,
                    ) { delta ->
                        if (delta is com.agni.agent.core.llm.Delta.Text) {
                            // We could emit partials; non-streaming impl emits at once. Skip for now.
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    _events.emit(AgentEvent.Error("LLM call failed: ${e.message ?: e.javaClass.simpleName}"))
                    return@withContext AgentEvent.Finished(taskId, false, null, "LLM call failed: ${e.message}")
                }

                tokensInTotal += turn.tokensIn
                tokensOutTotal += turn.tokensOut

                // 4) Parse — extract the action JSON
                val action = parseAction(turn.text)
                    ?: return@withContext AgentEvent.Finished(taskId, false, null, "LLM returned unparseable action. Raw: ${turn.text.take(500)}")
                _events.emit(AgentEvent.ActionDecided(action))

                // 5) Safety guard
                if (action.confidence < 0.4f) {
                    _events.emit(AgentEvent.AskUser("Confidence low (${action.confidence}). About to: ${describeAction(action)}. Continue? (auto-aborting)"))
                    return@withContext AgentEvent.Finished(taskId, false, null, "Aborted: low confidence on action '${action.action}'.")
                }

                // 6) Stop?
                if (action.action == ActionKind.STOP) {
                    val result = action.result ?: "Task complete."
                    history += "STOP: $result"
                    _events.emit(AgentEvent.StepCompleted(step, turn.tokensIn, turn.tokensOut))
                    return@withContext AgentEvent.Finished(taskId, true, result, null)
                }

                // 7) Ask user?
                if (action.action == ActionKind.ASK_USER) {
                    val answer = onUserQuestion(action.askUser ?: "Please clarify.")
                    if (answer == null) {
                        return@withContext AgentEvent.Finished(taskId, false, null, "User declined to clarify.")
                    }
                    history += "ASK_USER: ${action.askUser} → $answer"
                    continue  // re-observe with the new info
                }

                // 8) Act
                _events.emit(AgentEvent.ActionExecuting(action))
                val result = try {
                    actionExecutor.execute(svc, action)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    _events.emit(AgentEvent.ActionDone(action, false, e.message))
                    history += "${action.action}: FAILED (${e.message})"
                    _events.emit(AgentEvent.StepCompleted(step, turn.tokensIn, turn.tokensOut))
                    continue
                }
                _events.emit(AgentEvent.ActionDone(action, result.success, result.note))
                history += "${action.action}: ${describeAction(action)} → ${if (result.success) "OK" else "FAIL"}"

                _events.emit(AgentEvent.StepCompleted(step, turn.tokensIn, turn.tokensOut))

                // 9) Wait the requested duration
                kotlinx.coroutines.delay(action.waitAfterMs.coerceAtMost(5000L))
            }

            // Out of steps
            AgentEvent.Finished(taskId, false, null, "Reached max step limit ($maxSteps) without completing.")
        } catch (e: CancellationException) {
            AgentEvent.Finished(taskId, false, null, "Cancelled by user.")
        } catch (e: Throwable) {
            AgentEvent.Finished(taskId, false, null, "Crash: ${e.message}")
        }
    }

    // ───────────────────────── helpers ─────────────────────────

    private fun parseAction(raw: String): AgentAction? {
        // Strip markdown code fences if present
        val cleaned = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        // Try to find the first {...} block
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val jsonStr = cleaned.substring(start, end + 1)
        return try {
            json.decodeFromString(AgentAction.serializer(), jsonStr)
        } catch (e: Throwable) {
            null
        }
    }

    private fun describeAction(a: AgentAction): String {
        return when (a.action) {
            ActionKind.TAP -> "tap element ${a.elementId ?: a.coord}"
            ActionKind.LONG_PRESS -> "long-press element ${a.elementId ?: a.coord}"
            ActionKind.SWIPE -> "swipe ${a.swipe?.direction ?: "from ${a.swipe?.start} to ${a.swipe?.end}"}"
            ActionKind.SCROLL_DOWN -> "scroll down"
            ActionKind.SCROLL_UP -> "scroll up"
            ActionKind.TYPE_TEXT -> "type \"${a.typeText?.take(40)}\""
            ActionKind.PRESS_BACK -> "press back"
            ActionKind.PRESS_HOME -> "press home"
            ActionKind.PRESS_RECENT -> "press recent"
            ActionKind.OPEN_APP -> "open ${a.appPackage ?: a.appName}"
            ActionKind.WAIT -> "wait"
            ActionKind.STOP -> "stop"
            ActionKind.ASK_USER -> "ask user"
            ActionKind.TAKE_SCREENSHOT -> "take screenshot"
            else -> a.action
        }
    }
}

/** Resolved at task start — combines the DB profile with the decrypted API key. */
data class ProviderConfig(
    val baseUrl: String,
    val apiKey: String,
    val model: String,
    val visionSupported: Boolean,
    val toolCallSupported: Boolean,
)

/** Result of executing an action. */
data class ActionResult(
    val success: Boolean,
    val note: String? = null,
)
