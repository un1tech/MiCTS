package com.parallelc.micts.overlay

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process

/**
 * Watches which app is in front so the bubble can hide itself inside the apps the user picked.
 * Needs the "Usage access" permission; without it nothing is hidden and the setting says so.
 */
class ForegroundAppWatcher(
    private val context: Context,
    private val intervalMs: Long = 900L,
    private val onChanged: (String?) -> Unit,
) {

    companion object {
        private const val EVENT_RESUMED = 1

        fun hasUsageAccess(context: Context): Boolean {
            return try {
                val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    appOps.unsafeCheckOpNoThrow(
                        AppOpsManager.OPSTR_GET_USAGE_STATS,
                        Process.myUid(),
                        context.packageName,
                    )
                } else {
                    @Suppress("DEPRECATION")
                    appOps.checkOpNoThrow(
                        AppOpsManager.OPSTR_GET_USAGE_STATS,
                        Process.myUid(),
                        context.packageName,
                    )
                }
                mode == AppOpsManager.MODE_ALLOWED
            } catch (e: Exception) {
                false
            }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var running = false
    private var lastPackage: String? = null

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            val current = currentPackage()
            if (current != lastPackage) {
                lastPackage = current
                onChanged(current)
            }
            handler.postDelayed(this, intervalMs)
        }
    }

    fun start() {
        if (running) return
        running = true
        handler.post(tick)
    }

    fun stop() {
        running = false
        handler.removeCallbacks(tick)
        lastPackage = null
    }

    private fun currentPackage(): String? {
        return try {
            val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val end = System.currentTimeMillis()
            val events: UsageEvents = manager.queryEvents(end - 60_000L, end)
            val event = UsageEvents.Event()
            var latest: String? = null
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                if (event.eventType == EVENT_RESUMED) latest = event.packageName
            }
            latest
        } catch (e: Exception) {
            null
        }
    }
}
