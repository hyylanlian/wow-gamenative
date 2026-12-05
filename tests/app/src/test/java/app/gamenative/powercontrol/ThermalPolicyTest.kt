package app.gamenative.powercontrol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThermalPolicyTest {

    private val severe = 3
    private val none = 0

    @Test
    fun hotSampleBacksOffOnce() {
        val policy = ThermalPolicy(70)
        assertEquals(ThermalPolicy.Action.BACK_OFF, policy.onSample(71, none, 0))
        assertTrue(policy.isBackedOff)
        assertEquals(ThermalPolicy.Action.NONE, policy.onSample(72, none, 1_000))
    }

    @Test
    fun severeStatusBacksOffWithoutATemperature() {
        val policy = ThermalPolicy(70)
        assertEquals(ThermalPolicy.Action.BACK_OFF, policy.onSample(null, severe, 0))
    }

    @Test
    fun reappliesOnlyAfterFiveDegreesBelowForThirtySeconds() {
        val policy = ThermalPolicy(70)
        policy.onSample(72, none, 0)
        assertEquals(ThermalPolicy.Action.NONE, policy.onSample(65, none, 1_000))
        assertEquals(ThermalPolicy.Action.NONE, policy.onSample(65, none, 30_000))
        assertEquals(ThermalPolicy.Action.REAPPLY, policy.onSample(65, none, 31_000))
        assertFalse(policy.isBackedOff)
    }

    @Test
    fun aHotSpikeDuringCooldownRestartsTheHold() {
        val policy = ThermalPolicy(70)
        policy.onSample(75, none, 0)
        assertEquals(ThermalPolicy.Action.NONE, policy.onSample(64, none, 10_000))
        // 68 is inside the hysteresis band: not cool enough yet, and the hold is dropped.
        assertEquals(ThermalPolicy.Action.NONE, policy.onSample(68, none, 20_000))
        assertEquals(ThermalPolicy.Action.NONE, policy.onSample(64, none, 40_000))
        assertEquals(ThermalPolicy.Action.REAPPLY, policy.onSample(64, none, 71_000))
    }

    @Test
    fun thresholdIsClamped() {
        val policy = ThermalPolicy(70)
        policy.setThreshold(200)
        assertEquals(ThermalPolicy.MAX_THRESHOLD_C, policy.thresholdC)
        policy.setThreshold(1)
        assertEquals(ThermalPolicy.MIN_THRESHOLD_C, policy.thresholdC)
    }

    @Test
    fun unknownTemperatureIsNotHeat() {
        val policy = ThermalPolicy(70)
        assertEquals(ThermalPolicy.Action.NONE, policy.onSample(null, null, 0))
        assertFalse(policy.isBackedOff)
    }
}
