package app.gamenative.ui.screen.wow

import android.content.Context
import app.gamenative.neuralscale.NeuralScalePayload
import app.gamenative.neuralscale.NeuralscaleSettings
import com.winlator.container.Container
import timber.log.Timber

/**
 * The launcher's view of GameNative's NeuralScale upscaler (AMD FSR 4.1 Lite, Hexagon HTP NPU or
 * Adreno DP4a). The container extras are the same ones the engine reads, so the QuickMenu and this
 * page always agree.
 */
object WoWUpscaler {

    /** FSR 4 only runs when the display is exactly this size; the game renders below it. */
    const val OUT_W = 1920
    const val OUT_H = 1080
    const val OUTPUT = "1920x1080"

    private const val PREFS = "wow_upscaler"
    private const val KEY_BACKEND = "backend"
    private const val KEY_SHARPNESS = "sharpness"

    val choices: List<String> = listOf(
        NeuralscaleSettings.BACKEND_OFF,
        NeuralscaleSettings.BACKEND_NPU_LITE,
        NeuralscaleSettings.BACKEND_GPU_LITE,
        NeuralscaleSettings.BACKEND_FSR3_GPU,
        NeuralscaleSettings.BACKEND_SGSR2_GPU,
    )

    fun label(backend: String): String = when (backend) {
        NeuralscaleSettings.BACKEND_NPU_LITE -> "FSR 4.1 Lite（NPU）"
        NeuralscaleSettings.BACKEND_GPU_LITE -> "FSR 4.1 Lite（GPU）"
        NeuralscaleSettings.BACKEND_FSR3_GPU -> "FSR 3.1（GPU）"
        NeuralscaleSettings.BACKEND_SGSR2_GPU -> "SGSR 2（GPU）"
        else -> "关闭"
    }

    fun npuCapable(): Boolean = runCatching { NeuralscaleSettings.fastrpcAvailable() }.getOrDefault(false)

    fun payloadReady(context: Context): Boolean = NeuralScalePayload.isReady(context.filesDir)

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Saved choice; the first launch on NPU hardware starts on the NPU backend. */
    fun backend(context: Context): String {
        val saved = prefs(context).getString(KEY_BACKEND, null)
        if (saved != null && saved in choices) return saved
        return if (npuCapable()) NeuralscaleSettings.BACKEND_NPU_LITE else NeuralscaleSettings.BACKEND_OFF
    }

    fun save(context: Context, backend: String) {
        prefs(context).edit().putString(KEY_BACKEND, backend).apply()
    }

    fun sharpness(context: Context): Int = prefs(context).getInt(KEY_SHARPNESS, NeuralscaleSettings.SHARPNESS_DEFAULT)

    fun saveSharpness(context: Context, value: Int) {
        prefs(context).edit().putInt(KEY_SHARPNESS, value.coerceIn(0, 100)).apply()
    }

    fun active(backend: String): Boolean = backend != NeuralscaleSettings.BACKEND_OFF

    /** Copies the launcher's choice onto the container so the engine and the QuickMenu read it. */
    fun applyTo(container: Container, backend: String, context: Context? = null) {
        val effective = if (backend in choices) backend else NeuralscaleSettings.BACKEND_OFF
        container.putExtra(NeuralscaleSettings.EXTRA_BACKEND, effective)
        container.putExtra(NeuralscaleSettings.EXTRA_SYNC, NeuralscaleSettings.SYNC_ASYNC)
        container.putExtra(
            NeuralscaleSettings.EXTRA_SHARPNESS,
            (context?.let { sharpness(it) } ?: NeuralscaleSettings.SHARPNESS_DEFAULT).toString(),
        )
        container.putExtra(NeuralscaleSettings.EXTRA_POWER, NeuralscaleSettings.POWER_TURBO)
        container.putExtra(NeuralscaleSettings.EXTRA_SPOOF, NeuralscaleSettings.SPOOF_OFF)
        Timber.i("NeuralScale backend for the container: %s", effective)
    }

    /**
     * Makes sure the payload is on disk. Returns false when it could not be staged; the launch then
     * simply runs without the upscaler instead of failing.
     */
    suspend fun ensurePayload(context: Context, onProgress: (Float) -> Unit = {}): Boolean = runCatching {
        NeuralScalePayload.ensure(context, onProgress)
        true
    }.getOrElse {
        Timber.w(it, "NeuralScale payload unavailable")
        false
    }
}

/** One-launch diagnostics switch: WINEDEBUG stays off unless the developer asks for it once. */
object WoWDiagnostics {

    private const val PREFS = "wow_diagnostics"
    private const val KEY_WINE_DEBUG = "wine_debug_next_launch"

    @Volatile
    var wineDebugNextLaunch: Boolean = false
        private set

    fun arm(context: Context) {
        wineDebugNextLaunch = true
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_WINE_DEBUG, true).apply()
    }

    fun disarm(context: Context) {
        wineDebugNextLaunch = false
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_WINE_DEBUG, false).apply()
    }

    fun isArmed(context: Context): Boolean =
        wineDebugNextLaunch || context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_WINE_DEBUG, false)

    fun consumeWineDebug() {
        wineDebugNextLaunch = false
    }
}

/**
 * wow64Mode=false is the faster path for an ARM64EC prefix, but a client build that cannot
 * initialise the prefix would leave a black screen. A boot that ended without `system.reg` flips it
 * back for the next attempt and says so in the log.
 */
internal fun applyWoW64Choice(container: Container, onStatus: (String) -> Unit) {
    val prefix = java.io.File(container.rootDir, ".wine")
    val booted = java.io.File(prefix, "system.reg").isFile
    val marker = java.io.File(container.rootDir, ".wow64-attempt")
    if (booted) {
        if (container.isWoW64Mode) {
            container.setWoW64Mode(false)
            Timber.i("wow64: prefix already initialised, running ARM64EC without the WoW64 bridge")
        }
        marker.delete()
        return
    }
    if (marker.isFile && !container.isWoW64Mode) {
        Timber.w("wow64 fallback: the previous boot did not initialise the prefix; retrying with wow64")
        onStatus("上次前缀初始化失败，已回退 WoW64 兼容模式")
        container.setWoW64Mode(true)
        marker.delete()
        return
    }
    if (!container.isWoW64Mode) {
        runCatching { marker.writeText(java.lang.System.currentTimeMillis().toString()) }
    }
}
