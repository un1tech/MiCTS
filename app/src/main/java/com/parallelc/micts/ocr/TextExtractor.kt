package com.parallelc.micts.ocr

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import java.io.FileOutputStream

/**
 * Text and code reading that runs entirely on the phone: Tesseract with the Arabic and English
 * models bundled in the app, and ZXing for QR codes. No network, nothing uploaded.
 */
object TextExtractor {

    private const val LANGUAGES = "ara+eng"
    private var cached: TessBaseAPI? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    @Synchronized
    private fun engine(context: Context): TessBaseAPI? {
        cached?.let { return it }
        val dataDir = File(context.filesDir, "tessdata")
        if (!dataDir.exists() && !dataDir.mkdirs()) return null
        copyModel(context, "ara.traineddata", File(dataDir, "ara.traineddata"))
        copyModel(context, "eng.traineddata", File(dataDir, "eng.traineddata"))
        val created = TessBaseAPI()
        val ready = runCatching { created.init(context.filesDir.absolutePath, LANGUAGES) }.getOrDefault(false)
        if (!ready) {
            runCatching { created.end() }
            return null
        }
        runCatching { created.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO) }
        cached = created
        return created
    }

    private fun copyModel(context: Context, name: String, target: File) {
        if (target.exists() && target.length() > 0L) return
        runCatching {
            context.assets.open("tessdata/$name").use { input ->
                FileOutputStream(target).use { output -> input.copyTo(output) }
            }
        }
    }

    /** Reads the text in the picture off the main thread and returns it there. */
    fun recognize(context: Context, bitmap: Bitmap, onResult: (String?) -> Unit) {
        val appContext = context.applicationContext
        Thread {
            val text = runCatching {
                val api = engine(appContext) ?: return@runCatching null
                synchronized(this) {
                    api.clear()
                    api.setImage(bitmap)
                    api.getUTF8Text()?.trim()
                }
            }.getOrNull()
            mainHandler.post { onResult(text?.takeIf { it.isNotEmpty() }) }
        }.start()
    }

    /** Reads the first QR code or barcode in the picture. */
    fun decodeCode(bitmap: Bitmap, onResult: (String?) -> Unit) {
        Thread {
            val value = runCatching {
                val width = bitmap.width
                val height = bitmap.height
                val pixels = IntArray(width * height)
                bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
                val source = RGBLuminanceSource(width, height, pixels)
                val binary = BinaryBitmap(HybridBinarizer(source))
                val reader = MultiFormatReader()
                val hints = mapOf(DecodeHintType.TRY_HARDER to true)
                reader.decode(binary, hints)?.text?.trim()
            }.getOrNull()
            mainHandler.post { onResult(value?.takeIf { it.isNotEmpty() }) }
        }.start()
    }
}
