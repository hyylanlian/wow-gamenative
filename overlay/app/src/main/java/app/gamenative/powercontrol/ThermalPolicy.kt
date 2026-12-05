package app.gamenative.powercontrol

/**
 * Thermal back-off decision, kept free of Android so the hysteresis can be tested with a fake clock.
 *
 * Back off at/above [thresholdC] or on [android.os.PowerManager.THERMAL_STATUS_SEVERE]; only come
 * back after the temperature fell [reapplyDeltaC] below the threshold and stayed there for [holdMs].
 */
class ThermalPolicy(
    thresholdC: Int,
    private val reapplyDeltaC: Int = 5,
    private val holdMs: Long = 30_000L,
    private val severeStatus: Int = 3,
) {
    enum class Action { NONE, BACK_OFF, REAPPLY }

    var thresholdC: Int = thresholdC
        private set

    private var hotSince: Long? = null
    private var backedOff = false

    val isBackedOff: Boolean get() = backedOff

    fun setThreshold(celsius: Int) {
        thresholdC = celsius.coerceIn(MIN_THRESHOLD_C, MAX_THRESHOLD_C)
    }

    fun onSample(tempC: Int?, thermalStatus: Int?, nowMillis: Long): Action {
        val tooHot = (tempC != null && tempC >= thresholdC) || (thermalStatus != null && thermalStatus >= severeStatus)
        if (tooHot) {
            hotSince = null
            if (!backedOff) {
                backedOff = true
                return Action.BACK_OFF
            }
            return Action.NONE
        }
        if (!backedOff) return Action.NONE
        val cool = tempC == null || tempC <= thresholdC - reapplyDeltaC
        if (!cool) {
            hotSince = null
            return Action.NONE
        }
        val since = hotSince
        if (since == null) {
            hotSince = nowMillis
            return Action.NONE
        }
        if (nowMillis - since < holdMs) return Action.NONE
        hotSince = null
        backedOff = false
        return Action.REAPPLY
    }

    companion object {
        const val MIN_THRESHOLD_C = 60
        const val MAX_THRESHOLD_C = 85
        const val DEFAULT_THRESHOLD_C = 70
        const val DEFAULT_THRESHOLD = 70
    }
}
