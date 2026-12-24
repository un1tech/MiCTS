package com.parallelc.micts.overlay

import android.animation.ValueAnimator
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
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import com.parallelc.micts.R
import com.parallelc.micts.action.Actions
import com.parallelc.micts.config.AppConfig
import com.parallelc.micts.config.BubbleConfig
import com.parallelc.micts.config.DoubleTapAction
import com.parallelc.micts.ocr.OcrActivity
import com.parallelc.micts.ocr.OcrService
import com.parallelc.micts.trigger.TriggerEngine
import com.parallelc.micts.trigger.TriggerResult
import com.parallelc.micts.ui.activity.DiagnosticsActivity
import com.parallelc.micts.ui.activity.SettingsActivity
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Keeps the floating button on screen: a foreground service with an overlay window. One tap
 * triggers Circle to Search, a long press opens the menu, a double tap does what the user chose,
 * and the bubble hides itself inside the apps they listed.
 */
class BubbleService : Service() {

    companion object {
        const val ACTION_SHOW = "com.parallelc.micts.bubble.SHOW"
        const val ACTION_HIDE = "com.parallelc.micts.bubble.HIDE"
        const val ACTION_TOGGLE = "com.parallelc.micts.bubble.TOGGLE"
        const val ACTION_REFRESH = "com.parallelc.micts.bubble.REFRESH"

        const val PREFS = "bubble_state"
        const val KEY_ENABLED = "bubble_enabled"
        const val KEY_X = "bubble_x"
        const val KEY_Y = "bubble_y"

        private const val CHANNEL_ID = "bubble"
        private const val NOTIFICATION_ID = 4711
        private const val LONG_PRESS_MS = 480L
        private const val DOUBLE_TAP_MS = 280L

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
            runCatching {
                context.startService(Intent(context, BubbleService::class.java).setAction(ACTION_HIDE))
            }
        }

