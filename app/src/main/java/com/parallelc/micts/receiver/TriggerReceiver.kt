package com.parallelc.micts.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.parallelc.micts.config.AppConfig
import com.parallelc.micts.overlay.BubbleService
import com.parallelc.micts.trigger.TriggerEngine

/**
 * Open automation hook: Tasker, MacroDroid, Samsung Routines or a shell can broadcast
 * "com.parallelc.micts.action.TRIGGER" to fire Circle to Search, or the bubble actions below.
 */
class TriggerReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_TRIGGER = "com.parallelc.micts.action.TRIGGER"
        const val ACTION_SHOW_BUBBLE = "com.parallelc.micts.action.SHOW_BUBBLE"
        const val ACTION_HIDE_BUBBLE = "com.parallelc.micts.action.HIDE_BUBBLE"
        const val ACTION_TOGGLE_BUBBLE = "com.parallelc.micts.action.TOGGLE_BUBBLE"
        const val EXTRA_DELAY_MS = "delay_ms"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        when (intent.action) {
            ACTION_SHOW_BUBBLE -> BubbleService.start(appContext)
            ACTION_HIDE_BUBBLE -> BubbleService.stop(appContext)
            ACTION_TOGGLE_BUBBLE -> {
                if (BubbleService.isEnabled(appContext)) {
                    BubbleService.stop(appContext)
                } else {
                    BubbleService.start(appContext)
                }
            }
            else -> triggerInBackground(appContext, intent.getLongExtra(EXTRA_DELAY_MS, 0L))
        }
    }

    private fun triggerInBackground(context: Context, delayMs: Long) {
        val pending = goAsync()
        val prefs = context.getSharedPreferences(AppConfig.CONFIG_NAME, Context.MODE_PRIVATE)
        val vibrate = prefs.getBoolean(
            AppConfig.KEY_VIBRATE,
            AppConfig.DEFAULT_CONFIG[AppConfig.KEY_VIBRATE] as Boolean,
        )
        Thread {
            try {
                if (delayMs > 0) Thread.sleep(delayMs)
                TriggerEngine.trigger(context, vibrate)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
            } finally {
                pending.finish()
            }
        }.start()
    }
}
