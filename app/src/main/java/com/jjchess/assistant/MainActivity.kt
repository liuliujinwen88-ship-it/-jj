package com.jjchess.assistant

import android.app.Activity
import android.content.Intent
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

class MainActivity : Activity() {
    private val position = BoardPosition()
    private lateinit var board: BoardView
    private lateinit var fenText: TextView
    private lateinit var screenshotPreview: ImageView
    private var selectedPiece: Char = 'P'

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(247, 244, 237)
        window.navigationBarColor = Color.rgb(247, 244, 237)
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        setContentView(buildContent())
        refreshFen()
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
        content.addView(label("截图仅在本机打开；自动棋盘/棋子识别尚未实现，请在棋盘上手动校正。", 13f, false))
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
        content.addView(label("MultiPV 默认 3；Pikafish / NNUE 引擎未集成，当前不会产生候选着法或引擎评分。", 14f, false))
        content.addView(button("显示分析悬浮窗").apply {
            setOnClickListener { showOverlay() }
        }, matchWrap())
        content.addView(label("悬浮窗权限仅用于显示本应用分析面板。自动落子未实现且默认关闭，不会模拟触控。", 13f, false))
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

    @Deprecated("Uses the platform document picker to avoid requesting broad storage access.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_SCREENSHOT && resultCode == RESULT_OK) {
            val uri: Uri = data?.data ?: return
            screenshotPreview.setImageURI(uri)
            screenshotPreview.visibility = View.VISIBLE
            Toast.makeText(this, "截图已载入本地预览；识别需手动校正。", Toast.LENGTH_LONG).show()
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
    }
}
