package com.parallelc.micts.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.parallelc.micts.R
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Freezes the screen behind a full-screen overlay and lets the user drag the area to read.
 */
class SelectionOverlay(
    private val context: Context,
    private val bitmap: Bitmap,
    private val mode: String,
    private val onCancel: () -> Unit,
    private val onSelected: (Rect) -> Unit,
) {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var root: FrameLayout? = null

    fun show() {
        if (root != null) return
        val density = context.resources.displayMetrics.density
        val frame = FrameLayout(context)

        val image = ImageView(context).apply {
            setImageBitmap(bitmap)
            scaleType = ImageView.ScaleType.FIT_XY
        }
        frame.addView(
            image,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )

        val view = SelectionView(context)
        frame.addView(
            view,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )

        val hint = TextView(context).apply {
            text = context.getString(R.string.ocr_hint)
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding((14 * density).roundToInt(), (8 * density).roundToInt(), (14 * density).roundToInt(), (8 * density).roundToInt())
            setBackground(
                GradientDrawable().apply {
                    cornerRadius = 12 * density
                    setColor(Color.parseColor("#B3000000"))
                },
            )
        }
        frame.addView(
            hint,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.CENTER_HORIZONTAL,
            ).apply { topMargin = (30 * density).roundToInt() },
        )

        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding((12 * density).roundToInt(), (10 * density).roundToInt(), (12 * density).roundToInt(), (10 * density).roundToInt())
            setBackground(GradientDrawable().apply { setColor(Color.parseColor("#E6000000")) })
        }

        val cancel = actionButton(context.getString(R.string.ocr_cancel)) {
            dismiss()
            onCancel()
        }
        val confirm = actionButton(context.getString(confirmLabel())) {
            val rect = view.selectionInBitmap(bitmap)
            dismiss()
            onSelected(rect)
        }
        bar.addView(cancel, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(confirm, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        frame.addView(
            bar,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM,
            ),
        )

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }

        val added = runCatching {
            windowManager.addView(frame, params)
            true
        }.getOrDefault(false)
        if (!added) {
            onCancel()
            return
        }
        root = frame
    }

    private fun confirmLabel(): Int = when (mode) {
        OcrService.MODE_QR -> R.string.ocr_read_code
        OcrService.MODE_TRANSLATE -> R.string.action_translate
        else -> R.string.ocr_copy
    }

    private fun actionButton(label: String, onClick: () -> Unit): TextView {
        val density = context.resources.displayMetrics.density
        return TextView(context).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(0, (10 * density).roundToInt(), 0, (10 * density).roundToInt())
            isClickable = true
            setOnClickListener { onClick() }
        }
    }

    fun dismiss() {
        val view = root ?: return
        root = null
        runCatching { windowManager.removeView(view) }
    }
}

/** Draws the frozen screen dimmed outside the selection and lets the user move or resize it. */
private class SelectionView(context: Context) : View(context) {

    val selection = RectF()
    private val density = context.resources.displayMetrics.density
    private val dimPaint = Paint().apply { color = Color.parseColor("#AA000000") }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#1A73E8")
        strokeWidth = 2f * density
    }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1A73E8") }
    private val handleRadius = 7f * density
    private val minSize = 48f * density

    private var corner = -1
    private var moving = false
    private var lastX = 0f
    private var lastY = 0f

    init {
        setBackgroundColor(Color.TRANSPARENT)
        isClickable = true
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (selection.isEmpty) {
            selection.set(w * 0.08f, h * 0.36f, w * 0.92f, h * 0.62f)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val width = width.toFloat()
        val height = height.toFloat()
        canvas.drawRect(0f, 0f, width, selection.top, dimPaint)
        canvas.drawRect(0f, selection.bottom, width, height, dimPaint)
        canvas.drawRect(0f, selection.top, selection.left, selection.bottom, dimPaint)
        canvas.drawRect(selection.right, selection.top, width, selection.bottom, dimPaint)
        canvas.drawRect(selection, borderPaint)
        canvas.drawCircle(selection.left, selection.top, handleRadius, handlePaint)
        canvas.drawCircle(selection.right, selection.top, handleRadius, handlePaint)
        canvas.drawCircle(selection.left, selection.bottom, handleRadius, handlePaint)
        canvas.drawCircle(selection.right, selection.bottom, handleRadius, handlePaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.x
                lastY = event.y
                corner = nearestCorner(event.x, event.y)
                moving = corner < 0 && selection.contains(event.x, event.y)
                if (!moving && corner < 0) {
                    selection.set(event.x, event.y, event.x + minSize, event.y + minSize)
                    corner = 3
                    clampInside()
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - lastX
                val dy = event.y - lastY
                lastX = event.x
                lastY = event.y
                if (moving) {
                    selection.offset(dx, dy)
                    clampInside()
                } else if (corner >= 0) {
                    resize(dx, dy)
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                corner = -1
                moving = false
                return true
            }
        }
        return true
    }

    private fun nearestCorner(x: Float, y: Float): Int {
        val reach = handleRadius * 3.2f
        val corners = listOf(
            Pair(selection.left, selection.top),
            Pair(selection.right, selection.top),
            Pair(selection.left, selection.bottom),
            Pair(selection.right, selection.bottom),
        )
        corners.forEachIndexed { index, cornerPoint ->
            if (abs(x - cornerPoint.first) <= reach && abs(y - cornerPoint.second) <= reach) return index
        }
        return -1
    }

    private fun resize(dx: Float, dy: Float) {
        when (corner) {
            0 -> selection.set(
                min(selection.left + dx, selection.right - minSize),
                min(selection.top + dy, selection.bottom - minSize),
                selection.right,
                selection.bottom,
            )
            1 -> selection.set(
                selection.left,
                min(selection.top + dy, selection.bottom - minSize),
                max(selection.right + dx, selection.left + minSize),
                selection.bottom,
            )
            2 -> selection.set(
                min(selection.left + dx, selection.right - minSize),
                selection.top,
                selection.right,
                max(selection.bottom + dy, selection.top + minSize),
            )
            else -> selection.set(
                selection.left,
                selection.top,
                max(selection.right + dx, selection.left + minSize),
                max(selection.bottom + dy, selection.top + minSize),
            )
        }
        clampInside()
    }

    private fun clampInside() {
        val width = width.toFloat()
        val height = height.toFloat()
        if (selection.left < 0f) selection.offset(-selection.left, 0f)
        if (selection.top < 0f) selection.offset(0f, -selection.top)
        if (selection.right > width) selection.offset(width - selection.right, 0f)
        if (selection.bottom > height) selection.offset(0f, height - selection.bottom)
    }

    /** The selection in the coordinates of the captured screen bitmap. */
    fun selectionInBitmap(bitmap: Bitmap): Rect {
        val scaleX = bitmap.width.toFloat() / max(1, width)
        val scaleY = bitmap.height.toFloat() / max(1, height)
        val left = (selection.left * scaleX).roundToInt().coerceIn(0, bitmap.width - 1)
        val top = (selection.top * scaleY).roundToInt().coerceIn(0, bitmap.height - 1)
        val right = (selection.right * scaleX).roundToInt().coerceIn(left + 1, bitmap.width)
        val bottom = (selection.bottom * scaleY).roundToInt().coerceIn(top + 1, bitmap.height)
        return Rect(left, top, right, bottom)
    }
}
