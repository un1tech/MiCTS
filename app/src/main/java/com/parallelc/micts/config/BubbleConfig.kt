package com.parallelc.micts.config

import android.content.Context
import android.content.SharedPreferences
import com.parallelc.micts.R

/** What a double tap on the bubble does. */
enum class DoubleTapAction(val labelRes: Int) {
    Off(R.string.double_tap_off),
    CircleToSearch(R.string.double_tap_search),
    CopyText(R.string.action_copy_text),
    Translate(R.string.action_translate),
    Qr(R.string.action_qr),
}

/** The glyph drawn inside the bubble. */
enum class BubbleIcon(val labelRes: Int) {
    Search(R.string.icon_search),
    Lens(R.string.icon_lens),
    Text(R.string.icon_text),
    Qr(R.string.icon_qr),
    Dot(R.string.icon_dot),
}

/**
 * Everything about the bubble that can be customised. Kept in its own preferences file; the
 * enabled flag and the position stay in BubbleService's own file so an update keeps them.
 */
object BubbleConfig {

    const val PREFS = "bubble_config"

    private const val KEY_SIZE = "size_dp"
    private const val KEY_OPACITY = "opacity"
    private const val KEY_COLOR = "color"
    private const val KEY_ICON = "icon"
    private const val KEY_SNAP = "snap"
    private const val KEY_HAPTIC = "haptic"
    private const val KEY_DOUBLE_TAP = "double_tap"
    private const val KEY_HIDDEN_APPS = "hidden_apps"
    private const val KEY_SHOW_ON_APPS_CHANGED = "ignore_hidden"

    const val MIN_SIZE_DP = 36
    const val MAX_SIZE_DP = 96
    const val DEFAULT_SIZE_DP = 56
    const val MIN_OPACITY = 25
    const val DEFAULT_OPACITY = 100
    const val DEFAULT_COLOR = -0x1 // white
    const val DEFAULT_SNAP = true
    const val DEFAULT_HAPTIC = true

    val COLORS: List<Int> = listOf(
        -0x1,             // white
        -0xFF8C17,        // #1A73E8 blue
        -0x1FDFDC,        // #202124 near black
        -0xCB57AD,        // #34A853 green
        -0x15BCCB,        // #EA4335 red
        -0x6CCB1A,        // #9334E6 purple
        -0x443FC,         // #FBBC04 amber
    )

    fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun sizeDp(context: Context): Int = prefs(context).getInt(KEY_SIZE, DEFAULT_SIZE_DP)
    fun setSizeDp(context: Context, value: Int) =
        prefs(context).edit().putInt(KEY_SIZE, value.coerceIn(MIN_SIZE_DP, MAX_SIZE_DP)).apply()

    fun opacity(context: Context): Int = prefs(context).getInt(KEY_OPACITY, DEFAULT_OPACITY)
    fun setOpacity(context: Context, value: Int) =
        prefs(context).edit().putInt(KEY_OPACITY, value.coerceIn(MIN_OPACITY, 100)).apply()

    fun color(context: Context): Int = prefs(context).getInt(KEY_COLOR, DEFAULT_COLOR)
    fun setColor(context: Context, value: Int) = prefs(context).edit().putInt(KEY_COLOR, value).apply()

    fun icon(context: Context): BubbleIcon {
        val name = prefs(context).getString(KEY_ICON, null)
        return BubbleIcon.entries.firstOrNull { it.name == name } ?: BubbleIcon.Search
    }
    fun setIcon(context: Context, icon: BubbleIcon) =
        prefs(context).edit().putString(KEY_ICON, icon.name).apply()

    fun snap(context: Context): Boolean = prefs(context).getBoolean(KEY_SNAP, DEFAULT_SNAP)
    fun setSnap(context: Context, value: Boolean) = prefs(context).edit().putBoolean(KEY_SNAP, value).apply()

    fun haptic(context: Context): Boolean = prefs(context).getBoolean(KEY_HAPTIC, DEFAULT_HAPTIC)
    fun setHaptic(context: Context, value: Boolean) = prefs(context).edit().putBoolean(KEY_HAPTIC, value).apply()

    fun doubleTap(context: Context): DoubleTapAction {
        val name = prefs(context).getString(KEY_DOUBLE_TAP, null)
        return DoubleTapAction.entries.firstOrNull { it.name == name } ?: DoubleTapAction.Off
    }
    fun setDoubleTap(context: Context, action: DoubleTapAction) =
        prefs(context).edit().putString(KEY_DOUBLE_TAP, action.name).apply()

    /** Packages the bubble hides itself in. */
    fun hiddenApps(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_HIDDEN_APPS, emptySet())?.toSet() ?: emptySet()

    fun setHiddenApps(context: Context, packages: Set<String>) =
        prefs(context).edit().putStringSet(KEY_HIDDEN_APPS, packages).apply()

    fun addHiddenApp(context: Context, pkg: String) =
        setHiddenApps(context, hiddenApps(context) + pkg)

    fun removeHiddenApp(context: Context, pkg: String) =
        setHiddenApps(context, hiddenApps(context) - pkg)
}
