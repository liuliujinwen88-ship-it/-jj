package com.jjchess.assistant

import android.app.Service
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class OverlayService : Service() {
    private lateinit var windowManager: WindowManager
    private var panel: LinearLayout? = null
    private lateinit var layoutParams: WindowManager.LayoutParams

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "缺少悬浮窗权限。", Toast.LENGTH_SHORT).show()
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(NOTIFICATION_ID, buildNotification())
        val fen = intent?.getStringExtra(EXTRA_FEN).orEmpty()
        if (panel == null) createPanel(fen) else updatePanel(fen)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        panel?.let { windowManager.removeView(it) }
        panel = null
        super.onDestroy()
    }

    private fun createPanel(fen: String) {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        layoutParams = WindowManager.LayoutParams(
            (resources.displayMetrics.widthPixels * 0.78f).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 20
            y = 120
        }
        val overlay = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 12, 18, 12)
            background = GradientDrawable().apply {
                setColor(0xee202124.toInt())
                cornerRadius = 18f
            }
            addView(TextView(this@OverlayService).apply {
                text = "JJ 象棋助手  ·  拖动此处移动"
                setTextColor(Color.WHITE)
                textSize = 14f
                setOnTouchListener(::dragPanel)
            })
            addView(TextView(this@OverlayService).apply {
                tag = FEN_TAG
                setTextColor(Color.WHITE)
                textSize = 12f
                maxLines = 4
            })
            addView(TextView(this@OverlayService).apply {
                text = "引擎未连接 · 自动落子关闭"
                setTextColor(0xffffd180.toInt())
                textSize = 12f
            })
            addView(TextView(this@OverlayService).apply {
                text = "收起悬浮窗"
                setTextColor(0xff90caf9.toInt())
                gravity = Gravity.END
                setPadding(0, 8, 0, 0)
                setOnClickListener { stopSelf() }
            })
        }
        panel = overlay
        updatePanel(fen)
        windowManager.addView(overlay, layoutParams)
    }

    private fun buildNotification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "象棋分析悬浮窗", NotificationManager.IMPORTANCE_LOW)
        )
        val stopIntent = PendingIntent.getService(
            this,
            0,
            Intent(this, OverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .setContentTitle("JJ 象棋助手正在显示悬浮窗")
            .setContentText("点击“关闭悬浮窗”可停止")
            .setOngoing(true)
            .addAction(
                Notification.Action.Builder(
                    android.graphics.drawable.Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
                    "关闭悬浮窗",
                    stopIntent
                ).build()
            )
            .build()
    }

    private fun updatePanel(fen: String) {
        val fenView = panel?.findViewWithTag<TextView>(FEN_TAG) ?: return
        fenView.text = "局面 FEN：\n${fen.ifBlank { "尚未设置" }}"
    }

    private fun dragPanel(view: View, event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                startX = layoutParams.x
                startY = layoutParams.y
                touchX = event.rawX
                touchY = event.rawY
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                layoutParams.x = startX + (event.rawX - touchX).toInt()
                layoutParams.y = startY + (event.rawY - touchY).toInt()
                panel?.let { windowManager.updateViewLayout(it, layoutParams) }
                return true
            }
        }
        return false
    }

    private var startX = 0
    private var startY = 0
    private var touchX = 0f
    private var touchY = 0f

    companion object {
        const val EXTRA_FEN = "fen"
        private const val ACTION_STOP = "com.jjchess.assistant.STOP_OVERLAY"
        private const val CHANNEL_ID = "chess_overlay"
        private const val NOTIFICATION_ID = 17
        private const val FEN_TAG = "fen_text"
    }
}