        /** Applies a changed size, colour or icon to a bubble that is already on screen. */
        fun refresh(context: Context) {
            if (!isEnabled(context)) return
            runCatching {
                context.startService(Intent(context, BubbleService::class.java).setAction(ACTION_REFRESH))
            }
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
    private var bubbleView: BubbleView? = null
    private var params: WindowManager.LayoutParams? = null
    private var menu: BubbleMenu? = null
    private var watcher: ForegroundAppWatcher? = null
    private var hiddenForApp = false
    private var longPressFired = false

    private val handler = Handler(Looper.getMainLooper())
    private var lastTapAt = 0L

    private val pendingTap = Runnable { trigger() }

    private val longPress = Runnable {
        longPressFired = true
        openMenu()
    }

    private val configListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        applyAppearance()
        startOrStopWatcher()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        startForeground(NOTIFICATION_ID, buildNotification(null))
        BubbleConfig.prefs(this).registerOnSharedPreferenceChangeListener(configListener)
        if (isEnabled(this)) showBubble()
        startOrStopWatcher()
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
            ACTION_REFRESH -> {
                applyAppearance()
                startOrStopWatcher()
            }
        }
        if (!isEnabled(this)) {
            stopForeground(true)
            stopSelf()
            return START_NOT_STICKY
        }
        if (bubbleView == null && !hiddenForApp) showBubble()
        return START_STICKY
    }

    override fun onDestroy() {
        runCatching { BubbleConfig.prefs(this).unregisterOnSharedPreferenceChangeListener(configListener) }
        handler.removeCallbacksAndMessages(null)
        menu?.dismiss()
        menu = null
        watcher?.stop()
        watcher = null
        removeBubbleView()
        super.onDestroy()
    }

    private fun bubbleSizePx(): Int =
        (BubbleConfig.sizeDp(this) * resources.displayMetrics.density).roundToInt()

    private fun showBubble() {
        if (bubbleView != null) return
        if (!android.provider.Settings.canDrawOverlays(this)) {
            setEnabled(this, false)
            Toast.makeText(this, getString(R.string.bubble_permission_needed), Toast.LENGTH_LONG).show()
            stopSelf()
            return
        }
        val size = bubbleSizePx()
        val metrics = resources.displayMetrics
        val maxX = max(0, metrics.widthPixels - size)
        val maxY = max(0, metrics.heightPixels - size)

        val view = BubbleView(this).apply {
            fillColor = BubbleConfig.color(this@BubbleService)
            opacityPercent = BubbleConfig.opacity(this@BubbleService)
            icon = BubbleConfig.icon(this@BubbleService)
        }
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
            x = prefs.getInt(KEY_X, maxX - (8 * resources.displayMetrics.density).roundToInt()).coerceIn(0, maxX)
            y = prefs.getInt(KEY_Y, (metrics.heightPixels / 3)).coerceIn(0, maxY)
        }
        view.setOnTouchListener(TouchListener())
        val added = runCatching {
            windowManager.addView(view, layoutParams)
            true
        }.getOrDefault(false)
        if (!added) {
            setEnabled(this, false)
            Toast.makeText(this, getString(R.string.bubble_permission_needed), Toast.LENGTH_LONG).show()
            stopSelf()
            return
        }
        bubbleView = view
        params = layoutParams
    }

    private fun removeBubbleView() {
        val view = bubbleView ?: return
        bubbleView = null
        params = null
        runCatching { windowManager.removeView(view) }
    }

    private fun applyAppearance() {
        val view = bubbleView ?: return
        val layoutParams = params ?: return
        view.fillColor = BubbleConfig.color(this)
        view.opacityPercent = BubbleConfig.opacity(this)
        view.icon = BubbleConfig.icon(this)
        val size = bubbleSizePx()
        if (layoutParams.width != size || layoutParams.height != size) {
            val metrics = resources.displayMetrics
            layoutParams.width = size
            layoutParams.height = size
            layoutParams.x = layoutParams.x.coerceIn(0, max(0, metrics.widthPixels - size))
            layoutParams.y = layoutParams.y.coerceIn(0, max(0, metrics.heightPixels - size))
            runCatching { windowManager.updateViewLayout(view, layoutParams) }
        }
    }

    private fun hideBubble(showToast: Boolean) {
        menu?.dismiss()
        menu = null
        removeBubbleView()
        setEnabled(this, false)
        if (showToast) {
            Toast.makeText(this, getString(R.string.bubble_hidden), Toast.LENGTH_LONG).show()
        }
        stopForeground(true)
        stopSelf()
    }

    private fun startOrStopWatcher() {
        val hidden = BubbleConfig.hiddenApps(this)
        if (hidden.isEmpty() || !ForegroundAppWatcher.hasUsageAccess(this)) {
            watcher?.stop()
            watcher = null
            if (hiddenForApp) {
                hiddenForApp = false
                if (isEnabled(this)) showBubble()
            }
            return
        }
        if (watcher == null) {
            watcher = ForegroundAppWatcher(this) { pkg -> onForegroundChanged(pkg) }.also { it.start() }
        }
    }

    private fun onForegroundChanged(pkg: String?) {
        val hidden = pkg != null && BubbleConfig.hiddenApps(this).contains(pkg)
        if (hidden == hiddenForApp) return
        hiddenForApp = hidden
        if (hidden) {
            menu?.dismiss()
            menu = null
            removeBubbleView()
        } else if (isEnabled(this)) {
            showBubble()
        }
    }

    private fun hapticFeedback(view: View, constant: Int) {
        if (BubbleConfig.haptic(this)) {
            runCatching { view.performHapticFeedback(constant) }
        }
    }

    private fun openMenu() {
        menu?.dismiss()
        val layoutParams = params ?: return
        val size = layoutParams.width
        val onRight = layoutParams.x + size / 2 > resources.displayMetrics.widthPixels / 2
        val items = listOf(
            BubbleMenu.Item(R.string.action_search) { Actions.searchClipboard(this) },
            BubbleMenu.Item(R.string.action_copy_text) { OcrActivity.start(this, OcrService.MODE_COPY) },
            BubbleMenu.Item(R.string.action_translate) { OcrActivity.start(this, OcrService.MODE_TRANSLATE) },
            BubbleMenu.Item(R.string.action_qr) { OcrActivity.start(this, OcrService.MODE_QR) },
            BubbleMenu.Item(R.string.action_settings) {
                runCatching {
                    startActivity(
                        Intent(this, SettingsActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            },
            BubbleMenu.Item(R.string.action_hide) { hideBubble(showToast = true) },
        )
        val created = BubbleMenu(this, items)
        menu = created
        created.show(layoutParams.x, layoutParams.y, size, onRight)
    }

    private fun handleTap() {
        val doubleAction = BubbleConfig.doubleTap(this)
        if (doubleAction == DoubleTapAction.Off) {
            trigger()
            return
        }
        val now = SystemClock.uptimeMillis()
        if (lastTapAt > 0L && now - lastTapAt <= DOUBLE_TAP_MS) {
            lastTapAt = 0L
            handler.removeCallbacks(pendingTap)
            performAction(doubleAction)
        } else {
            lastTapAt = now
            handler.postDelayed(pendingTap, DOUBLE_TAP_MS)
        }
    }

    private fun performAction(action: DoubleTapAction) {
        when (action) {
            DoubleTapAction.CircleToSearch -> trigger()
            DoubleTapAction.CopyText -> OcrActivity.start(this, OcrService.MODE_COPY)
            DoubleTapAction.Translate -> OcrActivity.start(this, OcrService.MODE_TRANSLATE)
            DoubleTapAction.Qr -> OcrActivity.start(this, OcrService.MODE_QR)
            DoubleTapAction.Off -> trigger()
        }
    }

    private fun trigger() {
        menu?.dismiss()
        menu = null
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
            Intent(this, DiagnosticsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val settingsIntent = PendingIntent.getActivity(
            this,
            3,
            Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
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

    private inner class TouchListener : View.OnTouchListener {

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
                    longPressFired = false
                    downAt = SystemClock.uptimeMillis()
                    view.isPressed = true
                    handler.postDelayed(longPress, LONG_PRESS_MS)
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).roundToInt()
                    val dy = (event.rawY - downRawY).roundToInt()
                    if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragging = true
                        handler.removeCallbacks(longPress)
                    }
                    if (dragging) {
                        val metrics = resources.displayMetrics
                        layoutParams.x = min(max(startX + dx, 0), max(0, metrics.widthPixels - layoutParams.width))
                        layoutParams.y = min(max(startY + dy, 0), max(0, metrics.heightPixels - layoutParams.height))
                        runCatching { windowManager.updateViewLayout(view, layoutParams) }
                    }
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    view.isPressed = false
                    handler.removeCallbacks(longPress)
                    if (longPressFired) {
                        longPressFired = false
                        return true
                    }
                    if (dragging) {
                        savePosition(layoutParams)
                        if (BubbleConfig.snap(this@BubbleService)) snapToEdge(view, layoutParams)
                    } else if (SystemClock.uptimeMillis() - downAt < LONG_PRESS_MS) {
                        hapticFeedback(view, HapticFeedbackConstants.VIRTUAL_KEY)
                        handleTap()
                    }
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    view.isPressed = false
                    handler.removeCallbacks(longPress)
                    return true
                }
            }
            return false
        }
    }

    private fun savePosition(layoutParams: WindowManager.LayoutParams) {
        prefs.edit()
            .putInt(KEY_X, layoutParams.x)
            .putInt(KEY_Y, layoutParams.y)
            .apply()
    }

    /** Slides the bubble to the nearest side of the screen and remembers where it stopped. */
    private fun snapToEdge(view: View, layoutParams: WindowManager.LayoutParams) {
        val metrics = resources.displayMetrics
        val maxX = max(0, metrics.widthPixels - layoutParams.width)
        val target = if (layoutParams.x + layoutParams.width / 2 < metrics.widthPixels / 2) 0 else maxX
        if (target == layoutParams.x) {
            savePosition(layoutParams)
            return
        }
        val from = layoutParams.x
        val animator = ValueAnimator.ofInt(from, target).setDuration(180L)
        animator.addUpdateListener { animation ->
            layoutParams.x = (animation.animatedValue as Int)
            runCatching { windowManager.updateViewLayout(view, layoutParams) }
        }
        animator.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                savePosition(layoutParams)
            }
        })
        animator.start()
    }
}
