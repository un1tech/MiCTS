package com.parallelc.micts.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import kotlin.math.min

/**
 * The floating button: a small translucent disc with a ring and a handle, drawn in code so the
 * fork carries no bitmap assets.
 */
class BubbleView(context: Context) : View(context) {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(235, 255, 255, 255)
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#1A73E8")
    }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#1A73E8")
        strokeCap = Paint.Cap.ROUND
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#1A73E8")
    }
    private val bounds = RectF()

    init {
        isClickable = true
        isFocusable = false
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val cx = w / 2f
        val cy = h / 2f
        val radius = min(w, h) / 2f
        val density = resources.displayMetrics.density

        ringPaint.strokeWidth = 2.5f * density
        handlePaint.strokeWidth = 3f * density

        canvas.drawCircle(cx, cy, radius - 1f * density, fillPaint)
        canvas.drawCircle(cx, cy, radius - 5f * density, ringPaint)

        val dotRadius = 3.5f * density
        canvas.drawCircle(cx - 1.5f * density, cy - 1.5f * density, dotRadius, dotPaint)

        val startX = cx + dotRadius * 0.9f
        val startY = cy + dotRadius * 0.9f
        canvas.drawLine(startX, startY, cx + radius * 0.42f, cy + radius * 0.42f, handlePaint)

        if (isPressed) {
            bounds.set(0f, 0f, w, h)
            canvas.drawCircle(cx, cy, radius - 1f * density, fillPaint.apply { alpha = 90 })
            fillPaint.alpha = 235
        }
    }
}
