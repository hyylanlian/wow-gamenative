package app.gamenative.wow.input

import android.content.Context

object ControllerPrefs {
    const val STEAM_BLUE = 0xFF1A9FFF.toInt()
    const val OFF = "off"

    val tints = listOf(
        STEAM_BLUE to "Steam 蓝",
        0xFF66C0F4.toInt() to "天蓝",
        0xFFE8EEF4.toInt() to "白",
        0xFFC77DFF.toInt() to "紫",
        0xFF3DDC84.toInt() to "绿",
        0xFFFFA726.toInt() to "琥珀",
        0xFFFF5252.toInt() to "红",
        0xFFFF6FB5.toInt() to "粉",
    )

    val opacities = listOf(40, 60, 80, 100)
    val onScreenOpacityRange = 10..100

    val sizes = listOf(80, 85, 90, 95, 100, 105, 110, 115, 120, 125)

    val deadZones = listOf(0, 5, 8, 12, 15, 20, 25)
    const val DEFAULT_DEAD_ZONE_PERCENT = 12

    val mappable = listOf(
        "a" to "A", "b" to "B", "x" to "X", "y" to "Y",
        "lb" to "L1", "rb" to "R1", "lt" to "L2", "rt" to "R2",
        "select" to "View", "start" to "Menu",
    )

    val targets = listOf(
        "a" to "A", "b" to "B", "x" to "X", "y" to "Y",
        "lb" to "L1", "rb" to "R1", "lt" to "L2", "rt" to "R2",
        "l3" to "L3", "r3" to "R3", "select" to "View", "start" to "Menu", "guide" to "Steam",
        "up" to "上", "down" to "下", "left" to "左", "right" to "右",
        OFF to "隐藏",
    )

    class Settings(
        val tint: Int,
        val opacity: Int,
        val size: Int,
        val stickClick: Boolean,
        val adaptiveSticks: Boolean,
        val onScreenOpacity: Int,
        val rumble: Boolean,
        val steamButton: Boolean,
        val qamButton: Boolean,
        val keyboardButton: Boolean,
        val selectSteam: Boolean,
        val joyConVr: Boolean,
        val snap: Boolean,
        val customLayout: Boolean,
        val mapping: Map<String, String>,
        val deadZone: Int,
    )

    internal fun prefs(context: Context) = context.getSharedPreferences("controller", Context.MODE_PRIVATE)

    fun read(context: Context): Settings {
        val p = prefs(context)
        return Settings(
            tint = p.getInt("tint", STEAM_BLUE),
            opacity = p.getInt("opacity", 100).takeIf { it in opacities } ?: 100,
            size = p.getInt("size", 100).takeIf { it in sizes } ?: 100,
            stickClick = p.getBoolean("stickClick", true),
            adaptiveSticks = p.getBoolean("adaptiveSticks", false),
            onScreenOpacity = onScreenOpacity(context),
            rumble = rumbleEnabled(context),
            steamButton = p.getBoolean("steamButton", true),
            qamButton = p.getBoolean("qamButton", true),
            keyboardButton = p.getBoolean("keyboardButton", true),
            selectSteam = p.getBoolean("selectSteam", false),
            joyConVr = joyConVr(context),
            snap = snap(context),
            customLayout = p.all.keys.any { it.startsWith("layout.") },
            mapping = mappable.associate { (id, _) -> id to target(context, id) },
            deadZone = deadZone(context),
        )
    }

    fun target(context: Context, id: String): String =
        prefs(context).getString("map.$id", id)?.takeIf { t -> targets.any { it.first == t } } ?: id

    fun setTarget(context: Context, id: String, target: String) {
        prefs(context).edit().putString("map.$id", target).apply()
    }

    fun setTint(context: Context, tint: Int) {
        prefs(context).edit().putInt("tint", tint).apply()
    }

    fun setOpacity(context: Context, percent: Int) {
        prefs(context).edit().putInt("opacity", percent).apply()
    }

    fun setSize(context: Context, percent: Int) {
        prefs(context).edit().putInt("size", percent).apply()
    }

    fun setStickClick(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("stickClick", on).apply()
    }

    fun onScreenOpacity(context: Context): Int =
        prefs(context).getInt("onScreenOpacity", 100).coerceIn(onScreenOpacityRange)

    fun setOnScreenOpacity(context: Context, percent: Int) {
        prefs(context).edit().putInt("onScreenOpacity", percent.coerceIn(onScreenOpacityRange)).apply()
    }

    fun setAdaptiveSticks(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("adaptiveSticks", on).apply()
    }

    fun rumbleEnabled(context: Context): Boolean = prefs(context).getBoolean("rumble", true)

    fun deadZone(context: Context): Int =
        prefs(context).getInt("deadZone", DEFAULT_DEAD_ZONE_PERCENT).takeIf { it in deadZones } ?: DEFAULT_DEAD_ZONE_PERCENT

    fun setDeadZone(context: Context, percent: Int) {
        prefs(context).edit().putInt("deadZone", percent).apply()
    }

    fun setRumble(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("rumble", on).apply()
    }

    fun setSteamButton(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("steamButton", on).apply()
    }

    fun setKeyboardButton(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("keyboardButton", on).apply()
    }

    fun setSelectSteam(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("selectSteam", on).apply()
    }

    fun joyConVr(context: Context): Boolean = prefs(context).getBoolean("joyConVr", true)

    fun setJoyConVr(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("joyConVr", on).apply()
    }

    fun snap(context: Context): Boolean = prefs(context).getBoolean("snap", true)

    fun setSnap(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean("snap", on).apply()
    }

    fun layout(context: Context, width: Int, height: Int): Map<String, Pair<Float, Float>> {
        val raw = prefs(context).getString("layout.${width}x$height", null) ?: return emptyMap()
        return raw.split(';').mapNotNull { entry ->
            val (group, pos) = entry.split(':').takeIf { it.size == 2 } ?: return@mapNotNull null
            val (x, y) = pos.split(',').mapNotNull { it.toFloatOrNull() }.takeIf { it.size == 2 } ?: return@mapNotNull null
            group to (x to y)
        }.toMap()
    }

    fun setLayout(context: Context, width: Int, height: Int, positions: Map<String, Pair<Float, Float>>) {
        val raw = positions.entries.joinToString(";") { (group, pos) -> "$group:${pos.first},${pos.second}" }
        prefs(context).edit().putString("layout.${width}x$height", raw).apply()
    }

    fun resetLayout(context: Context, width: Int, height: Int) {
        prefs(context).edit().remove("layout.${width}x$height").apply()
    }

    fun resetAll(context: Context) {
        prefs(context).edit().clear().putBoolean("rumble", true).apply()
    }
}
