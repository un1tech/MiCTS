package com.parallelc.micts.ui.activity

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.ComponentActivity
import com.parallelc.micts.config.AppConfig
import com.parallelc.micts.trigger.TriggerEngine
import com.parallelc.micts.trigger.TriggerResult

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

        val appContext = applicationContext
        Thread {
            if (delayMs > 0) {
                try {
                    Thread.sleep(delayMs)
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
            }
            val result = TriggerEngine.trigger(appContext, vibrate)
            Handler(Looper.getMainLooper()).post {
                if (result is TriggerResult.Failure) {
                    val message = getString(TriggerEngine.messageRes(result.reason))
                    Toast.makeText(appContext, message, Toast.LENGTH_LONG).show()
                    if (!silentFailure) {
                        runCatching {
                            startActivity(
                                Intent(appContext, DiagnosticsActivity::class.java)
                                    .putExtra(DiagnosticsActivity.EXTRA_FAILURE, result.reason.name)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    }
                }
                finish()
            }
        }.start()
    }
}
