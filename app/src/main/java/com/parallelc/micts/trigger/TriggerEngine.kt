package com.parallelc.micts.trigger

import android.content.Context
import android.content.SharedPreferences
import com.parallelc.micts.R
import com.parallelc.micts.ui.activity.triggerCircleToSearch

/** Why a trigger did not reach Circle to Search. */
enum class TriggerFailure {
    GOOGLE_MISSING,
    GOOGLE_OUTDATED,
    NOT_DEFAULT_ASSISTANT,
    VIS_UNAVAILABLE,
    BATTERY_RESTRICTED,
    NOT_ENABLED,
}

sealed class TriggerResult {
    object Success : TriggerResult()
    data class Failure(val reason: TriggerFailure) : TriggerResult()
}

/**
 * Runs the Circle to Search trigger and, when it fails, names the prerequisite that is missing
 * instead of reporting a bare failure.
 */
object TriggerEngine {

    const val ENTRY_POINT = 1

    private const val STATE_PREFS = "trigger_state"
    private const val KEY_LAST_OK = "last_ok"
    private const val KEY_LAST_REASON = "last_reason"
    private const val KEY_LAST_TIME = "last_time"
    private const val KEY_LAST_TRIED = "last_tried"

    fun trigger(context: Context?, vibrate: Boolean): TriggerResult {
        val succeeded = triggerCircleToSearch(ENTRY_POINT, context, vibrate)
        val result = if (succeeded) {
            TriggerResult.Success
        } else {
            val appContext = context?.applicationContext
            if (appContext == null) {
                TriggerResult.Failure(TriggerFailure.NOT_ENABLED)
            } else {
                TriggerResult.Failure(missingPrerequisite(appContext))
            }
        }
        if (context != null) recordResult(context.applicationContext, result)
        return result
    }

    /** The first prerequisite that is missing, in the order the trigger depends on them. */
    fun missingPrerequisite(context: Context): TriggerFailure {
        val google = Prerequisites.googleApp(context)
        if (!google.installed) return TriggerFailure.GOOGLE_MISSING
        if (!Prerequisites.voiceInteractionAvailable()) return TriggerFailure.VIS_UNAVAILABLE
        if (!Prerequisites.googleIsDefaultAssistant(context)) return TriggerFailure.NOT_DEFAULT_ASSISTANT
        val major = google.majorVersion
        if (major != null && major < Prerequisites.MIN_GOOGLE_MAJOR_VERSION) return TriggerFailure.GOOGLE_OUTDATED
        if (!Prerequisites.batteryUnrestricted(context)) return TriggerFailure.BATTERY_RESTRICTED
        return TriggerFailure.NOT_ENABLED
    }

    fun messageRes(reason: TriggerFailure): Int = when (reason) {
        TriggerFailure.GOOGLE_MISSING -> R.string.fail_google_missing
        TriggerFailure.GOOGLE_OUTDATED -> R.string.fail_google_outdated
        TriggerFailure.NOT_DEFAULT_ASSISTANT -> R.string.fail_not_default_assistant
        TriggerFailure.VIS_UNAVAILABLE -> R.string.fail_vis_unavailable
        TriggerFailure.BATTERY_RESTRICTED -> R.string.fail_battery_restricted
        TriggerFailure.NOT_ENABLED -> R.string.fail_not_enabled
    }

    fun message(context: Context, result: TriggerResult): String = when (result) {
        is TriggerResult.Success -> context.getString(R.string.trigger_ok)
        is TriggerResult.Failure -> context.getString(messageRes(result.reason))
    }

    fun recordResult(context: Context, result: TriggerResult) {
        val prefs = statePrefs(context)
        val editor = prefs.edit()
            .putBoolean(KEY_LAST_TRIED, true)
            .putLong(KEY_LAST_TIME, System.currentTimeMillis())
        when (result) {
            is TriggerResult.Success -> editor.putBoolean(KEY_LAST_OK, true).remove(KEY_LAST_REASON)
            is TriggerResult.Failure -> editor.putBoolean(KEY_LAST_OK, false)
                .putString(KEY_LAST_REASON, result.reason.name)
        }
        editor.apply()
    }

    /** The last attempt: null when never tried, otherwise success/failure with the reason. */
    fun lastResult(context: Context): TriggerResult? {
        val prefs = statePrefs(context)
        if (!prefs.getBoolean(KEY_LAST_TRIED, false)) return null
        if (prefs.getBoolean(KEY_LAST_OK, false)) return TriggerResult.Success
        val name = prefs.getString(KEY_LAST_REASON, null) ?: TriggerFailure.NOT_ENABLED.name
        val reason = try {
            TriggerFailure.valueOf(name)
        } catch (e: IllegalArgumentException) {
            TriggerFailure.NOT_ENABLED
        }
        return TriggerResult.Failure(reason)
    }

    fun lastAttemptTime(context: Context): Long = statePrefs(context).getLong(KEY_LAST_TIME, 0L)

    private fun statePrefs(context: Context): SharedPreferences =
        context.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
}
