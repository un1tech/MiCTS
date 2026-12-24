package com.parallelc.micts.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import com.parallelc.micts.overlay.BubbleService

/**
 * Brings the bubble back after a reboot or an app update, so it does not have to be switched on
 * again every time.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != "android.intent.action.QUICKBOOT_POWERON"
        ) {
            return
        }
        val appContext = context.applicationContext
        if (!BubbleService.isEnabled(appContext)) return
        val pending = goAsync()
        Handler(Looper.getMainLooper()).postDelayed({
            runCatching { BubbleService.start(appContext) }
            runCatching { pending.finish() }
        }, 2500L)
    }
}
