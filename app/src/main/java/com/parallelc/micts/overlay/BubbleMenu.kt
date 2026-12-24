package com.parallelc.micts.overlay

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.parallelc.micts.R
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The little menu a long press on the bubble opens: copy the text on the screen, translate it,
 * read a QR code, search, or hide the bubble. Its own overlay window, so it works over any app.
 */
class BubbleMenu(
    private val context: Context,
    private val items: List<Item>,
) {

    data class Item(val labelRes: Int, val action: () -> Unit)

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var root: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var dismissed = false

    fun isShowing(): Boolean = root != null

    private fun night(): Boolean {
        val mode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return mode == Configuration.UI_MODE_NIGHT_YES
    }

    fun show(anchorX: Int, anchorY: Int, anchorSize: Int, anchorOnRight: Boolean) {
        if (root != null) return
        val density = context.resources.displayMetrics.density
        val panelColor = if (night()) Color.parseColor("#F2303134") else Color.parseColor("#F2FFFFFF")
        val textColor = if (night()) Color.parseColor("#E8EAED") else Color.parseColor("#202124")

        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, (6 * density).roundToInt(), 0, (6 * density).roundToInt())
            setBackground(
                GradientDrawable().apply {
                    cornerRadius = 16 * density
                    setColor(panelColor)
                },
            )
            elevation = 12 * density
        }

        items.forEach { item ->
            val row = TextView(context).apply {
                text = context.getString(item.labelRes)
                setTextColor(textColor)
                textSize = 15f
                setPadding((18 * density).roundToInt(), (12 * density).roundToInt(), (22 * density).roundToInt(), (12 * density).roundToInt())
                isClickable = true
                setOnClickListener {
                    dismiss()
                    item.action()
                }
            }
            column.addView(row)
        }

        column.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                dismiss()
                true
            } else {
                false
            }
        }

        column.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        val menuWidth = column.measuredWidth
        val menuHeight = column.measuredHeight

        val metrics = context.resources.displayMetrics
        val margin = (8 * density).roundToInt()
        var x = if (anchorOnRight) anchorX - menuWidth + anchorSize else anchorX
        var y = anchorY + anchorSize + margin
        if (y + menuHeight > metrics.heightPixels - margin) {
            y = max(margin, anchorY - menuHeight - margin)
        }
        x = min(max(x, margin), max(margin, metrics.widthPixels - menuWidth - margin))

        val layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            android.graphics.PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            this.x = x
            this.y = y
        }

        val added = runCatching {
            windowManager.addView(column, layoutParams)
            true
        }.getOrDefault(false)
        if (!added) {
            android.widget.Toast.makeText(context, context.getString(R.string.action_failed), android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        root = column
        params = layoutParams
    }

    fun dismiss() {
        if (dismissed) return
        dismissed = true
        val view = root ?: return
        root = null
        params = null
        runCatching { windowManager.removeView(view) }
    }
}
