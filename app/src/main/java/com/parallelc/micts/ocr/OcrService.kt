package com.parallelc.micts.ocr

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.widget.Toast
import com.parallelc.micts.R
import com.parallelc.micts.action.Actions

/**
 * Takes one picture of the screen with the MediaProjection the user just allowed, shows the area
 * picker, and reads the chosen part on the device: copy the text, translate it, or read a QR code.
 */
class OcrService : Service() {

    companion object {
        const val MODE_COPY = "copy"
        const val MODE_TRANSLATE = "translate"
        const val MODE_QR = "qr"

        private const val EXTRA_RESULT_CODE = "result_code"
        private const val EXTRA_RESULT_DATA = "result_data"
        private const val EXTRA_MODE = "mode"

        private const val CHANNEL_ID = "ocr"
        private const val NOTIFICATION_ID = 4712

        fun start(context: Context, resultCode: Int, data: Intent, mode: String) {
            val intent = Intent(context, OcrService::class.java)
                .putExtra(EXTRA_RESULT_CODE, resultCode)
                .putExtra(EXTRA_RESULT_DATA, data)
                .putExtra(EXTRA_MODE, mode)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }
    }

    private var overlay: SelectionOverlay? = null
    private var mode: String = MODE_COPY
    private var projection: MediaProjection? = null
    private var finished = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startInForeground()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        mode = intent.getStringExtra(EXTRA_MODE) ?: MODE_COPY
        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
        @Suppress("DEPRECATION")
        val data = intent.getParcelableExtra<Intent>(EXTRA_RESULT_DATA)
        if (data == null) {
            finishWithMessage(R.string.ocr_failed)
            return START_NOT_STICKY
        }
        capture(resultCode, data)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        overlay?.dismiss()
        overlay = null
        runCatching { projection?.stop() }
        projection = null
        super.onDestroy()
    }

    private fun startInForeground() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.ocr_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = getString(R.string.ocr_channel_description)
                    setShowBadge(false)
                },
            )
        }
        val notification: Notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_bubble_notification)
            .setContentTitle(getString(R.string.ocr_notification_title))
            .setContentText(getString(R.string.ocr_notification_text))
            .setOngoing(true)
            .setShowWhen(false)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun capture(resultCode: Int, data: Intent) {
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val mediaProjection = runCatching { manager.getMediaProjection(resultCode, data) }.getOrNull()
        if (mediaProjection == null) {
            finishWithMessage(R.string.ocr_failed)
            return
        }
        projection = mediaProjection
        val mainHandler = Handler(Looper.getMainLooper())
        mediaProjection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                // The system took the projection back; nothing to show any more.
            }
        }, mainHandler)

        val metrics = resources.displayMetrics
        val width = metrics.widthPixels.coerceAtLeast(1)
        val height = metrics.heightPixels.coerceAtLeast(1)
        val densityDpi = metrics.densityDpi
        val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        val display = runCatching {
            mediaProjection.createVirtualDisplay(
                "micts-ocr",
                width,
                height,
                densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                mainHandler,
            )
        }.getOrNull()
        if (display == null) {
            runCatching { reader.close() }
            finishWithMessage(R.string.ocr_failed)
            return
        }

        reader.setOnImageAvailableListener({ source ->
            val image = runCatching { source.acquireLatestImage() }.getOrNull()
            source.setOnImageAvailableListener(null, null)
            runCatching { display.release() }
            runCatching { mediaProjection.stop() }
            projection = null
            runCatching { source.close() }
            if (image == null) {
                mainHandler.post { finishWithMessage(R.string.ocr_failed) }
                return@setOnImageAvailableListener
            }
            val bitmap = runCatching { imageToBitmap(image) }.getOrNull()
            runCatching { image.close() }
            mainHandler.post {
                if (bitmap == null) finishWithMessage(R.string.ocr_failed) else showPicker(bitmap)
            }
        }, mainHandler)
    }

    private fun imageToBitmap(image: Image): Bitmap {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * image.width
        val padded = Bitmap.createBitmap(
            image.width + rowPadding / pixelStride,
            image.height,
            Bitmap.Config.ARGB_8888,
        )
        padded.copyPixelsFromBuffer(buffer)
        if (rowPadding == 0) return padded
        val cropped = Bitmap.createBitmap(padded, 0, 0, image.width, image.height)
        padded.recycle()
        return cropped
    }

    private fun showPicker(bitmap: Bitmap) {
        val picker = SelectionOverlay(
            context = this,
            bitmap = bitmap,
            mode = mode,
            onCancel = { stopSelf() },
            onSelected = { rect -> readSelection(bitmap, rect) },
        )
        overlay = picker
        picker.show()
    }

    private fun readSelection(bitmap: Bitmap, rect: Rect) {
        overlay = null
        val safe = Rect(
            rect.left.coerceIn(0, bitmap.width - 1),
            rect.top.coerceIn(0, bitmap.height - 1),
            rect.right.coerceIn(1, bitmap.width),
            rect.bottom.coerceIn(1, bitmap.height),
        )
        if (safe.width() < 4 || safe.height() < 4) {
            finishWithMessage(R.string.ocr_failed)
            return
        }
        val crop = runCatching { Bitmap.createBitmap(bitmap, safe.left, safe.top, safe.width(), safe.height()) }.getOrNull()
        if (crop == null) {
            finishWithMessage(R.string.ocr_failed)
            return
        }
        if (mode == MODE_QR) {
            TextExtractor.decodeCode(crop) { value -> onResult(value, isCode = true) }
        } else {
            TextExtractor.recognize(this, crop) { text -> onResult(text, isCode = false) }
        }
    }

    private fun onResult(value: String?, isCode: Boolean) {
        if (finished) return
        val text = value?.trim().orEmpty()
        if (text.isEmpty()) {
            finishWithMessage(if (isCode) R.string.ocr_no_code else R.string.ocr_no_text)
            return
        }
        when {
            isCode -> {
                Actions.copy(this, text)
                if (text.startsWith("http://") || text.startsWith("https://")) {
                    Actions.openUrl(this, text)
                }
            }
            mode == MODE_TRANSLATE -> Actions.translate(this, text)
            else -> Actions.copy(this, text)
        }
        stopSelf()
    }

    private fun finishWithMessage(messageRes: Int) {
        if (finished) return
        finished = true
        Toast.makeText(this, getString(messageRes), Toast.LENGTH_SHORT).show()
        stopSelf()
    }
}
