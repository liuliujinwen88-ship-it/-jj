package com.jjchess.assistant.recognition

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import com.jjchess.assistant.BoardPosition
import kotlin.math.abs
import kotlin.math.roundToInt

data class RecognitionResult(val position: BoardPosition, val boardRect: Rect, val confidence: Float)

object BoardRecognizer {
    fun recognize(bitmap: Bitmap): RecognitionResult {
        val boardRect = locateBoard(bitmap)
        val position = BoardPosition()
        val cellWidth = boardRect.width() / (BoardPosition.FILES - 1).toFloat()
        val cellHeight = boardRect.height() / (BoardPosition.RANKS - 1).toFloat()
        var recognized = 0
        var checked = 0
        for (rank in 0 until BoardPosition.RANKS) {
            for (file in 0 until BoardPosition.FILES) {
                val x = boardRect.left + file * cellWidth
                val y = boardRect.top + rank * cellHeight
                val radius = (minOf(cellWidth, cellHeight) * 0.36f).roundToInt().coerceAtLeast(8)
                val crop = safeCrop(bitmap, x.roundToInt(), y.roundToInt(), radius)
                val side = detectSide(crop)
                checked++
                if (side == null) continue
                val piece = classifyPiece(crop, side)
                position.place(rank, file, piece)
                recognized++
            }
        }
        position.setRedToMove(true)
        val confidence = recognized.toFloat() / checked.coerceAtLeast(1)
        return RecognitionResult(position, boardRect, confidence)
    }

    fun locateBoard(bitmap: Bitmap): Rect {
        val width = bitmap.width
        val height = bitmap.height
        val boardWidth = (width * 0.88f).roundToInt().coerceAtMost(height)
        val left = ((width - boardWidth) / 2f).roundToInt().coerceAtLeast(0)
        val boardHeight = (boardWidth * 10f / 9f).roundToInt().coerceAtMost(height)
        val top = ((height - boardHeight) / 2f).roundToInt().coerceAtLeast(0)
        return Rect(left, top, (left + boardWidth).coerceAtMost(width), (top + boardHeight).coerceAtMost(height))
    }

    private fun safeCrop(bitmap: Bitmap, cx: Int, cy: Int, radius: Int): Bitmap {
        val left = (cx - radius).coerceIn(0, bitmap.width - 1)
        val top = (cy - radius).coerceIn(0, bitmap.height - 1)
        val right = (cx + radius).coerceIn(left + 1, bitmap.width)
        val bottom = (cy + radius).coerceIn(top + 1, bitmap.height)
        return Bitmap.createBitmap(bitmap, left, top, right - left, bottom - top)
    }

    private fun detectSide(crop: Bitmap): Boolean? {
        var red = 0
        var black = 0
        var total = 0
        for (x in 0 until crop.width) {
            for (y in 0 until crop.height) {
                val pixel = crop.getPixel(x, y)
                val r = Color.red(pixel)
                val g = Color.green(pixel)
                val b = Color.blue(pixel)
                if (r > 120 && r > g * 1.25 && r > b * 1.25) red++
                if (r < 100 && g < 100 && b < 100) black++
                total++
            }
        }
        val threshold = (total * 0.06f).roundToInt()
        return if (red > threshold) true else if (black > threshold) false else null
    }

    private fun classifyPiece(crop: Bitmap, red: Boolean): Char {
        val redLetters = charArrayOf('K', 'A', 'B', 'N', 'R', 'C', 'P')
        val blackLetters = charArrayOf('k', 'a', 'b', 'n', 'r', 'c', 'p')
        val letters = if (red) redLetters else blackLetters
        val labels = if (red)
            listOf("帥", "仕", "相", "馬", "車", "炮", "兵")
        else
            listOf("將", "士", "象", "馬", "車", "炮", "卒")
        var bestIndex = 0
        var bestScore = Float.MAX_VALUE
        for (index in letters.indices) {
            val template = renderTemplate(labels[index], red)
            val score = edgeDifference(crop, template)
            template.recycle()
            if (score < bestScore) {
                bestScore = score
                bestIndex = index
            }
        }
        return letters[bestIndex]
    }

    private fun renderTemplate(label: String, red: Boolean): Bitmap {
        val size = 64
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = 42f
            typeface = Typeface.DEFAULT_BOLD
            color = if (red) Color.rgb(181, 44, 37) else Color.rgb(37, 37, 37)
        }
        val bounds = android.graphics.Rect()
        paint.getTextBounds(label, 0, label.length, bounds)
        canvas.drawText(label, size / 2f, size / 2f - (bounds.top + bounds.bottom) / 2f, paint)
        return bitmap
    }

    private fun edgeDifference(crop: Bitmap, template: Bitmap): Float {
        val scaled = Bitmap.createScaledBitmap(crop, 64, 64, true)
        var sum = 0
        var count = 0
        for (x in 1 until 63) {
            for (y in 1 until 63) {
                val src = edgeGray(scaled, x, y)
                val dst = edgeGray(template, x, y)
                sum += abs(src - dst)
                count++
            }
        }
        scaled.recycle()
        return sum.toFloat() / count.coerceAtLeast(1)
    }

    private fun edgeGray(bitmap: Bitmap, x: Int, y: Int): Int {
        fun gray(px: Int): Int =
            (Color.red(px) * 299 + Color.green(px) * 587 + Color.blue(px) * 114) / 1000
        val gx = gray(bitmap.getPixel(x + 1, y)) - gray(bitmap.getPixel(x - 1, y))
        val gy = gray(bitmap.getPixel(x, y + 1)) - gray(bitmap.getPixel(x, y - 1))
        return abs(gx) + abs(gy)
    }
}
