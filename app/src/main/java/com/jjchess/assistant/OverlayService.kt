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
    private var candidates = listOf<String>()
    private var fen = ""
    private var engineConnected = false
    private var statusText = "等待分析"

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
        engineConnected = intent?.getBooleanExtra(EXTRA_ENGINE_CONNECTED, engineConnected) ?: engineConnected
        val fen = intent?.getStringExtra(EXTRA_FEN).orEmpty()
        if (panel == null) createPanel(fen) else updatePanel(fen)
        refreshStatusView()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        panel?.let { windowManager.removeView(it) }
        panel = null
        if (instance === this) instance = null
        super.onDestroy()
    }

    private fun createPanel(fen: String) {
        instance = this
        this.fen = fen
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
                tag = STATUS_TAG
                setTextColor(0xffffd180.toInt())
                textSize = 12f
            })
            addView(TextView(this@OverlayService).apply {
                tag = LINES_TAG
                text = "候选着法：暂无分析结果"
                setTextColor(Color.WHITE)
                textSize = 12f
                setLineSpacing(2f, 1f)
            })
            addView(LinearLayout(this@OverlayService).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(TextView(this@OverlayService).apply {
                    text = "缩小"
                    setTextColor(0xff90caf9.toInt())
                    setPadding(0, 8, 32, 0)
                    setOnClickListener { resizePanel(0.88f) }
                })
                addView(TextView(this@OverlayService).apply {
                    text = "放大"
                    setTextColor(0xff90caf9.toInt())
                    setPadding(32, 8, 32, 0)
                    setOnClickListener { resizePanel(1.12f) }
                })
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
        this.fen = fen
        val fenView = panel?.findViewWithTag<TextView>(FEN_TAG) ?: return
        fenView.text = "局面 FEN：\n${fen.ifBlank { "尚未设置" }}"
        refreshCandidateView()
    }

    fun updatePosition(fen: String) {
        updatePanel(fen)
    }

    fun updateAnalysis(status: String, candidateLines: List<String>) {
        statusText = status
        candidates = candidateLines
        refreshStatusView()
        refreshCandidateView()
    }

    fun updateEngineConnection(connected: Boolean) {
        engineConnected = connected
        refreshStatusView()
    }

    private fun refreshStatusView() {
        val statusView = panel?.findViewWithTag<TextView>(STATUS_TAG) ?: return
        statusView.text = if (engineConnected) {
            "引擎已连接 · $statusText"
        } else {
            "引擎未连接 · 自动落子关闭"
        }
    }

    private fun refreshCandidateView() {
        val linesView = panel?.findViewWithTag<TextView>(LINES_TAG) ?: return
        linesView.text = if (candidates.isEmpty()) "候选着法：暂无分析结果"
        else "候选着法：\n" + candidates.joinToString("\n")
    }

    private fun resizePanel(scale: Float) {
        val screenWidth = resources.displayMetrics.widthPixels
        val current = layoutParams.width
        val target = (current * scale).toInt().coerceIn(240, screenWidth - 32)
        layoutParams.width = target
        panel?.let { windowManager.updateViewLayout(it, layoutParams) }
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
        const val EXTRA_ENGINE_CONNECTED = "engine_connected"
        const val ACTION_STOP = "com.jjchess.assistant.STOP_OVERLAY"
        @Volatile private var instance: OverlayService? = null
        fun updatePosition(fen: String) = instance?.updatePosition(fen)
        fun updateEngineConnection(connected: Boolean) = instance?.updateEngineConnection(connected)
        fun update(status: String, lines: List<String>) = instance?.updateAnalysis(status, lines)
        private const val CHANNEL_ID = "chess_overlay"
        private const val NOTIFICATION_ID = 17
        private const val FEN_TAG = "fen_text"
        private const val STATUS_TAG = "overlay_status"
        private const val LINES_TAG = "overlay_lines"
    }
}
