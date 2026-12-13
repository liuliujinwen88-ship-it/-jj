package com.jjchess.assistant.automation

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent

class JjAccessibilityService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onServiceConnected() {
        instance = this
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    fun performUciMove(move: String, boardRect: Rect, frameWidth: Int, frameHeight: Int): Boolean {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        if (!prefs.getBoolean(AUTO_MOVE_KEY, false)) return false
        if (move.length < 4) return false
        val fromFile = move[0].code - 'a'.code
        val fromRank = move[1].digitToIntOrNull() ?: return false
        val toFile = move[2].code - 'a'.code
        val toRank = move[3].digitToIntOrNull() ?: return false
        if (fromFile !in 0..8 || toFile !in 0..8 || fromRank !in 0..9 || toRank !in 0..9) return false

        val cellWidth = boardRect.width() / 8f
        val cellHeight = boardRect.height() / 9f
        val fromX = boardRect.left + fromFile * cellWidth
        val fromY = boardRect.top + (9 - fromRank) * cellHeight
        val toX = boardRect.left + toFile * cellWidth
        val toY = boardRect.top + (9 - toRank) * cellHeight
        val display = resources.displayMetrics
        val scaleX = display.widthPixels / frameWidth.toFloat()
        val scaleY = display.heightPixels / frameHeight.toFloat()
        val path = Path().apply {
            moveTo(fromX * scaleX, fromY * scaleY)
            lineTo(toX * scaleX, toY * scaleY)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 80, 240))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    companion object {
        const val PREFS = "jj_assistant_prefs"
        const val AUTO_MOVE_KEY = "auto_move_enabled"
        const val AUTO_MOVE_NOTICE_KEY = "auto_move_notice_seen"
        @Volatile
        var instance: JjAccessibilityService? = null
            private set
    }
}
