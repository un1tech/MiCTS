package com.parallelc.micts.ocr

import android.graphics.Bitmap
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.arabic.ArabicTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

/**
 * Text and QR recognition that runs entirely on the phone: the bundled ML Kit models need no
 * network and nothing is uploaded.
 */
object TextExtractor {

    private var latin: TextRecognizer? = null
    private var arabic: TextRecognizer? = null

    private fun latinClient(): TextRecognizer =
        latin ?: TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).also { latin = it }

    private fun arabicClient(): TextRecognizer =
        arabic ?: TextRecognition.getClient(ArabicTextRecognizerOptions.Builder().build()).also { arabic = it }

    /** Reads the text in the picture with both the Latin and the Arabic model and keeps the fuller one. */
    fun recognize(bitmap: Bitmap, onResult: (String?) -> Unit) {
        val image = InputImage.fromBitmap(bitmap, 0)
        val results = arrayOfNulls<String>(2)
        var pending = 2

        fun finish(index: Int, text: String?) {
            results[index] = text
            pending -= 1
            if (pending == 0) {
                val latinText = results[0]?.trim().orEmpty()
                val arabicText = results[1]?.trim().orEmpty()
                val best = when {
                    latinText.isEmpty() && arabicText.isEmpty() -> null
                    arabicText.isEmpty() -> latinText
                    latinText.isEmpty() -> arabicText
                    arabicText.length > latinText.length -> arabicText
                    else -> latinText
                }
                onResult(best)
            }
        }

        runCatching {
            latinClient().process(image)
                .addOnSuccessListener { finish(0, it.text) }
                .addOnFailureListener { finish(0, null) }
            arabicClient().process(image)
                .addOnSuccessListener { finish(1, it.text) }
                .addOnFailureListener { finish(1, null) }
        }.onFailure {
            finish(0, null)
            finish(1, null)
        }
    }

    /** Reads the first QR code or barcode in the picture. */
    fun decodeCode(bitmap: Bitmap, onResult: (String?) -> Unit) {
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS)
            .build()
        val scanner = BarcodeScanning.getClient(options)
        runCatching {
            scanner.process(InputImage.fromBitmap(bitmap, 0))
                .addOnSuccessListener { codes ->
                    val value = codes.firstNotNullOfOrNull { it.rawValue }
                    onResult(value)
                }
                .addOnFailureListener { onResult(null) }
        }.onFailure { onResult(null) }
    }
}
