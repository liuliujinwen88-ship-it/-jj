package com.jjchess.assistant

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View

class BoardView(context: Context, private val position: BoardPosition) : View(context) {
    var playMode = true
        set(value) {
            field = value
            selectedSquare = null
            invalidate()
        }
    var selectedPiece: Char = 'P'
        set(value) {
            field = value
            invalidate()
        }
    var onPositionChanged: (() -> Unit)? = null
    var onSquareEdited: ((captured: Boolean) -> Unit)? = null
    var onIllegalMove: (() -> Unit)? = null
    private var selectedSquare: Pair<Int, Int>? = null

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xff60452f.toInt()
        strokeWidth = dp(1.5f)
        style = Paint.Style.STROKE
    }
    private val piecePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xfff5dfb6.toInt()
        style = Paint.Style.FILL
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }
    private val selectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xff26764a.toInt()
        strokeWidth = dp(3f)
        style = Paint.Style.STROKE
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cell = minOf(width / (BoardPosition.FILES + 0.3f), height / (BoardPosition.RANKS + 0.3f))
        val left = (width - cell * (BoardPosition.FILES - 1)) / 2f
        val top = (height - cell * (BoardPosition.RANKS - 1)) / 2f
        val right = left + cell * (BoardPosition.FILES - 1)
        val bottom = top + cell * (BoardPosition.RANKS - 1)

        for (rank in 0 until BoardPosition.RANKS) {
            val y = top + rank * cell
            canvas.drawLine(left, y, right, y, linePaint)
        }
        for (file in 0 until BoardPosition.FILES) {
            val x = left + file * cell
            if (file == 0 || file == BoardPosition.FILES - 1) {
                canvas.drawLine(x, top, x, bottom, linePaint)
            } else {
                canvas.drawLine(x, top, x, top + cell * 4, linePaint)
                canvas.drawLine(x, top + cell * 5, x, bottom, linePaint)
            }
        }
        drawPalace(canvas, left, top, cell, 0)
        drawPalace(canvas, left, top, cell, 7)
        textPaint.textSize = cell * 0.32f
        for (rank in 0 until BoardPosition.RANKS) {
            for (file in 0 until BoardPosition.FILES) {
                val piece = position.pieceAt(rank, file)
                if (piece == BoardPosition.EMPTY) continue
                val x = left + file * cell
                val y = top + rank * cell
                if (selectedSquare == rank to file) {
                    canvas.drawCircle(x, y, cell * 0.46f, selectionPaint)
                }
                canvas.drawCircle(x, y, cell * 0.39f, piecePaint)
                textPaint.color = if (piece.isUpperCase()) 0xffb52c25.toInt() else 0xff252525.toInt()
                canvas.drawText(pieceLabel(piece), x, y - (textPaint.ascent() + textPaint.descent()) / 2f, textPaint)
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action != MotionEvent.ACTION_UP) return true
        val cell = minOf(width / (BoardPosition.FILES + 0.3f), height / (BoardPosition.RANKS + 0.3f))
        val left = (width - cell * (BoardPosition.FILES - 1)) / 2f
        val top = (height - cell * (BoardPosition.RANKS - 1)) / 2f
        val file = ((event.x - left) / cell).toInt()
        val rank = ((event.y - top) / cell).toInt()
        if (rank in 0 until BoardPosition.RANKS && file in 0 until BoardPosition.FILES) {
            val centerX = left + file * cell
            val centerY = top + rank * cell
            if (kotlin.math.abs(event.x - centerX) < cell / 2 && kotlin.math.abs(event.y - centerY) < cell / 2) {
                if (playMode) {
                    handleMoveTap(rank, file)
                } else {
                    handleEditTap(rank, file)
                }
            }
        }
        return true
    }

    private fun handleEditTap(rank: Int, file: Int) {
        val currentPiece = position.pieceAt(rank, file)
        val nextPiece = if (currentPiece == selectedPiece) BoardPosition.EMPTY else selectedPiece
        position.place(rank, file, nextPiece)
        invalidate()
        if (nextPiece != BoardPosition.EMPTY) {
            onSquareEdited?.invoke(currentPiece != BoardPosition.EMPTY)
        }
        onPositionChanged?.invoke()
    }

    private fun handleMoveTap(rank: Int, file: Int) {
        val piece = position.pieceAt(rank, file)
        if (selectedSquare == null) {
            if (piece != BoardPosition.EMPTY && belongsToSideToMove(piece)) {
                selectedSquare = rank to file
                invalidate()
            }
            return
        }

        val (fromRank, fromFile) = selectedSquare!!
        if (fromRank == rank && fromFile == file) {
            selectedSquare = null
            invalidate()
            return
        }
        if (piece != BoardPosition.EMPTY && belongsToSideToMove(piece)) {
            selectedSquare = rank to file
            invalidate()
            return
        }

        when (position.movePiece(fromRank, fromFile, rank, file)) {
            MoveResult.ILLEGAL -> onIllegalMove?.invoke()
            MoveResult.MOVED, MoveResult.CAPTURED -> {
                val captured = position.pieceAt(rank, file) != BoardPosition.EMPTY &&
                    piece != BoardPosition.EMPTY
                selectedSquare = null
                invalidate()
                onSquareEdited?.invoke(captured)
                onPositionChanged?.invoke()
            }
        }
    }

    private fun belongsToSideToMove(piece: Char): Boolean =
        piece != BoardPosition.EMPTY && piece.isUpperCase() == position.redToMove

    private fun drawPalace(canvas: Canvas, left: Float, top: Float, cell: Float, firstRank: Int) {
        canvas.drawLine(left + 3 * cell, top + firstRank * cell, left + 5 * cell, top + (firstRank + 2) * cell, linePaint)
        canvas.drawLine(left + 5 * cell, top + firstRank * cell, left + 3 * cell, top + (firstRank + 2) * cell, linePaint)
    }

    private fun pieceLabel(piece: Char): String = when (piece.lowercaseChar()) {
        'k' -> if (piece.isUpperCase()) "帥" else "將"
        'a' -> if (piece.isUpperCase()) "仕" else "士"
        'b' -> if (piece.isUpperCase()) "相" else "象"
        'n' -> "馬"
        'r' -> "車"
        'c' -> "炮"
        'p' -> "兵"
        else -> ""
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density
}
