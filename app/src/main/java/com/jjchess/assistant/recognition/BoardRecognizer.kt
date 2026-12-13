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

data class RecognitionResult(val position: BoardPosition, val boardRect: Rect, val detectedPieces: Int)

object BoardRecognizer {
    fun recognize(bitmap: Bitmap): RecognitionResult {
        val boardRect = locateBoard(bitmap)
        val position = BoardPosition()
        val cellWidth = boardRect.width() / (BoardPosition.FILES - 1).toFloat()
        val cellHeight = boardRect.height() / (BoardPosition.RANKS - 1).toFloat()
        var recognized = 0
        for (rank in 0 until BoardPosition.RANKS) {
            for (file in 0 until BoardPosition.FILES) {
                val x = boardRect.left + file * cellWidth
                val y = boardRect.top + rank * cellHeight
                val radius = (minOf(cellWidth, cellHeight) * 0.36f).roundToInt().coerceAtLeast(8)
                val crop = safeCrop(bitmap, x.roundToInt(), y.roundToInt(), radius)
                try {
                    val side = detectSide(crop)
                    if (side == null) continue
                    val piece = classifyPiece(crop, side)
                    position.place(rank, file, piece)
                    recognized++
                } finally {
                    crop.recycle()
                }
            }
        }
        position.setRedToMove(true)
        return RecognitionResult(position, boardRect, recognized)
    }

    fun locateBoard(bitmap: Bitmap): Rect {
        val width = bitmap.width
        val height = bitmap.height
        val vertical = edgeProjection(bitmap, vertical = true)
        val horizontal = edgeProjection(bitmap, vertical = false)
        val minDimension = minOf(width, height)
        val minStep = (minDimension * 0.045f).roundToInt().coerceAtLeast(12)
        val maxStep = minOf(
            (minDimension * 0.14f).roundToInt(),
            width / 8,
            height / 9
        ).coerceAtLeast(minStep + 1)
        val stepIncrement = (minDimension / 360f).roundToInt().coerceAtLeast(2)
        var bestXScore = Float.NEGATIVE_INFINITY
        var bestYScore = Float.NEGATIVE_INFINITY
        var bestXStep = 0
        var bestYStep = 0
        var bestLeft = 0
        var bestTop = 0

        for (step in minStep..maxStep step stepIncrement) {
            val centeredLeft = width / 2 - 4 * step
            val xMargin = (width * 0.1f).roundToInt()
            val leftStart = (centeredLeft - xMargin).coerceAtLeast(0)
            val leftEnd = minOf(width - 8 * step, centeredLeft + xMargin)
            val xStride = (step / 10).coerceAtLeast(2)
            var left = leftStart
            while (left <= leftEnd) {
                var score = 0f
                for (file in 0..8) score += localPeak(vertical, left + file * step)
                val normalized = score / 9f
                if (normalized > bestXScore) {
                    bestXScore = normalized
                    bestXStep = step
                    bestLeft = left
                }
                left += xStride
            }

            val topStart = (height * 0.04f).roundToInt()
            val topEnd = minOf(height - 9 * step, (height * 0.68f).roundToInt())
            val yStride = (step / 10).coerceAtLeast(2)
            var top = topStart
            while (top <= topEnd) {
                var score = 0f
                for (rank in 0..9) score += localPeak(horizontal, top + rank * step)
                val normalized = score / 10f
                if (normalized > bestYScore) {
                    bestYScore = normalized
                    bestYStep = step
                    bestTop = top
                }
                top += yStride
            }
        }

        if (bestXStep == 0 || bestYStep == 0) return fallbackBoard(width, height)
        if (abs(bestXStep - bestYStep) > maxOf(bestXStep, bestYStep) * 0.25f) return fallbackBoard(width, height)
        val step = (bestXStep + bestYStep) / 2
        val left = if (bestLeft == 0) width / 2 - 4 * step else bestLeft
        val top = if (bestTop == 0) height / 2 - 4 * step else bestTop
        val rect = Rect(left, top, left + 8 * step, top + 9 * step)
        return if (rect.left >= 0 && rect.top >= 0 && rect.right <= width && rect.bottom <= height) {
            rect
        } else {
            fallbackBoard(width, height)
        }
    }

    private fun fallbackBoard(width: Int, height: Int): Rect {
        val step = minOf(width * 0.105f, height * 0.078f).roundToInt().coerceAtLeast(1)
        val left = (width - step * 8) / 2
        val top = (height - step * 9) / 2
        return Rect(left, top, left + step * 8, top + step * 9)
    }

    private fun edgeProjection(bitmap: Bitmap, vertical: Boolean): IntArray {
        val length = if (vertical) bitmap.width else bitmap.height
        val sampleStart = if (vertical) bitmap.height / 12 else bitmap.width / 12
        val sampleEnd = if (vertical) bitmap.height * 11 / 12 else bitmap.width * 11 / 12
        val projection = IntArray(length)
        for (position in 1 until length - 1) {
            var strength = 0
            var sample = sampleStart
            while (sample < sampleEnd) {
                val before = if (vertical) bitmap.getPixel(position - 1, sample) else bitmap.getPixel(sample, position - 1)
                val after = if (vertical) bitmap.getPixel(position + 1, sample) else bitmap.getPixel(sample, position + 1)
                strength += abs(luminance(before) - luminance(after))
                sample += 2
            }
            projection[position] = strength
        }
        return projection
    }

    private fun localPeak(projection: IntArray, center: Int): Float {
        var peak = 0
        for (offset in -2..2) {
            val index = center + offset
            if (index in projection.indices) peak = maxOf(peak, projection[index])
        }
        return peak.toFloat()
    }

    private fun luminance(color: Int): Int =
        (Color.red(color) * 299 + Color.green(color) * 587 + Color.blue(color) * 114) / 1000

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
        val threshold = (total * 0.035f).roundToInt()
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
        val insetX = crop.width / 4
        val insetY = crop.height / 4
        val inner = Bitmap.createBitmap(
            crop,
            insetX,
            insetY,
            (crop.width - insetX * 2).coerceAtLeast(1),
            (crop.height - insetY * 2).coerceAtLeast(1)
        )
        for (index in letters.indices) {
            val template = renderTemplate(labels[index], red)
            val score = edgeDifference(inner, template)
            template.recycle()
            if (score < bestScore) {
                bestScore = score
                bestIndex = index
            }
        }
        inner.recycle()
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
        val gx = luminance(bitmap.getPixel(x + 1, y)) - luminance(bitmap.getPixel(x - 1, y))
        val gy = luminance(bitmap.getPixel(x, y + 1)) - luminance(bitmap.getPixel(x, y - 1))
        return abs(gx) + abs(gy)
    }
}
