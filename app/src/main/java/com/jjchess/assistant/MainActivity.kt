package com.jjchess.assistant

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.widget.Switch
import android.widget.EditText
import android.media.projection.MediaProjectionManager
import com.jjchess.assistant.capture.ScreenCaptureService
import com.jjchess.assistant.recognition.BoardRecognizer
import com.jjchess.assistant.engine.EngineLineParser
import com.jjchess.assistant.engine.EngineNetwork
import com.jjchess.assistant.engine.PikafishNative
import com.jjchess.assistant.automation.JjAccessibilityService
import android.graphics.Rect
import android.graphics.BitmapFactory
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean
import android.text.InputType

class MainActivity : Activity() {
    private val position = BoardPosition()
    private lateinit var board: BoardView
    private lateinit var fenText: TextView
    private lateinit var screenshotPreview: ImageView
    private lateinit var moveTimeInput: EditText
    private lateinit var searchDepthInput: EditText
    private var selectedPiece: Char = 'P'
    private var boardRect: Rect? = null
    private var frameWidth = 0
    private var frameHeight = 0
    private var pikafish: PikafishNative? = null
    private val executor = Executors.newSingleThreadExecutor()
    private val recognitionExecutor = Executors.newSingleThreadExecutor()
    private val recognitionRunning = AtomicBoolean(false)
    private val engineInitializing = AtomicBoolean(false)
    private val engineThreads = Runtime.getRuntime().availableProcessors().coerceIn(1, 8)
    private val candidateLines = mutableMapOf<Int, String>()

    private val projectionManager by lazy {
        getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(247, 244, 237)
        window.navigationBarColor = Color.rgb(247, 244, 237)
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        setContentView(buildContent())
        refreshFen()
        ScreenCaptureService.frameListener = { bitmap ->
            if (!recognitionRunning.compareAndSet(false, true)) {
                bitmap.recycle()
            } else {
                try {
                    recognitionExecutor.execute {
                        try {
                            applyRecognition(bitmap)
                        } finally {
                            bitmap.recycle()
                            recognitionRunning.set(false)
                        }
                    }
                } catch (_: RejectedExecutionException) {
                    bitmap.recycle()
                    recognitionRunning.set(false)
                }
            }
        }
    }

    override fun onDestroy() {
        ScreenCaptureService.frameListener = null
        recognitionExecutor.shutdownNow()
        executor.shutdownNow()
        pikafish?.shutdown()
        super.onDestroy()
    }

