package com.parallelc.micts.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import com.parallelc.micts.config.BubbleIcon
import kotlin.math.min

/**
 * The floating button. Drawn in code so the fork carries no bitmap assets: a disc in the colour
 * and opacity the user picked, with the chosen glyph on it.
 */
class BubbleView(context: Context) : View(context) {

    var fillColor: Int = Color.WHITE
        set(value) {
            field = value
            invalidate()
        }

    var opacityPercent: Int = 100
        set(value) {
            field = value
            invalidate()
        }

    var icon: BubbleIcon = BubbleIcon.Search
        set(value) {
            field = value
            invalidate()
        }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val glyphFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val pressedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(64, 0, 0, 0)
    }
    private val box = RectF()

    init {
        isClickable = true
        isFocusable = false
    }

    private fun alphaOf(): Int = opacityPercent.coerceIn(5, 100) * 255 / 100

    private fun inkColor(): Int {
        val color = fillColor
        val luminance = (0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)) / 255.0
        return if (luminance > 0.62) Color.parseColor("#202124") else Color.WHITE
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val width = width.toFloat()
        val height = height.toFloat()
        if (width <= 0f || height <= 0f) return
        val centerX = width / 2f
        val centerY = height / 2f
        val radius = min(width, height) / 2f - resources.displayMetrics.density
        val density = resources.displayMetrics.density

        fillPaint.color = fillColor
        fillPaint.alpha = alphaOf()
        canvas.drawCircle(centerX, centerY, radius, fillPaint)

        val ink = inkColor()
        glyphPaint.color = ink
        glyphPaint.strokeWidth = 2.1f * density
        glyphFillPaint.color = ink

        val glyph = radius * 0.5f
        when (icon) {
            BubbleIcon.Search -> drawMagnifier(canvas, centerX, centerY, glyph)
            BubbleIcon.Lens -> drawLens(canvas, centerX, centerY, glyph)
            BubbleIcon.Text -> drawTextGlyph(canvas, centerX, centerY, glyph)
            BubbleIcon.Qr -> drawQr(canvas, centerX, centerY, glyph)
            BubbleIcon.Dot -> canvas.drawCircle(centerX, centerY, glyph * 0.42f, glyphFillPaint)
        }

        if (isPressed) canvas.drawCircle(centerX, centerY, radius, pressedPaint)
    }

    private fun drawMagnifier(canvas: Canvas, centerX: Float, centerY: Float, size: Float) {
        glyphPaint.style = Paint.Style.STROKE
        val lensRadius = size * 0.62f
        val lensX = centerX - size * 0.16f
        val lensY = centerY - size * 0.16f
        canvas.drawCircle(lensX, lensY, lensRadius, glyphPaint)
        canvas.drawLine(
            lensX + lensRadius * 0.7f,
            lensY + lensRadius * 0.7f,
            centerX + size * 0.9f,
            centerY + size * 0.9f,
            glyphPaint,
        )
    }

    private fun drawLens(canvas: Canvas, centerX: Float, centerY: Float, size: Float) {
        glyphPaint.style = Paint.Style.STROKE
        box.set(centerX - size * 0.8f, centerY - size * 0.8f, centerX + size * 0.8f, centerY + size * 0.8f)
        canvas.drawRoundRect(box, size * 0.35f, size * 0.35f, glyphPaint)
        canvas.drawCircle(centerX - size * 0.3f, centerY - size * 0.3f, size * 0.16f, glyphFillPaint)
        canvas.drawLine(
            centerX + size * 0.1f,
            centerY + size * 0.15f,
            centerX + size * 0.55f,
            centerY + size * 0.55f,
            glyphPaint,
        )
    }

    private fun drawTextGlyph(canvas: Canvas, centerX: Float, centerY: Float, size: Float) {
        glyphPaint.style = Paint.Style.STROKE
        canvas.drawLine(centerX - size * 0.75f, centerY - size * 0.6f, centerX + size * 0.75f, centerY - size * 0.6f, glyphPaint)
        canvas.drawLine(centerX, centerY - size * 0.6f, centerX, centerY + size * 0.8f, glyphPaint)
    }

    private fun drawQr(canvas: Canvas, centerX: Float, centerY: Float, size: Float) {
        glyphPaint.style = Paint.Style.STROKE
        val side = size * 0.55f
        val offset = size * 0.72f
        val corners = listOf(
            Pair(-offset, -offset),
            Pair(offset, -offset),
            Pair(-offset, offset),
        )
        corners.forEach { (dx, dy) ->
            box.set(
                centerX + dx - side / 2f,
                centerY + dy - side / 2f,
                centerX + dx + side / 2f,
                centerY + dy + side / 2f,
            )
            canvas.drawRoundRect(box, size * 0.1f, size * 0.1f, glyphPaint)
        }
        canvas.drawRect(
            centerX + offset - side * 0.22f,
            centerY + offset - side * 0.22f,
            centerX + offset + side * 0.22f,
            centerY + offset + side * 0.22f,
            glyphFillPaint,
        )
    }
}
