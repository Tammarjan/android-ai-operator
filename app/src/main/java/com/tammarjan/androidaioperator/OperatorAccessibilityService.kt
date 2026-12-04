package com.tammarjan.androidaioperator

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Bundle
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class OperatorAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.i(TAG, "Accessibility service connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: "unknown"
        val labels = event.text.orEmpty().joinToString(" ").take(180)
        latestEvent = "App: $pkg | Event: ${event.eventType} | ${labels}"
        Log.d(TAG, latestEvent)
    }

    override fun onInterrupt() {
        latestEvent = "Service interrupted"
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    fun navigate(action: Int): Boolean = performGlobalAction(action)

    // ChatGPT supplies normalized coordinates in the 0..10000 range.
    private fun screenX(value: Float): Float =
        (value.coerceIn(0f, 10000f) / 10000f * resources.displayMetrics.widthPixels).coerceAtMost((resources.displayMetrics.widthPixels - 1).toFloat())

    private fun screenY(value: Float): Float =
        (value.coerceIn(0f, 10000f) / 10000f * resources.displayMetrics.heightPixels).coerceAtMost((resources.displayMetrics.heightPixels - 1).toFloat())

    fun tap(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(screenX(x), screenY(y)) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 70))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long = 350): Boolean {
        val path = Path().apply {
            moveTo(screenX(x1), screenY(y1))
            lineTo(screenX(x2), screenY(y2))
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs.coerceIn(100, 1500)))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    fun setFocusedText(value: String): Boolean {
        if (value.isEmpty() || value.length > 500) return false
        val root = rootInActiveWindow ?: return false
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false

        // Refuse password/PIN/OTP-like fields even when a remote command is authenticated.
        if (!focused.isEditable || focused.isPassword) return false
        val fieldLabel = listOfNotNull(
            focused.hintText?.toString(),
            focused.contentDescription?.toString()
        ).joinToString(" ").lowercase()
        val sensitiveMarkers = listOf("password", "passcode", "one-time", "otp", "verification code", "security code", "pin")
        if (sensitiveMarkers.any { fieldLabel.contains(it) }) return false

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
        }
        return focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    companion object {
        private const val TAG = "AndroidAIOperator"
        @Volatile var instance: OperatorAccessibilityService? = null
            private set
        @Volatile var latestEvent: String = "No accessibility events received"
            private set
    }
}