    private fun applyRecognition(bitmap: android.graphics.Bitmap) {
        val result = BoardRecognizer.recognize(bitmap)
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            position.copyFrom(result.position)
            boardRect = result.boardRect
            frameWidth = bitmap.width
            frameHeight = bitmap.height
            board.invalidate()
            refreshFen()
            fenText.text = "${position.toFen()}\n检测到棋子：${result.detectedPieces} 枚"
        }
    }

    private fun buildContent(): View {
        val scroll = ScrollView(this).apply { setBackgroundColor(Color.rgb(247, 244, 237)) }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(24))
        }
        content.setOnApplyWindowInsetsListener { view, insets -> applySystemBarInsets(view, insets) }
        scroll.addView(content)
        content.addView(label("JJ 象棋助手", 25f, true))
        content.addView(label("本地棋局编辑与分析准备工具", 14f, false).apply { setTextColor(Color.DKGRAY) })

        val screenshotButton = button("导入棋盘截图")
        screenshotButton.setOnClickListener { chooseScreenshot() }
        content.addView(screenshotButton, matchWrap())
        content.addView(label("截图可本地预览；实时识别为几何与棋子颜色/字形启发式，可在棋盘上手动校正。", 13f, false))
        content.addView(button("开始实时屏幕截图").apply {
            setOnClickListener { requestScreenCapture() }
        }, matchWrap())
        content.addView(button("停止实时截屏").apply {
            setOnClickListener {
                startService(Intent(this@MainActivity, ScreenCaptureService::class.java).setAction(ScreenCaptureService.ACTION_STOP))
            }
        }, matchWrap())
        screenshotPreview = ImageView(this).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            visibility = View.GONE
        }
        content.addView(screenshotPreview, LinearLayout.LayoutParams(-1, dp(170)))

        board = BoardView(this, position).apply {
            selectedPiece = this@MainActivity.selectedPiece
            onPositionChanged = ::refreshFen
        }
        content.addView(board, LinearLayout.LayoutParams(-1, dp(350)))
        content.addView(button("载入标准开局").apply {
            setOnClickListener {
                position.setInitialPosition()
                board.invalidate()
                refreshFen()
            }
        }, matchWrap())
        content.addView(label("点选棋盘放置/移除所选棋子", 13f, false))
        content.addView(buildPiecePalette())
        content.addView(buildTurnControls())
        content.addView(label("当前 FEN", 15f, true))
        fenText = label("", 13f, false).apply {
            setTextIsSelectable(true)
            setBackgroundColor(Color.WHITE)
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        content.addView(fenText, matchWrap())

        content.addView(label("实时分析", 18f, true))
        content.addView(label("Pikafish MultiPV=3；线程按设备核心自适应（最多 8），Hash 64 MB。", 14f, false))
        val searchOptions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        moveTimeInput = EditText(this).apply {
            hint = "思考毫秒"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText("3000")
        }
        searchDepthInput = EditText(this).apply {
            hint = "搜索深度"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText("18")
        }
        searchOptions.addView(moveTimeInput, LinearLayout.LayoutParams(0, dp(52), 1f))
        searchOptions.addView(searchDepthInput, LinearLayout.LayoutParams(0, dp(52), 1f))
        content.addView(searchOptions, matchWrap())
        content.addView(button("下载 NNUE 并启动引擎").apply {
            setOnClickListener { initializeEngine() }
        }, matchWrap())
        content.addView(button("开始分析当前局面").apply {
            setOnClickListener { startAnalysis() }
        }, matchWrap())
        content.addView(label("候选着法：尚未分析", 13f, false).apply {
            tag = CANDIDATE_TAG
        })
        content.addView(button("显示分析悬浮窗").apply {
            setOnClickListener { showOverlay() }
        }, matchWrap())
        content.addView(label("悬浮窗权限仅用于显示本应用分析面板。", 13f, false))
        val prefs = getSharedPreferences(JjAccessibilityService.PREFS, Context.MODE_PRIVATE)
        val autoSwitch = Switch(this).apply {
            text = "自动落子（默认关闭）"
            isChecked = prefs.getBoolean(JjAccessibilityService.AUTO_MOVE_KEY, false)
            setOnCheckedChangeListener { _, checked ->
                if (checked && JjAccessibilityService.instance == null) {
                    isChecked = false
                    prefs.edit().putBoolean(JjAccessibilityService.AUTO_MOVE_KEY, false).apply()
                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    Toast.makeText(this@MainActivity, "请开启 JJ 象棋助手无障碍服务，开启后才能执行手势。", Toast.LENGTH_LONG).show()
                } else {
                    prefs.edit().putBoolean(JjAccessibilityService.AUTO_MOVE_KEY, checked).apply()
                    Toast.makeText(this@MainActivity, if (checked) "自动落子已开启" else "自动落子已关闭", Toast.LENGTH_SHORT).show()
                }
            }
        }
        content.addView(autoSwitch, matchWrap())
        content.addView(label("无障碍服务仅用于：在自动落子明确开启后，由引擎着法生成一次点击手势。关闭后绝不触控。", 12f, false))
        return scroll
    }

    private fun buildPiecePalette(): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val palette = listOf(
            "帥" to 'K', "仕" to 'A', "相" to 'B', "馬" to 'N', "車" to 'R', "炮" to 'C', "兵" to 'P',
            "將" to 'k', "士" to 'a', "象" to 'b', "馬" to 'n', "車" to 'r', "炮" to 'c', "卒" to 'p', "清空" to BoardPosition.EMPTY
        )
        val horizontal = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        for ((name, piece) in palette) {
            row.addView(button(name).apply {
                minWidth = dp(48)
                setOnClickListener {
                    selectedPiece = piece
                    board.selectedPiece = piece
                    Toast.makeText(this@MainActivity, "已选择：$name", Toast.LENGTH_SHORT).show()
                }
            })
        }
        horizontal.addView(row)
        return horizontal
    }

    private fun buildTurnControls(): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(button("红方走").apply {
            setOnClickListener { position.setRedToMove(true); refreshFen() }
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
        row.addView(button("黑方走").apply {
            setOnClickListener { position.setRedToMove(false); refreshFen() }
        }, LinearLayout.LayoutParams(0, dp(48), 1f))
        return row
    }

    private fun chooseScreenshot() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
        }
        startActivityForResult(intent, REQUEST_SCREENSHOT)
    }

    private fun requestScreenCapture() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATION)
            return
        }
        startActivityForResult(projectionManager.createScreenCaptureIntent(), REQUEST_MEDIA_PROJECTION)
    }

    private fun initializeEngine() {
        if (!engineInitializing.compareAndSet(false, true)) {
            Toast.makeText(this, "引擎初始化正在进行。", Toast.LENGTH_SHORT).show()
            return
        }
        Toast.makeText(this, "正在准备 Pikafish NNUE 网络，可能需要数分钟。", Toast.LENGTH_LONG).show()
        executor.execute {
            try {
                val network = EngineNetwork.ensureNetwork(this)
                val engine = PikafishNative { line ->
                    runOnUiThread { handleEngineLine(line) }
                }
                val ready = engine.initialize(network.absolutePath)
                engine.setOptions(threads = engineThreads)
                if (isFinishing || isDestroyed) {
                    engine.shutdown()
                    return@execute
                }
                pikafish = engine
                runOnUiThread {
                    Toast.makeText(this, if (ready) "Pikafish 和 NNUE 已启动" else "Pikafish 初始化失败", Toast.LENGTH_LONG).show()
                }
            } catch (error: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "NNUE 下载失败：${error.message}", Toast.LENGTH_LONG).show()
                }
            } finally {
                engineInitializing.set(false)
            }
        }
    }

    private fun startAnalysis() {
        val engine = pikafish
        if (engine == null) {
            Toast.makeText(this, "请先下载 NNUE 并启动引擎。", Toast.LENGTH_SHORT).show()
            return
        }
        val moveTime = moveTimeInput.text.toString().toIntOrNull()?.takeIf { it in 1..600_000 }
        val depth = searchDepthInput.text.toString().toIntOrNull()?.takeIf { it in 1..100 }
        if (moveTime == null || depth == null) {
            Toast.makeText(this, "思考时间需为 1–600000 毫秒，深度需为 1–100。", Toast.LENGTH_LONG).show()
            return
        }
        candidateLines.clear()
        engine.setPosition(position.toFen())
        engine.setOptions(threads = engineThreads)
        engine.startSearch(moveTime, depth)
        Toast.makeText(this, "开始 MultiPV=3 分析", Toast.LENGTH_SHORT).show()
    }

    private fun handleEngineLine(line: String) {
        if (isFinishing || isDestroyed) return
        val bestMove = EngineLineParser.parseBestmove(line)
        if (bestMove != null) {
            val rect = boardRect
            if (ScreenCaptureService.isCapturing && rect != null && frameWidth > 0 && frameHeight > 0) {
                JjAccessibilityService.instance?.performUciMove(bestMove, rect, frameWidth, frameHeight)
            }
            OverlayService.update(
                "分析完成 · 最佳着法 $bestMove · 自动落子由开关控制",
                candidateLines.toSortedMap().values.toList()
            )
            return
        }
        val candidate = EngineLineParser.parse(line) ?: return
        candidateLines[candidate.multipv] =
            "${candidate.multipv}. ${candidate.score} · 深度 ${candidate.depth} · ${candidate.pv}"
        val sorted = candidateLines.toSortedMap().values.toList()
        window.decorView.findViewWithTag<TextView>(CANDIDATE_TAG)?.text =
            "候选着法：\n" + sorted.take(3).joinToString("\n")
        OverlayService.update(
            "搜索中 · 深度 ${candidate.depth} · 节点 ${candidate.nodes} · NPS ${candidate.nps}",
            sorted.take(3)
        )
    }

    @Deprecated("Uses the platform document picker to avoid requesting broad storage access.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_MEDIA_PROJECTION && resultCode == RESULT_OK && data != null) {
            startForegroundService(
                Intent(this, ScreenCaptureService::class.java).apply {
                    putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
                    putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data)
                }
            )
            Toast.makeText(this, "实时截图已开始，每秒最多分析一次。", Toast.LENGTH_LONG).show()
            return
        }
        if (requestCode == REQUEST_SCREENSHOT && resultCode == RESULT_OK) {
            val uri: Uri = data?.data ?: return
            screenshotPreview.setImageURI(uri)
            screenshotPreview.visibility = View.VISIBLE
            recognitionExecutor.execute {
                val bitmap = contentResolver.openInputStream(uri)?.use { input ->
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeStream(input, null, bounds)
                    val sample = maxOf(1, maxOf(bounds.outWidth / 1080, bounds.outHeight / 1920))
                    contentResolver.openInputStream(uri)?.use { second ->
                        BitmapFactory.decodeStream(second, null, BitmapFactory.Options().apply { inSampleSize = sample })
                    }
                } ?: return@execute
                try {
                    applyRecognition(bitmap)
                } finally {
                    bitmap.recycle()
                }
            }
            Toast.makeText(this, "截图正在本地识别，结果可手动校正。", Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Use the system permission dialog result to continue screen-capture setup.")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_NOTIFICATION) return
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            startActivityForResult(projectionManager.createScreenCaptureIntent(), REQUEST_MEDIA_PROJECTION)
        } else {
            Toast.makeText(this, "需要通知权限以显示屏幕捕获前台服务状态。", Toast.LENGTH_LONG).show()
        }
    }

    private fun showOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            Toast.makeText(this, "请允许“JJ 象棋助手”显示在其他应用上层。", Toast.LENGTH_LONG).show()
            return
        }
        startService(Intent(this, OverlayService::class.java).putExtra(OverlayService.EXTRA_FEN, position.toFen()))
    }

    private fun refreshFen() {
        if (::fenText.isInitialized) fenText.text = position.toFen()
    }

    @Suppress("DEPRECATION")
    private fun applySystemBarInsets(view: View, insets: WindowInsets): WindowInsets {
        val top: Int
        val bottom: Int
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bars = insets.getInsets(WindowInsets.Type.systemBars())
            top = bars.top
            bottom = bars.bottom
        } else {
            top = insets.systemWindowInsetTop
            bottom = insets.systemWindowInsetBottom
        }
        view.setPadding(dp(16), top + dp(12), dp(16), bottom + dp(24))
        return insets
    }

    private fun label(text: String, size: Float, bold: Boolean) = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(Color.rgb(44, 40, 35))
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setPadding(0, dp(7), 0, dp(7))
    }

    private fun button(text: String) = Button(this).apply {
        this.text = text
        isAllCaps = false
    }

    private fun matchWrap() = LinearLayout.LayoutParams(-1, -2).apply {
        topMargin = dp(4)
        bottomMargin = dp(4)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val REQUEST_SCREENSHOT = 41
        private const val REQUEST_MEDIA_PROJECTION = 42
        private const val REQUEST_NOTIFICATION = 43
        private const val CANDIDATE_TAG = "candidate_lines"
    }
}
