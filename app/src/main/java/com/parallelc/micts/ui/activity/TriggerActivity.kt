package com.parallelc.micts.ui.activity

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.parallelc.micts.R
import com.parallelc.micts.config.AppConfig
import com.parallelc.micts.trigger.TriggerEngine
import com.parallelc.micts.trigger.TriggerResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Invisible entry point used by the home screen shortcut, the 1x1 widget and automation apps
 * (Tasker, MacroDroid, Samsung Routines). Triggers Circle to Search and, when it fails, opens the
 * diagnostics screen on the reason instead of showing a bare "trigger failed".
 */
class TriggerActivity : ComponentActivity() {

    companion object {
        const val ACTION_TRIGGER = "com.parallelc.micts.action.TRIGGER"
        const val EXTRA_DELAY_MS = "delay_ms"
        const val EXTRA_FROM_TILE = "from_tile"
        const val EXTRA_SILENT_FAILURE = "silent_failure"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences(AppConfig.CONFIG_NAME, MODE_PRIVATE)
        val key = if (intent.getBooleanExtra(EXTRA_FROM_TILE, false)) {
            AppConfig.KEY_TILE_DELAY
        } else {
            AppConfig.KEY_DEFAULT_DELAY
        }
        val delayMs = intent.getLongExtra(
            EXTRA_DELAY_MS,
            prefs.getLong(key, AppConfig.DEFAULT_CONFIG[key] as Long),
        )
        val vibrate = prefs.getBoolean(
            AppConfig.KEY_VIBRATE,
            AppConfig.DEFAULT_CONFIG[AppConfig.KEY_VIBRATE] as Boolean,
        )
        val silentFailure = intent.getBooleanExtra(EXTRA_SILENT_FAILURE, false)

        lifecycleScope.launch {
            if (delayMs > 0) delay(delayMs)
            val result = withContext(Dispatchers.Default) {
                TriggerEngine.trigger(applicationContext, vibrate)
            }
            if (result is TriggerResult.Failure) {
                val message = getString(TriggerEngine.messageRes(result.reason))
                Toast.makeText(this@TriggerActivity, message, Toast.LENGTH_LONG).show()
                if (!silentFailure) {
                    runCatching {
                        startActivity(
                            Intent(this@TriggerActivity, DiagnosticsActivity::class.java)
                                .putExtra(DiagnosticsActivity.EXTRA_FAILURE, result.reason.name)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                }
            }
            finish()
        }
    }
}
