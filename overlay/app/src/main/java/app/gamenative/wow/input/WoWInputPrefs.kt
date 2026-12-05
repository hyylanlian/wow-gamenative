package app.gamenative.wow.input

import android.content.Context
import android.content.SharedPreferences

/**
 * Persistence for the WoW on-screen input layer.
 *
 * Replaces the reference app's session/controller preferences: only the values the ported engine and
 * editor actually use are exposed here. Everything lives in the shared "wow_input" file so the
 * host can read the same settings without a second source of truth.
 */
object WoWInputPrefs {
    const val FILE = "wow_input"

    private const val KEY_LOW_LATENCY = "low_latency"
    private const val KEY_SNAP = "editor_snap"
    private const val KEY_ADAPTIVE_STICKS = "adaptive_sticks"
    private const val KEY_LAYOUT = "selected_layout"
    private const val KEY_OPACITY = "overlay_opacity"
    private const val KEY_SCALE = "overlay_scale"
    private const val KEY_OSC_MODE = "osc_mode"

    const val OSC_AUTO = "auto"
    const val OSC_ALWAYS = "always"
    const val OSC_NEVER = "never"

    const val SURFACE_STICK = "stick"
    const val SURFACE_TRACKPAD = "trackpad"

    /** Neutral accent used when a layout has no tint. */
    const val STEAM_BLUE = 0xFF1A9FFF.toInt()

    fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun lowLatency(context: Context): Boolean = prefs(context).getBoolean(KEY_LOW_LATENCY, true)

    fun setLowLatency(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_LOW_LATENCY, enabled).apply()
    }

    fun snap(context: Context): Boolean = prefs(context).getBoolean(KEY_SNAP, true)

    fun setSnap(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_SNAP, enabled).apply()
    }

    fun adaptiveSticks(context: Context): Boolean = prefs(context).getBoolean(KEY_ADAPTIVE_STICKS, false)

    fun setAdaptiveSticks(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ADAPTIVE_STICKS, enabled).apply()
    }

    fun layout(context: Context): String? = prefs(context).getString(KEY_LAYOUT, null)

    fun setLayout(context: Context, id: String?) {
        prefs(context).edit().putString(KEY_LAYOUT, id).apply()
    }

    fun opacity(context: Context): Int = prefs(context).getInt(KEY_OPACITY, 100).coerceIn(1, 100)

    fun setOpacity(context: Context, opacity: Int) {
        prefs(context).edit().putInt(KEY_OPACITY, opacity.coerceIn(1, 100)).apply()
    }

    fun scale(context: Context): Float = prefs(context).getFloat(KEY_SCALE, 1f).coerceIn(0.5f, 2f)

    fun setScale(context: Context, scale: Float) {
        prefs(context).edit().putFloat(KEY_SCALE, scale.coerceIn(0.5f, 2f)).apply()
    }

    fun oscMode(context: Context): String = prefs(context).getString(KEY_OSC_MODE, OSC_AUTO) ?: OSC_AUTO

    fun setOscMode(context: Context, mode: String) {
        prefs(context).edit().putString(KEY_OSC_MODE, mode).apply()
    }
}
