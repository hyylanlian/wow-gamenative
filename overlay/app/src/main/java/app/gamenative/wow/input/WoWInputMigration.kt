package app.gamenative.wow.input

import android.content.Context
import android.util.DisplayMetrics
import timber.log.Timber
import java.io.File

/**
 * One-time import of GameNative's old `.icp` layouts (bundled `controls-*.icp` plus whatever the
 * user already had under `files/profiles`) into the ported layout library. Failures are skipped:
 * the old files stay where they are.
 */
object WoWInputMigration {

    private const val PREFS = "wow_input"
    private const val FLAG = "icp_migrated"
    private const val TAG = "WoWInputMigration"

    fun run(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(FLAG, false)) return
        val metrics = runCatching { context.resources.displayMetrics }.getOrDefault(DisplayMetrics().apply { widthPixels = 1920; heightPixels = 1080; density = 2f })
        val width = metrics.widthPixels.coerceAtLeast(1)
        val height = metrics.heightPixels.coerceAtLeast(1)
        val density = if (metrics.density > 0f) metrics.density else 2f

        val sources = linkedMapOf<String, String>()
        context.assets.list("inputcontrols/profiles")?.forEach { name ->
            if (name.endsWith(".icp")) {
                runCatching {
                    context.assets.open("inputcontrols/profiles/$name").bufferedReader().use { sources[name.removeSuffix(".icp")] = it.readText() }
                }
            }
        }
        File(context.filesDir, "profiles").listFiles()?.forEach { file ->
            if (file.isFile && file.name.endsWith(".icp")) {
                runCatching { sources["user-" + file.name.removeSuffix(".icp")] = file.readText() }
            }
        }
        if (sources.isEmpty()) {
            prefs.edit().putBoolean(FLAG, true).apply()
            return
        }

        var imported = 0
        runCatching {
            InputLibraries.update(context) { library ->
                var next = library
                for ((name, raw) in sources) {
                    val keys = runCatching { InputLayoutFile.parse(raw, width, density) }.getOrNull() ?: continue
                    if (keys.isEmpty()) continue
                    val converted = runCatching {
                        LegacyScreenKeyMigration.convert(context, keys, width, height, density)
                    }.getOrNull() ?: continue
                    if (converted.isEmpty()) continue
                    val layoutId = "migrated.icp.$name"
                    if (next.layouts.any { it.id == layoutId }) continue
                    val layout = SavedInputLayout(
                        id = layoutId,
                        name = name.take(40),
                        elements = converted.map { it.first },
                        style = InputSurfaceStyle(opacity = 80),
                    )
                    val bindings = SavedInputBindings(
                        id = "migrated.icp.$name.primary",
                        name = name.take(40),
                        physical = false,
                        layoutId = layoutId,
                        elements = converted.associate { it.first.id to it.second },
                    )
                    next = next.copy(layouts = next.layouts + layout, bindings = next.bindings + bindings)
                    imported++
                }
                next
            }
        }.onFailure { Timber.tag(TAG).w(it, "ICP migration failed; keeping the old files") }

        prefs.edit().putBoolean(FLAG, true).apply()
        Timber.tag(TAG).i("migrated %d legacy layouts", imported)
    }
}
