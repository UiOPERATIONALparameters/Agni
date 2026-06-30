package com.agni.agent.core.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.PendingIntent
import android.app.RemoteAction
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.agni.agent.core.agent.ScreenSnapshot
import com.agni.agent.core.agent.UiElement
import com.agni.agent.ui.MainActivity
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Agni's eyes + hands.
 *
 * - Reads the on-screen UI tree via [AccessibilityNodeInfo] across all windows
 * - Takes screenshots via [AccessibilityService.takeScreenshot] (Android 11+)
 * - Injects taps / swipes / long-presses via [dispatchGesture] (indistinguishable
 *   from real touches — works even on permission dialogs)
 * - Performs text input via ACTION_SET_TEXT or clipboard paste as fallback
 * - System navigation: back / home / recents via [performGlobalAction]
 *
 * The service registers itself with [ServiceHub] on connect, so the rest of the app
 * can access it. On disconnect (user disables accessibility), the hub reference is
 * cleared.
 *
 * Inspired by the Doubao Mobile Assistant's `com.obric.autoaction` execution
 * service, but using the public AccessibilityService API instead of platform-
 * signature INJECT_EVENTS. Trade-off: the agent is foreground-modal (target
 * apps must be brought forward to be tapped).
 */
class AgentAccessibilityService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private val rootRef = AtomicReference<AccessibilityNodeInfo?>(null)
    private var lastEventPackage: String? = null
    private var lastEventClass: String? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        // Screenshot capability is declared in XML via android:canTakeScreenshots="true"
        // (available since API 33 — see accessibility_service_config.xml).
        // Here we just make sure the interactive-windows flag is set.
        try {
            val info = serviceInfo
            info.flags = info.flags or
                android.accessibilityservice.AccessibilityServiceInfo.FLAG_REQUEST_ACCESSIBILITY_BUTTON or
                android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            setServiceInfo(info)
        } catch (_: Throwable) {}
        ServiceHub.instance = this
        Log.i(TAG, "Agni accessibility service connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        lastEventPackage = event.packageName?.toString()
        lastEventClass = event.className?.toString()
        // Cache the latest root for snapshotting
        try {
            rootRef.set(rootInActiveWindow)
        } catch (_: Throwable) {}
    }

    override fun onInterrupt() {
        Log.w(TAG, "Agni accessibility service interrupted")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        ServiceHub.instance = null
        Log.i(TAG, "Agni accessibility service unbound")
        return super.onUnbind(intent)
    }

    // ───────────────────────── snapshot ─────────────────────────

    /**
     * Take a full snapshot of the current screen: UI tree + screenshot path.
     * Called by the agent loop on each step.
     */
    suspend fun snapshot(): ScreenSnapshot {
        val root = rootInActiveWindow ?: try { rootInActiveWindow } catch (_: Throwable) { null }
        val elements = mutableListOf<UiElement>()
        var nextId = 1
        if (root != null) {
            walkTree(root, elements) { nextId++ }
        }
        val (w, h) = screenSize
        val orientation = if (resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE)
            "landscape" else "portrait"

        val screenshotPath = takeScreenshotToDisk()

        return ScreenSnapshot(
            packageName = root?.packageName?.toString() ?: lastEventPackage ?: "unknown",
            activityName = lastEventClass,
            orientation = orientation,
            width = w,
            height = h,
            elements = elements,
            screenshotPath = screenshotPath,
        )
    }

    private fun walkTree(node: AccessibilityNodeInfo?, out: MutableList<UiElement>, nextId: () -> Int) {
        if (node == null) return
        val id = nextId()
        val bounds = Rect().also { node.getBoundsInScreen(it) }
        out += UiElement(
            id = id,
            type = simplifyClassName(node.className?.toString()),
            text = node.text?.toString(),
            contentDescription = node.contentDescription?.toString(),
            resourceId = node.viewIdResourceName,
            className = node.className?.toString(),
            bounds = bounds,
            isClickable = node.isClickable,
            isScrollable = node.isScrollable,
            isEditable = node.isEditable,
            packageName = node.packageName?.toString(),
        )
        // Save the id→node mapping for action execution
        nodeMap[id] = node
        for (i in 0 until node.childCount) {
            walkTree(node.getChild(i), out, nextId)
        }
    }

    private fun simplifyClassName(cls: String?): String = when {
        cls == null -> "View"
        cls.contains("TextView") || cls.contains("EditText") -> {
            if (cls.contains("EditText")) "EditText" else "TextView"
        }
        cls.contains("Button") -> "Button"
        cls.contains("ImageButton") -> "ImageButton"
        cls.contains("ImageView") -> "ImageView"
        cls.contains("CheckBox") -> "CheckBox"
        cls.contains("RadioButton") -> "RadioButton"
        cls.contains("RecyclerView") || cls.contains("ListView") -> "List"
        cls.contains("ScrollView") || cls.contains("NestedScroll") -> "Scroll"
        cls.contains("WebView") -> "WebView"
        cls.contains("Toolbar") || cls.contains("ActionBar") -> "Toolbar"
        cls.contains("Layout") -> "Container"
        else -> cls.substringAfterLast('.').ifEmpty { "View" }
    }

    private val nodeMap = mutableMapOf<Int, AccessibilityNodeInfo>()

    fun findElementById(id: Int): AccessibilityNodeInfo? = nodeMap[id]

    fun findScrollable(): AccessibilityNodeInfo? =
        nodeMap.values.firstOrNull { it.isScrollable }

    // ───────────────────────── screenshot ─────────────────────────

    /**
     * Take a screenshot via the AccessibilityService API (silent, no consent dialog
     * on Android 11+) and save it to a cache file. Returns the file path or null.
     */
    private suspend fun takeScreenshotToDisk(): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return suspendCancellableCoroutine { cont ->
            try {
                val cb = object : android.accessibilityservice.AccessibilityService.TakeScreenshotCallback {
                    override fun onSuccess(result: android.accessibilityservice.AccessibilityService.ScreenshotResult) {
                        val bitmap = result.hardwareBuffer?.let { hb ->
                            Bitmap.wrapHardwareBuffer(hb, result.colorSpace)
                        }
                        if (bitmap == null) {
                            if (cont.isActive) cont.resume(null)
                            result.hardwareBuffer?.close()
                            return
                        }
                        val file = File(cacheDir, "agni_shot_${System.currentTimeMillis()}.jpg")
                        try {
                            FileOutputStream(file).use { fos ->
                                bitmap.compress(Bitmap.CompressFormat.JPEG, 70, fos)
                            }
                            if (cont.isActive) cont.resume(file.absolutePath)
                        } catch (e: Throwable) {
                            Log.w(TAG, "screenshot save failed", e)
                            if (cont.isActive) cont.resume(null)
                        } finally {
                            bitmap.recycle()
                            result.hardwareBuffer?.close()
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        if (cont.isActive) cont.resume(null)
                    }
                }
                val executor = mainExecutor
                // takeScreenshot returns void in API 33+ (the boolean version is deprecated).
                // We just call it and wait for the callback.
                takeScreenshot(DisplayId, executor, cb)
            } catch (e: Throwable) {
                Log.w(TAG, "takeScreenshot failed", e)
                if (cont.isActive) cont.resume(null)
            }
        }
    }

    // ───────────────────────── gestures ─────────────────────────

    /** Returns screen size in px. */
    val screenSize: Pair<Int, Int>
        get() {
            val metrics = resources.displayMetrics
            return metrics.widthPixels to metrics.heightPixels
        }

    /** Single tap at (x, y). Returns true if dispatched. */
    fun dispatchTap(x: Float, y: Float): Boolean {
        return dispatchGestureSimple(x, y, x, y, durationMs = 50L, gestureStartTime = 0L)
    }

    fun dispatchLongPress(x: Float, y: Float): Boolean {
        return dispatchGestureSimple(x, y, x, y, durationMs = 600L, gestureStartTime = 0L)
    }

    /** Swipe from (sx, sy) to (ex, ey). */
    fun dispatchSwipe(sx: Float, sy: Float, ex: Float, ey: Float): Boolean {
        return dispatchGestureSimple(sx, sy, ex, ey, durationMs = 300L, gestureStartTime = 0L)
    }

    private fun dispatchGestureSimple(
        sx: Float, sy: Float, ex: Float, ey: Float,
        durationMs: Long, gestureStartTime: Long,
    ): Boolean {
        val path = Path().apply {
            moveTo(sx, sy)
            lineTo(ex, ey)
        }
        val stroke = GestureDescription.StrokeDescription(
            path, gestureStartTime, durationMs, false
        )
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(g: GestureDescription?) {}
            override fun onCancelled(g: GestureDescription?) {}
        }, handler)
    }

    // ───────────────────────── text input ─────────────────────────

    /** Type text by writing to clipboard and simulating paste. */
    fun typeViaClipboard(text: String): Boolean {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        cm.setPrimaryClip(ClipData.newPlainText("agni", text))
        // Simulate Ctrl+V — but accessibility can't do that directly.
        // Fall back: find the focused editable and use ACTION_SET_TEXT.
        val focused = findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focused != null && focused.isEditable) {
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
            return focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        }
        return false
    }

    // ───────────────────────── system actions ─────────────────────────

    fun performGlobalBack() {
        performGlobalAction(GLOBAL_ACTION_BACK)
    }

    fun performGlobalHome() {
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    fun performGlobalRecents() {
        performGlobalAction(GLOBAL_ACTION_RECENTS)
    }

    // ───────────────────────── open app ─────────────────────────

    fun openApp(packageName: String?, appName: String?): Boolean {
        if (!packageName.isNullOrEmpty()) {
            val intent = packageManager.getLaunchIntentForPackage(packageName)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(intent)
                return true
            }
        }
        if (!appName.isNullOrEmpty()) {
            // Best-effort: search installed apps by name
            val all = packageManager.getInstalledApplications(0)
            val match = all.firstOrNull {
                val label = packageManager.getApplicationLabel(it).toString()
                label.equals(appName, ignoreCase = true) ||
                label.contains(appName, ignoreCase = true) ||
                it.packageName.contains(appName, ignoreCase = true)
            }
            if (match != null) {
                val intent = packageManager.getLaunchIntentForPackage(match.packageName)
                if (intent != null) {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(intent)
                    return true
                }
            }
        }
        return false
    }

    companion object {
        private const val TAG = "AgniA11y"
        private const val DisplayId = 0  // default display
    }
}

/**
 * Singleton bridge between the service and the rest of the app.
 * The service registers itself here on connect; the agent reads it.
 */
object ServiceHub {
    @Volatile
    var instance: AgentAccessibilityService? = null

    fun isEnabled(): Boolean = instance != null
}
