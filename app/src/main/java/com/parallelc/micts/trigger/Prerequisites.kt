package com.parallelc.micts.trigger

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

/**
 * Device checks used by the trigger and by the diagnostics screen.
 * All of them are read-only: nothing here changes the device.
 */
object Prerequisites {

    const val GOOGLE_PACKAGE = "com.google.android.googlequicksearchbox"

    /** The Google app is at least this major version, otherwise Circle to Search is missing. */
    const val MIN_GOOGLE_MAJOR_VERSION = 14

    data class GoogleApp(
        val installed: Boolean,
        val versionName: String? = null,
        val versionCode: Long = 0L,
        val majorVersion: Int? = null,
    )

    fun googleApp(context: Context): GoogleApp {
        return try {
            val info = context.packageManager.getPackageInfo(GOOGLE_PACKAGE, 0)
            val versionName = info.versionName
            @Suppress("DEPRECATION")
            val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                info.versionCode.toLong()
            }
            GoogleApp(
                installed = true,
                versionName = versionName,
                versionCode = versionCode,
                majorVersion = versionName?.substringBefore('.')?.trim()?.toIntOrNull(),
            )
        } catch (e: PackageManager.NameNotFoundException) {
            GoogleApp(installed = false)
        } catch (e: Exception) {
            GoogleApp(installed = false)
        }
    }

    fun googleInstalled(context: Context): Boolean = googleApp(context).installed

    /** The assistant the system would start, if any. */
    fun assistantComponent(context: Context): ComponentName? {
        val resolver = context.contentResolver
        val flat = Settings.Secure.getString(resolver, "assistant")
            ?: Settings.Secure.getString(resolver, "voice_interaction_service")
        if (flat.isNullOrBlank()) return null
        return ComponentName.unflattenFromString(flat)
    }

    fun googleIsDefaultAssistant(context: Context): Boolean =
        assistantComponent(context)?.packageName == GOOGLE_PACKAGE

    /** The system voice interaction service the trigger talks to. */
    fun voiceInteractionAvailable(): Boolean {
        return try {
            val binder = Class.forName("android.os.ServiceManager")
                .getMethod("getService", String::class.java)
                .invoke(null, "voiceinteraction")
            binder != null
        } catch (e: Exception) {
            false
        }
    }

    /** True when the app is exempt from battery optimization (or when it cannot be told). */
    fun batteryUnrestricted(context: Context, pkg: String = GOOGLE_PACKAGE): Boolean {
        return try {
            val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            powerManager.isIgnoringBatteryOptimizations(pkg)
        } catch (e: Exception) {
            true
        }
    }

    fun overlayGranted(context: Context): Boolean = Settings.canDrawOverlays(context)

    fun notificationsEnabled(context: Context): Boolean {
        return try {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            manager.areNotificationsEnabled()
        } catch (e: Exception) {
            true
        }
    }
}
