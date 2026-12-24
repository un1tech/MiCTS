package com.parallelc.micts.ocr

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.parallelc.micts.R

/**
 * Asks for the screen capture permission the system requires, then hands it to OcrService. It has
 * no screen of its own.
 */
class OcrActivity : ComponentActivity() {

    companion object {
        private const val EXTRA_MODE = "mode"

        fun start(context: Context, mode: String) {
            runCatching {
                context.startActivity(
                    Intent(context, OcrActivity::class.java)
                        .putExtra(EXTRA_MODE, mode)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                )
            }
        }
    }

    private var mode: String = OcrService.MODE_COPY

    private val permission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            OcrService.start(this, result.resultCode, result.data!!, mode)
        } else {
            Toast.makeText(this, getString(R.string.ocr_cancelled), Toast.LENGTH_SHORT).show()
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            finish()
            return
        }
        mode = intent.getStringExtra(EXTRA_MODE) ?: OcrService.MODE_COPY
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, getString(R.string.bubble_permission_needed), Toast.LENGTH_LONG).show()
            finish()
            return
        }
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val requested = runCatching {
            permission.launch(manager.createScreenCaptureIntent())
            true
        }.getOrDefault(false)
        if (!requested) {
            Toast.makeText(this, getString(R.string.ocr_failed), Toast.LENGTH_SHORT).show()
            finish()
        }
    }
}
