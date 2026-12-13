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
import com.jjchess.assistant.library.CloudGameClient
import com.jjchess.assistant.library.GameLibrary
import com.jjchess.assistant.library.GameRecord
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {
    private val position = BoardPosition()
    private lateinit var board: BoardView
    private lateinit var fenText: TextView
    private lateinit var screenshotPreview: ImageView
    private lateinit var moveTimeInput: EditText
    private lateinit var searchDepthInput: EditText
    private lateinit var engineStatusText: TextView
    private lateinit var cloudEndpointInput: EditText
    private lateinit var cloudCatalogInput: EditText
    private lateinit var cloudTokenInput: EditText
    private lateinit var libraryStatusText: TextView
    private lateinit var soundPlayer: BoardSoundPlayer
    private var selectedPiece: Char = 'P'
    private var boardRect: Rect? = null
    private var frameWidth = 0
    private var frameHeight = 0
    private var pikafish: PikafishNative? = null
    private val executor = Executors.newSingleThreadExecutor()
    private val recognitionExecutor = Executors.newSingleThreadExecutor()
    private val libraryExecutor = Executors.newSingleThreadExecutor()
    private val recognitionRunning = AtomicBoolean(false)
    private val engineInitializing = AtomicBoolean(false)
    private val engineThreads = Runtime.getRuntime().availableProcessors().coerceIn(1, 8)
    private val candidateLines = mutableMapOf<Int, String>()
    private lateinit var gameLibrary: GameLibrary
    private val cloudGameClient = CloudGameClient()

    private val projectionManager by lazy {
        getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(247, 244, 237)
        window.navigationBarColor = Color.rgb(247, 244, 237)
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        soundPlayer = BoardSoundPlayer(this).apply {
            enabled = getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(SOUND_ENABLED_KEY, true)
        }
        gameLibrary = GameLibrary(this)
        position.setInitialPosition()
        setContentView(buildContent())
        refreshFen()
        ScreenCaptureService.frameListener = { bitmap ->
            if (!recognitionRunning.compareAndSet(false, true)) {
                bitmap.recycle()
            } else {
                try {
                    recognitionExecutor.execute {
                        try {
                            applyRecognition(bitmap, playMoveSound = true)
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
        libraryExecutor.shutdownNow()
        executor.shutdownNow()
        soundPlayer.release()
        gameLibrary.close()
        pikafish?.shutdown()
        super.onDestroy()
    }

    private fun applyRecognition(bitmap: android.graphics.Bitmap, playMoveSound: Boolean = false) {
        val result = BoardRecognizer.recognize(bitmap)
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            if (playMoveSound) playRecognizedMoveSound(result.position)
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
            onSquareEdited = soundPlayer::play
            onIllegalMove = {
                Toast.makeText(this@MainActivity, "此着不合法，请重新选择棋子或落点。", Toast.LENGTH_SHORT).show()
            }
        }
        content.addView(Switch(this).apply {
            text = "走棋模式（先选棋子，再点目标格）"
            isChecked = true
            setOnCheckedChangeListener { _, checked -> board.playMode = checked }
        }, matchWrap())
        content.addView(board, LinearLayout.LayoutParams(-1, dp(350)))
        content.addView(button("载入标准开局").apply {
            setOnClickListener {
                position.setInitialPosition()
                board.invalidate()
                refreshFen()
            }
        }, matchWrap())
        content.addView(label("走棋模式会校验轮到方、棋子走法和将帅安全；关闭走棋模式可摆棋校正。", 13f, false))
        content.addView(buildPiecePalette())
        content.addView(buildTurnControls())
        content.addView(label("当前 FEN", 15f, true))
        fenText = label("", 13f, false).apply {
            setTextIsSelectable(true)
            setBackgroundColor(Color.WHITE)
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        content.addView(fenText, matchWrap())

        content.addView(label("棋谱库与云库", 18f, true))
        content.addView(label("查询按钮只发送当前 FEN；下载按钮只获取棋库，不上传局面或截图。查询地址留空可只查本机缓存。JSON 格式：{ \"games\": [{ \"title\", \"fen\", \"moves\", \"result\", \"source\" }] }。", 13f, false))
        cloudEndpointInput = EditText(this).apply {
            hint = "HTTPS 局面查询 API 地址（可留空）"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setText(getSharedPreferences(PREFS, MODE_PRIVATE).getString(CLOUD_ENDPOINT_KEY, ""))
        }
        content.addView(cloudEndpointInput, matchWrap())
        cloudCatalogInput = EditText(this).apply {
            hint = "HTTPS 整库 JSON 下载地址（可留空）"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setText(
                getSharedPreferences(PREFS, MODE_PRIVATE)
                    .getString(CLOUD_CATALOG_KEY, DEFAULT_CLOUD_CATALOG_URL)
            )
        }
        content.addView(cloudCatalogInput, matchWrap())
        cloudTokenInput = EditText(this).apply {
            hint = "可选 Bearer Token（自建 API）"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(getSharedPreferences(PREFS, MODE_PRIVATE).getString(CLOUD_TOKEN_KEY, ""))
        }
        content.addView(cloudTokenInput, matchWrap())
        content.addView(button("查询当前局面棋谱").apply {
            setOnClickListener { queryGameLibrary() }
        }, matchWrap())
        content.addView(button("下载并导入在线棋库").apply {
            setOnClickListener { downloadGameCatalog() }
        }, matchWrap())
        content.addView(button("保存当前局面到本地库").apply {
            setOnClickListener { saveCurrentPositionLocally() }
        }, matchWrap())
        libraryStatusText = label("本地库尚无查询结果。", 13f, false).apply {
            setTextIsSelectable(true)
            setBackgroundColor(Color.WHITE)
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        content.addView(libraryStatusText, matchWrap())

        content.addView(label("音效", 18f, true))
        val soundSwitch = Switch(this).apply {
            text = "原创合成落子/吃子音效"
            isChecked = soundPlayer.enabled
            setOnCheckedChangeListener { _, checked ->
                soundPlayer.enabled = checked
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putBoolean(SOUND_ENABLED_KEY, checked)
                    .apply()
            }
        }
        content.addView(soundSwitch, matchWrap())
        content.addView(label("手动编辑棋盘时，放置/覆盖棋子会播放对应音效；实时识别到一次棋子移动时也会播放，识别截图本身不上传。音效为本机合成，不包含或复制第三方音频。", 12f, false))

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
        engineStatusText = label("引擎状态：尚未启动", 13f, false).apply {
            tag = ENGINE_STATUS_TAG
        }
        content.addView(engineStatusText, matchWrap())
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

    private fun saveCurrentPositionLocally() {
        val fen = position.toFen()
        val title = "手动保存 · ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())}"
        libraryExecutor.execute {
            try {
                gameLibrary.save(GameRecord(title, fen, "", "", "本地"))
                val records = gameLibrary.findByPosition(fen)
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        showGameRecords("已保存到本机，不会上传。", records)
                    }
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        libraryStatusText.text = "本地保存失败：${error.message ?: error.javaClass.simpleName}"
                    }
                }
            }
        }
    }

    private fun queryGameLibrary() {
        val fen = position.toFen()
        val endpoint = cloudEndpointInput.text.toString().trim()
        val token = cloudTokenInput.text.toString()
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString(CLOUD_ENDPOINT_KEY, endpoint)
            .putString(CLOUD_CATALOG_KEY, cloudCatalogInput.text.toString().trim())
            .putString(CLOUD_TOKEN_KEY, token)
            .apply()
        libraryStatusText.text = "正在查询本机缓存${if (endpoint.isNotBlank()) "和云库" else ""}…"
        libraryExecutor.execute {
            try {
                val localRecords = gameLibrary.findByPosition(fen)
                val cloudRecords = if (endpoint.isBlank()) {
                    emptyList()
                } else {
                    cloudGameClient.search(endpoint, token, fen).also { records ->
                        records.forEach(gameLibrary::save)
                    }
                }
                val combined = (cloudRecords + localRecords).distinctBy {
                    Triple(it.title, it.moves, it.source)
                }
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        val status = when {
                            endpoint.isBlank() -> "本机精确局面查询完成。"
                            cloudRecords.isEmpty() -> "云库查询完成，未找到匹配棋谱。"
                            else -> "云库返回 ${cloudRecords.size} 条记录，已缓存到本机。"
                        }
                        showGameRecords(status, combined)
                    }
                }
            } catch (error: Exception) {
                val cachedResult = try {
                    gameLibrary.findByPosition(fen) to null
                } catch (cacheError: Exception) {
                    emptyList<GameRecord>() to cacheError
                }
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        val (cached, cacheError) = cachedResult
                        val cacheFailure = cacheError?.let {
                            "；本机缓存读取也失败：${it.message ?: it.javaClass.simpleName}"
                        }.orEmpty()
                        showGameRecords(
                            "云库/棋谱查询失败：${error.message ?: error.javaClass.simpleName}" +
                                if (cached.isNotEmpty()) "；以下为本机缓存结果。" else cacheFailure,
                            cached
                        )
                    }
                }
            }
        }
    }

    private fun downloadGameCatalog() {
        val catalogUrl = cloudCatalogInput.text.toString().trim()
        val token = cloudTokenInput.text.toString()
        val currentFen = position.toFen()
        if (catalogUrl.isBlank()) {
            libraryStatusText.text = "请先填写公开或自建 HTTPS JSON 棋库下载地址。"
            return
        }
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString(CLOUD_ENDPOINT_KEY, cloudEndpointInput.text.toString().trim())
            .putString(CLOUD_CATALOG_KEY, catalogUrl)
            .putString(CLOUD_TOKEN_KEY, token)
            .apply()
        libraryStatusText.text = "正在下载棋库；仅下载棋谱数据，不会上传当前局面或截图…"
        libraryExecutor.execute {
            try {
                val records = cloudGameClient.downloadCatalog(catalogUrl, token)
                gameLibrary.saveAll(records)
                val currentPositionRecords = gameLibrary.findByPosition(currentFen)
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        showGameRecords("已下载并缓存 ${records.size} 条棋谱。", currentPositionRecords)
                    }
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        libraryStatusText.text =
                            "在线棋库下载失败：${error.message ?: error.javaClass.simpleName}"
                    }
                }
            }
        }
    }

    private fun showGameRecords(status: String, records: List<GameRecord>) {
        val details = records.take(20).joinToString("\n\n") { record ->
            buildString {
                append(record.title)
                if (record.result.isNotBlank()) append(" · ${record.result}")
                append(" · ${record.source}")
                if (record.moves.isNotBlank()) append("\n${record.moves}")
            }
        }
        libraryStatusText.text = if (details.isBlank()) status else "$status\n\n$details"
    }

    private fun playRecognizedMoveSound(nextPosition: BoardPosition) {
        val removed = mutableListOf<Pair<Int, Int>>()
        val added = mutableListOf<Pair<Int, Int>>()
        for (rank in 0 until BoardPosition.RANKS) {
            for (file in 0 until BoardPosition.FILES) {
                val oldPiece = position.pieceAt(rank, file)
                val newPiece = nextPosition.pieceAt(rank, file)
                if (oldPiece != BoardPosition.EMPTY && newPiece == BoardPosition.EMPTY) {
                    removed += rank to file
                } else if (oldPiece != newPiece && newPiece != BoardPosition.EMPTY) {
                    added += rank to file
                }
            }
        }
        if (removed.size == 1 && added.size == 1 && removed.single() != added.single()) {
            val (destinationRank, destinationFile) = added.single()
            soundPlayer.play(position.pieceAt(destinationRank, destinationFile) != BoardPosition.EMPTY)
        }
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
        engineStatusText.text = "引擎状态：正在初始化 NNUE…"
        Toast.makeText(this, "正在准备 Pikafish NNUE 网络，可能需要数分钟。", Toast.LENGTH_LONG).show()
        executor.execute {
            try {
                val network = EngineNetwork.ensureNetwork(this)
                val engine = PikafishNative { line ->
                    runOnUiThread { handleEngineLine(line) }
                }
                val ready = engine.initialize(network.absolutePath)
                if (!ready) {
                    engine.shutdown()
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) {
                            engineStatusText.text = "引擎状态：初始化失败"
                            Toast.makeText(this, "Pikafish 初始化失败。", Toast.LENGTH_LONG).show()
                        }
                    }
                    return@execute
                }
                engine.setOptions(threads = engineThreads)
                if (isFinishing || isDestroyed) {
                    engine.shutdown()
                    return@execute
                }
                pikafish = engine
                runOnUiThread {
                    engineStatusText.text = "引擎状态：Pikafish 和 NNUE 已就绪"
                    Toast.makeText(this, "Pikafish 和 NNUE 已启动", Toast.LENGTH_LONG).show()
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        engineStatusText.text = "引擎状态：初始化失败"
                        Toast.makeText(this, "Pikafish 初始化失败：${error.message}", Toast.LENGTH_LONG).show()
                    }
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
        val positionError = engine.setPosition(position.toFen())
        if (positionError != null) {
            engineStatusText.text = "引擎状态：当前局面不受支持"
            Toast.makeText(this, "引擎无法分析当前局面：$positionError", Toast.LENGTH_LONG).show()
            return
        }
        engine.setOptions(threads = engineThreads)
        engine.startSearch(moveTime, depth)
        engineStatusText.text = "引擎状态：正在分析"
        Toast.makeText(this, "开始 MultiPV=3 分析", Toast.LENGTH_SHORT).show()
    }

    private fun handleEngineLine(line: String) {
        if (isFinishing || isDestroyed) return
        val bestMove = EngineLineParser.parseBestmove(line)
        if (bestMove != null) {
            engineStatusText.text = "引擎状态：分析完成（最佳着法 $bestMove）"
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
        engineStatusText.text = "引擎状态：搜索深度 ${candidate.depth}"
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
        private const val PREFS = "jj_assistant"
        private const val SOUND_ENABLED_KEY = "sound_enabled"
        private const val CLOUD_ENDPOINT_KEY = "cloud_endpoint"
        private const val CLOUD_CATALOG_KEY = "cloud_catalog"
        private const val CLOUD_TOKEN_KEY = "cloud_token"
        private const val DEFAULT_CLOUD_CATALOG_URL =
            "https://raw.githubusercontent.com/liuliujinwen88-ship-it/-jj/main/app/src/main/assets/xiangqi_games.json"
        private const val REQUEST_SCREENSHOT = 41
        private const val REQUEST_MEDIA_PROJECTION = 42
        private const val REQUEST_NOTIFICATION = 43
        private const val CANDIDATE_TAG = "candidate_lines"
        private const val ENGINE_STATUS_TAG = "engine_status"
    }
}
