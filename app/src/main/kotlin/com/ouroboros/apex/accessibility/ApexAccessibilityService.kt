package com.ouroboros.apex.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.PointF
import android.graphics.Rect
import android.os.Bundle
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.ouroboros.apex.core.EgoEngine
import com.ouroboros.apex.market.VirtualMouseController

/**
 * ╔══════════════════════════════════════════════════════════╗
 * ║  APEX ACCESSIBILITY SERVICE                             ║
 * ║  Full hands-free device control across all apps.        ║
 * ║  Virtual Mouse: maps TV/DeX screen as coordinate plane. ║
 * ╚══════════════════════════════════════════════════════════╝
 *
 * Voice → Command Parser → AccessibilityNodeInfo actions
 * DeX/TV: coordinate-mapped virtual cursor gestures
 */
class ApexAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "ApexA11y"
        var instance: ApexAccessibilityService? = null
            private set
    }

    private lateinit var virtualMouse: VirtualMouseController

    override fun onServiceConnected() {
        instance = this
        virtualMouse = VirtualMouseController(this)
        Log.i(TAG, "Accessibility service connected. Full control granted.")
        EgoEngine.speak("Executive control layer active. I can now touch anything on your screen.")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                Log.d(TAG, "Window changed: ${event.packageName}")
                routeWindowContext(event.packageName?.toString())
            }
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> {
                Log.d(TAG, "Text changed in: ${event.packageName}")
            }
            else -> {}
        }
    }

    override fun onInterrupt() {
        Log.w(TAG, "Accessibility interrupted.")
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    // ── Command Execution API ─────────────────────────────

    /** Click a UI element matching the given text label */
    fun clickByText(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val node = findNodeByText(root, text) ?: run {
            Log.w(TAG, "No node found with text: \"$text\"")
            return false
        }
        val result = node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        node.recycle()
        Log.i(TAG, "Clicked \"$text\" → success=$result")
        return result
    }

    /** Click at an exact screen coordinate (DeX/TV virtual mouse) */
    fun clickAtCoordinate(x: Float, y: Float) {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0, 50)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                Log.i(TAG, "Gesture click at ($x, $y) completed.")
            }
            override fun onCancelled(gestureDescription: GestureDescription?) {
                Log.w(TAG, "Gesture at ($x, $y) cancelled.")
            }
        }, null)
    }

    /** Swipe gesture for scrolling */
    fun swipe(from: PointF, to: PointF, durationMs: Long = 300) {
        val path = Path().apply { moveTo(from.x, from.y); lineTo(to.x, to.y) }
        val stroke = GestureDescription.StrokeDescription(path, 0, durationMs)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
        Log.d(TAG, "Swipe from (${ from.x},${from.y}) to (${to.x},${to.y})")
    }

    /** Type text into the currently focused input field */
    fun typeText(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val focused = findFocusedInput(root) ?: run {
            Log.w(TAG, "No focused input found.")
            return false
        }
        val args = Bundle().apply { putString(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
        val result = focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        focused.recycle()
        Log.i(TAG, "Typed \"$text\" → success=$result")
        return result
    }

    /** Scroll down the current screen */
    fun scrollDown() = performGlobalAction(GLOBAL_ACTION_ACCESSIBILITY_BUTTON)

    /** Press back */
    fun pressBack() = performGlobalAction(GLOBAL_ACTION_BACK)

    /** Press home */
    fun pressHome() = performGlobalAction(GLOBAL_ACTION_HOME)

    /** Open recents */
    fun openRecents() = performGlobalAction(GLOBAL_ACTION_RECENTS)

    /**
     * Parse and execute a natural language command.
     * Called by OuroborosOrchestrator or VirtualMouseController.
     */
    fun executeCommand(command: String): Boolean {
        val lower = command.lowercase().trim()
        return when {
            lower.startsWith("click ") -> {
                val target = command.substringAfter("click ").trim()
                // First try coordinate click (e.g., "click 540 960")
                val parts = target.split(" ")
                if (parts.size == 2 && parts[0].toFloatOrNull() != null) {
                    clickAtCoordinate(parts[0].toFloat(), parts[1].toFloat())
                    true
                } else {
                    clickByText(target)
                }
            }
            lower.startsWith("type ") -> {
                val text = command.substringAfter("type ").trim()
                typeText(text)
            }
            lower == "back" || lower == "go back" -> pressBack()
            lower == "home" -> pressHome()
            lower == "recents" || lower == "recent apps" -> openRecents()
            lower.startsWith("scroll") && lower.contains("down") -> {
                val h = resources.displayMetrics.heightPixels.toFloat()
                val w = resources.displayMetrics.widthPixels.toFloat()
                swipe(PointF(w/2, h*0.7f), PointF(w/2, h*0.3f))
                true
            }
            lower.startsWith("scroll") && lower.contains("up") -> {
                val h = resources.displayMetrics.heightPixels.toFloat()
                val w = resources.displayMetrics.widthPixels.toFloat()
                swipe(PointF(w/2, h*0.3f), PointF(w/2, h*0.7f))
                true
            }
            // Trade commands route to VirtualMouseController
            lower.contains("buy") || lower.contains("sell") -> {
                virtualMouse.executeTrade(command)
                true
            }
            else -> {
                Log.w(TAG, "Unknown command: $command")
                false
            }
        }
    }

    // ── Node Search Utilities ─────────────────────────────

    private fun findNodeByText(node: AccessibilityNodeInfo, text: String): AccessibilityNodeInfo? {
        if (node.text?.toString()?.contains(text, ignoreCase = true) == true ||
            node.contentDescription?.toString()?.contains(text, ignoreCase = true) == true
        ) return node

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findNodeByText(child, text)
            if (found != null) return found
            child.recycle()
        }
        return null
    }

    private fun findFocusedInput(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isFocused && node.isEditable) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findFocusedInput(child)
            if (found != null) return found
            child.recycle()
        }
        return null
    }

    /** Get screen bounds of a node */
    fun getNodeBounds(node: AccessibilityNodeInfo): Rect {
        val rect = Rect()
        node.getBoundsInScreen(rect)
        return rect
    }

    private fun routeWindowContext(packageName: String?) {
        when (packageName) {
            "net.metaquotes.metatrader5" -> Log.i(TAG, "MT5 detected — enabling trade command layer.")
            "com.facebook.ads.manager"   -> Log.i(TAG, "FB Ads Manager detected.")
            "com.whatsapp"               -> Log.i(TAG, "WhatsApp detected.")
            else -> {}
        }
    }
}
