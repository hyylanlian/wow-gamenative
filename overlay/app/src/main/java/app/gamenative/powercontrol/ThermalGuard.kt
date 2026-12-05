package app.gamenative.powercontrol

import android.content.Context
import android.os.Build
import android.os.PowerManager as AndroidPowerManager
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import app.gamenative.ui.util.SnackbarManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.File

/**
 * Watches battery/zone temperature while a game runs and hands the clocks back to the OS when the
 * device gets too hot, re-applying the profile only after the temperature stayed down.
 */
object ThermalGuard {

    private const val TAG = "ThermalGuard"
    private const val POLL_MS = 2_000L
    private const val BATTERY_NODE = "/sys/class/power_supply/battery/temp"
    private const val THERMAL_ROOT = "/sys/class/thermal"

    private val _enabled = mutableStateOf(true)
    val enabled: State<Boolean> get() = _enabled

    private val _threshold = mutableStateOf(ThermalPolicy.DEFAULT_THRESHOLD_C)
    val threshold: State<Int> get() = _threshold

    private val _backedOff = mutableStateOf(false)
    val backedOff: State<Boolean> get() = _backedOff

    private val _lastTempC = mutableStateOf<Int?>(null)
    val lastTempC: State<Int?> get() = _lastTempC

    private var policy = ThermalPolicy(ThermalPolicy.DEFAULT_THRESHOLD_C)
    private var scope: CoroutineScope? = null
    private var job: Job? = null
    private var appliedPowerControl = false

    fun configure(enabled: Boolean, thresholdC: Int) {
        _enabled.value = enabled
        _threshold.value = thresholdC.coerceIn(ThermalPolicy.MIN_THRESHOLD_C, ThermalPolicy.MAX_THRESHOLD_C)
        if (_enabled.value) {
            policy.setThreshold(_threshold.value)
        } else if (_backedOff.value) {
            // Turning the guard off leaves the clocks as the OS has them; stop claiming a back-off.
            _backedOff.value = false
            policy = ThermalPolicy(_threshold.value)
        }
    }

    /** Starts polling. Idempotent; call when a game session starts. */
    fun start(context: Context) {
        if (!_enabled.value) return
        if (job?.isActive == true) return
        val appContext = context.applicationContext
        val androidPm = appContext.getSystemService(Context.POWER_SERVICE) as? AndroidPowerManager
        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        scope = newScope
        job = newScope.launch {
            while (isActive) {
                val temp = readTemperature()
                _lastTempC.value = temp
                val status = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    runCatching { androidPm?.currentThermalStatus }.getOrNull()
                } else {
                    null
                }
                when (policy.onSample(temp, status, System.currentTimeMillis())) {
                    ThermalPolicy.Action.BACK_OFF -> backOff(temp)
                    ThermalPolicy.Action.REAPPLY -> reapply()
                    ThermalPolicy.Action.NONE -> Unit
                }
                _backedOff.value = policy.isBackedOff
                delay(POLL_MS)
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        scope?.cancel()
        scope = null
        if (_backedOff.value) {
            // A session ended while backed off: nothing left to re-apply.
            _backedOff.value = false
            policy = ThermalPolicy(_threshold.value)
        }
    }

    private fun backOff(tempC: Int?) {
        Timber.tag(TAG).w("thermal back-off at %s C (threshold %d C)", tempC?.toString() ?: "?", _threshold.value)
        appliedPowerControl = PowerManager.isProfilePowerControlEnabled()
        if (appliedPowerControl) {
            runCatching { PowerManager.setPowerControlEnabled(false) }
                .onFailure { Timber.tag(TAG).w(it, "could not release clocks") }
        }
        SnackbarManager.show(
            "Thermal Guard: device is hot" + (tempC?.let { " ($it°C)" } ?: "") +
                " — clocks handed back to the system.",
        )
    }

    private fun reapply() {
        Timber.tag(TAG).i("temperature recovered; re-applying the power profile")
        if (appliedPowerControl) {
            runCatching { PowerManager.setPowerControlEnabled(true) }
                .onFailure { Timber.tag(TAG).w(it, "could not re-apply clocks") }
        }
        appliedPowerControl = false
    }

    /** Battery node first (tenths of a degree), then the hottest thermal zone (millidegrees). */
    fun readTemperature(): Int? {
        batteryTemperature()?.let { return it }
        return zoneTemperature()
    }

    private fun batteryTemperature(): Int? = runCatching {
        val raw = File(BATTERY_NODE).readText().trim()
        val value = raw.toIntOrNull() ?: return null
        if (value <= 0) null else value / 10
    }.getOrNull()

    private fun zoneTemperature(): Int? = runCatching {
        val root = File(THERMAL_ROOT)
        val zones = root.listFiles { file -> file.isDirectory && file.name.startsWith("thermal_zone") } ?: return null
        zones.mapNotNull { zone ->
            runCatching { File(zone, "temp").readText().trim().toIntOrNull() }.getOrNull()
        }.maxOrNull()?.let { millis ->
            // Some vendors already report degrees; 1000+ is millidegrees in practice.
            if (millis >= 1_000) millis / 1000 else millis
        }?.takeIf { it in 5..125 }
    }.getOrNull()
}
