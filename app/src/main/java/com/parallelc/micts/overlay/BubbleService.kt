package com.parallelc.micts.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.PixelFormat
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import com.parallelc.micts.R
import com.parallelc.micts.config.AppConfig
import com.parallelc.micts.trigger.TriggerEngine
import com.parallelc.micts.trigger.TriggerResult
import com.parallelc.micts.ui.activity.DiagnosticsActivity
import com.parallelc.micts.ui.activity.SettingsActivity
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Keeps a small draggable button on screen (an overlay window) and triggers Circle to Search on
 * a tap. A foreground service so Android keeps it alive; the ongoing notification carries the
 * hide action.
 */
class BubbleService : Service() {

    companion object {
        const val ACTION_SHOW = "com.parallelc.micts.bubble.SHOW"
        const val ACTION_HIDE = "com.parallelc.micts.bubble.HIDE"
        const val ACTION_TOGGLE = "com.parallelc.micts.bubble.TOGGLE"

        const val PREFS = "bubble_state"
        const val KEY_ENABLED = "bubble_enabled"
        const val KEY_X = "bubble_x"
        const val KEY_Y = "bubble_y"

        private const val CHANNEL_ID = "bubble"
        private const val NOTIFICATION_ID = 4711
        private const val LONG_PRESS_MS = 550L

        fun start(context: Context) {
            val intent = Intent(context, BubbleService::class.java).setAction(ACTION_SHOW)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun stop(context: Context) {
            context.startService(Intent(context, BubbleService::class.java).setAction(ACTION_HIDE))
        }

        fun isEnabled(context: Context): Boolean =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, false)

        fun setEnabled(context: Context, enabled: Boolean) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_ENABLED, enabled).apply()
        }
    }

    private lateinit var windowManager: WindowManager
    private lateinit var prefs: SharedPreferences
    private var bubbleView: View? = null
    private var params: WindowManager.LayoutParams? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        startForeground(NOTIFICATION_ID, buildNotification(null))
        showBubble()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_HIDE -> {
                hideBubble(showToast = true)
                return START_NOT_STICKY
            }
            ACTION_TOGGLE -> {
                if (bubbleView != null) {
                    hideBubble(showToast = true)
                    return START_NOT_STICKY
                }
                setEnabled(this, true)
            }
            ACTION_SHOW -> setEnabled(this, true)
        }
        if (bubbleView == null && isEnabled(this)) showBubble()
        return START_STICKY
    }

    override fun onDestroy() {
        removeBubbleView()
        super.onDestroy()
    }

    private fun showBubble() {
        if (bubbleView != null) return
        if (!android.provider.Settings.canDrawOverlays(this)) {
            setEnabled(this, false)
            Toast.makeText(this, getString(R.string.bubble_permission_needed), Toast.LENGTH_LONG).show()
            stopSelf()
            return
        }
        val density = resources.displayMetrics.density
        val size = (56 * density).roundToInt()
        val metrics = resources.displayMetrics
        val maxX = max(0, metrics.widthPixels - size)
        val maxY = max(0, metrics.heightPixels - size)

        val view = BubbleView(this)
        val layoutParams = WindowManager.LayoutParams(
            size,
            size,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.getInt(KEY_X, maxX - (8 * density).roundToInt()).coerceIn(0, maxX)
            y = prefs.getInt(KEY_Y, (metrics.heightPixels / 3)).coerceIn(0, maxY)
        }
        view.setOnTouchListener(TouchListener(maxX, maxY))
        runCatching {
            windowManager.addView(view, layoutParams)
            bubbleView = view
            params = layoutParams
        }.onFailure {
            setEnabled(this, false)
            Toast.makeText(this, getString(R.string.bubble_permission_needed), Toast.LENGTH_LONG).show()
            stopSelf()
        }
    }

    private fun removeBubbleView() {
        val view = bubbleView ?: return
        runCatching { windowManager.removeView(view) }
        bubbleView = null
        params = null
    }

    private fun hideBubble(showToast: Boolean) {
        removeBubbleView()
        setEnabled(this, false)
        if (showToast) {
            Toast.makeText(this, getString(R.string.bubble_hidden), Toast.LENGTH_LONG).show()
        }
        stopForeground(true)
        stopSelf()
    }

    private fun trigger() {
        val appConfig = getSharedPreferences(AppConfig.CONFIG_NAME, MODE_PRIVATE)
        val vibrate = appConfig.getBoolean(
            AppConfig.KEY_VIBRATE,
            AppConfig.DEFAULT_CONFIG[AppConfig.KEY_VIBRATE] as Boolean,
        )
        Thread {
            val result = TriggerEngine.trigger(applicationContext, vibrate)
            if (result is TriggerResult.Failure) {
                val message = getString(TriggerEngine.messageRes(result.reason))
                updateNotification(message)
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()
                }
            } else {
                updateNotification(null)
            }
        }.start()
    }

    private fun updateNotification(failureText: String?) {
        runCatching {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.notify(NOTIFICATION_ID, buildNotification(failureText))
        }
    }

    private fun buildNotification(failureText: String?): Notification {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.bubble_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.bubble_channel_description)
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
        val hideIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, BubbleService::class.java).setAction(ACTION_HIDE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val diagnosticsIntent = PendingIntent.getActivity(
            this,
            2,
            Intent(this, DiagnosticsActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val settingsIntent = PendingIntent.getActivity(
            this,
            3,
            Intent(this, SettingsActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val icon = Icon.createWithResource(this, R.drawable.ic_bubble_notification)
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_bubble_notification)
            .setContentTitle(getString(R.string.bubble_notification_title))
            .setContentText(failureText ?: getString(R.string.bubble_notification_text))
            .setOngoing(true)
            .setShowWhen(false)
            .setContentIntent(settingsIntent)
            .addAction(Notification.Action.Builder(icon, getString(R.string.bubble_notification_diagnostics), diagnosticsIntent).build())
            .addAction(Notification.Action.Builder(icon, getString(R.string.bubble_notification_hide), hideIntent).build())
            .build()
    }

    private inner class TouchListener(
        private val maxX: Int,
        private val maxY: Int,
    ) : View.OnTouchListener {

        private var startX = 0
        private var startY = 0
        private var downRawX = 0f
        private var downRawY = 0f
        private var dragging = false
        private var downAt = 0L
        private val touchSlop = (8 * resources.displayMetrics.density).roundToInt()

        override fun onTouch(view: View, event: MotionEvent): Boolean {
            val layoutParams = params ?: return false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = layoutParams.x
                    startY = layoutParams.y
                    downRawX = event.rawX
                    downRawY = event.rawY
                    dragging = false
                    downAt = SystemClock.uptimeMillis()
                    view.isPressed = true
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).roundToInt()
                    val dy = (event.rawY - downRawY).roundToInt()
                    if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) dragging = true
                    if (dragging) {
                        layoutParams.x = min(max(startX + dx, 0), maxX)
                        layoutParams.y = min(max(startY + dy, 0), maxY)
                        runCatching { windowManager.updateViewLayout(view, layoutParams) }
                    }
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    view.isPressed = false
                    val held = SystemClock.uptimeMillis() - downAt
                    if (dragging) {
                        prefs.edit()
                            .putInt(KEY_X, layoutParams.x)
                            .putInt(KEY_Y, layoutParams.y)
                            .apply()
                    } else if (held >= LONG_PRESS_MS) {
                        view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                        hideBubble(showToast = true)
                    } else {
                        view.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                        trigger()
                    }
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    view.isPressed = false
                    return true
                }
            }
            return false
        }
    }
}
