package com.agni.agent.core.agent

import android.graphics.Path
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import com.agni.agent.core.accessibility.AgentAccessibilityService
import com.agni.agent.core.agent.ActionKind as K
import javax.inject.Inject
import javax.inject.Singleton

/** Executes an [AgentAction] via the connected accessibility service. */
@Singleton
class ActionExecutor @Inject constructor() {

    fun execute(svc: AgentAccessibilityService, action: AgentAction): ActionResult {
        return try {
            when (action.action) {
                K.TAP -> doTap(svc, action)
                K.LONG_PRESS -> doLongPress(svc, action)
                K.SWIPE -> doSwipe(svc, action)
                K.SCROLL_DOWN -> doScroll(svc, action, down = true)
                K.SCROLL_UP -> doScroll(svc, action, down = false)
                K.TYPE_TEXT -> doType(svc, action)
                K.PRESS_BACK -> { svc.performGlobalBack(); ActionResult(true) }
                K.PRESS_HOME -> { svc.performGlobalHome(); ActionResult(true) }
                K.PRESS_RECENT -> { svc.performGlobalRecents(); ActionResult(true) }
                K.OPEN_APP -> doOpenApp(svc, action)
                K.WAIT -> { Thread.sleep(action.waitAfterMs.coerceAtMost(3000L)); ActionResult(true) }
                K.TAKE_SCREENSHOT -> ActionResult(true, "snapshot refreshed")
                K.STOP -> ActionResult(true, "task complete")
                K.ASK_USER -> ActionResult(true, "user asked")
                else -> ActionResult(false, "unknown action: ${action.action}")
            }
        } catch (e: Throwable) {
            ActionResult(false, e.message)
        }
    }

    private fun resolveTarget(svc: AgentAccessibilityService, action: AgentAction): IntArray? {
        action.elementId?.let { id ->
            val el = svc.findElementById(id)
            if (el != null) {
                val b = android.graphics.Rect()
                el.getBoundsInScreen(b)
                val cx = b.centerX()
                val cy = b.centerY()
                return intArrayOf(cx, cy)
            }
            return null
        }
        action.coord?.let { c ->
            if (c.size >= 2) return intArrayOf(c[0], c[1])
        }
        return null
    }

    private fun doTap(svc: AgentAccessibilityService, action: AgentAction): ActionResult {
        // Try accessibility-node-action click first (more reliable than gesture dispatch)
        action.elementId?.let { id ->
            val el = svc.findElementById(id)
            if (el != null && el.isClickable) {
                val ok = el.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                if (ok) return ActionResult(true, "clicked element $id via node action")
            }
        }
        // Fall back to gesture tap at coord
        val target = resolveTarget(svc, action) ?: return ActionResult(false, "no tap target")
        val ok = svc.dispatchTap(target[0].toFloat(), target[1].toFloat())
        return if (ok) ActionResult(true, "tapped at ${target[0]},${target[1]}")
        else ActionResult(false, "tap gesture failed")
    }

    private fun doLongPress(svc: AgentAccessibilityService, action: AgentAction): ActionResult {
        val target = resolveTarget(svc, action) ?: return ActionResult(false, "no long-press target")
        val ok = svc.dispatchLongPress(target[0].toFloat(), target[1].toFloat())
        return if (ok) ActionResult(true, "long-pressed at ${target[0]},${target[1]}")
        else ActionResult(false, "long-press gesture failed")
    }

    private fun doSwipe(svc: AgentAccessibilityService, action: AgentAction): ActionResult {
        val swipe = action.swipe
        val (sx, sy, ex, ey) = when {
            swipe?.start != null && swipe.end != null -> {
                val s = swipe.start!!; val e = swipe.end!!
                Quad(s[0].toFloat(), s[1].toFloat(), e[0].toFloat(), e[1].toFloat())
            }
            swipe?.direction != null -> {
                val (w, h) = svc.screenSize
                when (swipe.direction) {
                    "up" -> Quad(w * 0.5f, h * 0.75f, w * 0.5f, h * 0.25f)
                    "down" -> Quad(w * 0.5f, h * 0.25f, w * 0.5f, h * 0.75f)
                    "left" -> Quad(w * 0.75f, h * 0.5f, w * 0.25f, h * 0.5f)
                    "right" -> Quad(w * 0.25f, h * 0.5f, w * 0.75f, h * 0.5f)
                    else -> return ActionResult(false, "unknown swipe direction: ${swipe.direction}")
                }
            }
            else -> return ActionResult(false, "swipe needs direction or start/end")
        }
        val ok = svc.dispatchSwipe(sx, sy, ex, ey)
        return if (ok) ActionResult(true, "swiped")
        else ActionResult(false, "swipe gesture failed")
    }

    private fun doScroll(svc: AgentAccessibilityService, action: AgentAction, down: Boolean): ActionResult {
        // Try scrollable-node-action first
        val scrollable = svc.findScrollable()
        if (scrollable != null) {
            val actionToPerform = if (down)
                AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD
            else
                AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD
            val ok = scrollable.performAction(actionToPerform.id)
            if (ok) return ActionResult(true, "scrolled via node action")
        }
        // Fall back to swipe gesture
        val (w, h) = svc.screenSize
        val (sy, ey) = if (down) h * 0.75f to h * 0.25f else h * 0.25f to h * 0.75f
        val ok = svc.dispatchSwipe(w * 0.5f, sy, w * 0.5f, ey)
        return if (ok) ActionResult(true, "scrolled via gesture")
        else ActionResult(false, "scroll gesture failed")
    }

    private fun doType(svc: AgentAccessibilityService, action: AgentAction): ActionResult {
        val text = action.typeText ?: return ActionResult(false, "type_text requires type_text field")
        // If an element was specified and is editable, set text directly
        action.elementId?.let { id ->
            val el = svc.findElementById(id)
            if (el != null && el.isEditable) {
                val args = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
                }
                val ok = el.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                if (ok) return ActionResult(true, "set text on element $id")
            }
        }
        // Otherwise paste via clipboard + paste gesture
        val ok = svc.typeViaClipboard(text)
        return if (ok) ActionResult(true, "typed via clipboard")
        else ActionResult(false, "could not type — no focused editable element")
    }

    private fun doOpenApp(svc: AgentAccessibilityService, action: AgentAction): ActionResult {
        val pkg = action.appPackage
        val name = action.appName
        val ok = svc.openApp(pkg, name)
        return if (ok) ActionResult(true, "opened ${pkg ?: name}")
        else ActionResult(false, "could not open ${pkg ?: name}")
    }

    private data class Quad(val sx: Float, val sy: Float, val ex: Float, val ey: Float)
}
