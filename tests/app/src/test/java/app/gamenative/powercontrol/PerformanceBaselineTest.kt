package app.gamenative.powercontrol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PerformanceBaselineTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun node(path: String, value: String): File {
        val file = File(temp.root, path.trimStart('/'))
        file.parentFile.mkdirs()
        file.writeText(value)
        return file
    }

    private fun tree(withIdleTimer: Boolean = true): FileSysfs {
        node("sys/class/kgsl/kgsl-3d0/min_pwrlevel", "4")
        node("sys/class/kgsl/kgsl-3d0/max_pwrlevel", "0")
        node("sys/class/kgsl/kgsl-3d0/force_clk_on", "0")
        node("sys/class/kgsl/kgsl-3d0/force_bus_on", "0")
        node("sys/class/kgsl/kgsl-3d0/force_rail_on", "0")
        node("sys/class/kgsl/kgsl-3d0/force_no_nap", "0")
        if (withIdleTimer) node("sys/class/kgsl/kgsl-3d0/idle_timer", "128")
        node("sys/class/kgsl/kgsl-3d0/devfreq/governor", "msm-adreno-tz")
        node("proc/sys/vm/max_map_count", "65530")
        for ((policy, capacity) in listOf(0 to 1024, 1 to 512)) {
            node("sys/devices/system/cpu/cpufreq/policy$policy/related_cpus", "$policy")
            node("sys/devices/system/cpu/cpufreq/policy$policy/cpuinfo_max_freq", "2800000")
            node("sys/devices/system/cpu/cpufreq/policy$policy/scaling_max_freq", "2400000")
            node("sys/devices/system/cpu/cpufreq/policy$policy/scaling_min_freq", "600000")
            node("sys/devices/system/cpu/cpufreq/policy$policy/scaling_governor", "schedutil")
            node("sys/devices/system/cpu/cpu$policy/cpu_capacity", capacity.toString())
        }
        return FileSysfs(temp.root)
    }

    private fun read(path: String): String = File(temp.root, path.trimStart('/')).readText()

    @Test
    fun appliesTheProfileThenRestoresEveryValue() {
        val sysfs = tree()
        val before = mapOf(
            "sys/class/kgsl/kgsl-3d0/min_pwrlevel" to read("sys/class/kgsl/kgsl-3d0/min_pwrlevel"),
            "sys/class/kgsl/kgsl-3d0/force_clk_on" to read("sys/class/kgsl/kgsl-3d0/force_clk_on"),
            "proc/sys/vm/max_map_count" to read("proc/sys/vm/max_map_count"),
            "sys/devices/system/cpu/cpufreq/policy0/scaling_governor" to read("sys/devices/system/cpu/cpufreq/policy0/scaling_governor"),
            "sys/devices/system/cpu/cpufreq/policy0/scaling_max_freq" to read("sys/devices/system/cpu/cpufreq/policy0/scaling_max_freq"),
        )
        val plan = WoWPerfPlan.apply(sysfs, WoWPerfPlan.Mode.BALANCED, appPid = 42, now = 7L)

        assertEquals("0", read("sys/class/kgsl/kgsl-3d0/min_pwrlevel"))
        assertEquals("1", read("sys/class/kgsl/kgsl-3d0/force_clk_on"))
        assertEquals("performance", read("sys/devices/system/cpu/cpufreq/policy0/scaling_governor"))
        assertEquals("2800000", read("sys/devices/system/cpu/cpufreq/policy0/scaling_max_freq"))
        assertEquals(WoWPerfPlan.MAX_MAP_VALUE, read("proc/sys/vm/max_map_count"))
        // Only the capacity cluster is forced; the little cores keep schedutil.
        assertEquals("schedutil", read("sys/devices/system/cpu/cpufreq/policy1/scaling_governor"))
        assertTrue(plan.writes.any { it.path.endsWith("force_no_nap") })
        assertEquals(42, plan.baseline.appPid)

        val failures = WoWPerfPlan.restore(sysfs, plan.baseline)
        assertTrue(failures.toString(), failures.isEmpty())
        for ((path, value) in before) assertEquals(path, value, read(path))
        assertEquals("0", read("sys/class/kgsl/kgsl-3d0/force_bus_on"))
        assertEquals("65530", read("proc/sys/vm/max_map_count"))
    }

    @Test
    fun missingNodesAreSkippedNotFatal() {
        val sysfs = tree(withIdleTimer = false)
        val plan = WoWPerfPlan.apply(sysfs, WoWPerfPlan.Mode.BALANCED, appPid = 1)
        assertTrue(plan.skipped.any { it.endsWith("idle_timer") })
        assertFalse(File(temp.root, "sys/class/kgsl/kgsl-3d0/idle_timer").exists())
        assertEquals("0", read("sys/class/kgsl/kgsl-3d0/min_pwrlevel"))
    }

    @Test
    fun maxModeOnlyForcesGpuCeilingWhenTheNodeExists() {
        val sysfs = tree()
        val plan = WoWPerfPlan.apply(sysfs, WoWPerfPlan.Mode.MAX, appPid = 1)
        assertTrue(plan.writes.any { it.path.endsWith("max_pwrlevel") && it.value == "0" })
        File(temp.root, "sys/class/kgsl/kgsl-3d0/max_pwrlevel").delete()
        val balanced = WoWPerfPlan.apply(tree(), WoWPerfPlan.Mode.BALANCED, appPid = 1)
        assertFalse(balanced.writes.any { it.path.endsWith("max_pwrlevel") })
    }

    @Test
    fun anEmptyDeviceYieldsAnEmptyBaselineInsteadOfThrowing() {
        val empty = FileSysfs(temp.newFolder("bare"))
        val plan = WoWPerfPlan.apply(empty, WoWPerfPlan.Mode.MAX, appPid = 9)
        assertTrue(plan.baseline.entries.isEmpty())
        assertTrue(plan.writes.isEmpty())
        assertTrue(WoWPerfPlan.restore(empty, plan.baseline).isEmpty())
    }

    @Test
    fun scriptsQuoteValuesAndWatchThePid() {
        val baseline = PerfBaseline(1L, 77, listOf(PerfBaselineEntry("/a/b", "120"), PerfBaselineEntry("/a/c", "it's")))
        val restore = WoWPerfPlan.restoreScript(baseline)
        assertTrue(restore.contains("echo '120' > '/a/b'"))
        assertTrue(restore.contains("echo 'it'\\''s' > '/a/c'"))
        val watchdog = WoWPerfPlan.watchdogScript("/data/local/tmp/r.sh", 77)
        assertTrue(watchdog.contains("while kill -0 77"))
        assertTrue(watchdog.contains("sh '/data/local/tmp/r.sh'"))
    }
}
