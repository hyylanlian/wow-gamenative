package app.gamenative.powercontrol

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.io.File

/**
 * The extra sysfs work the PServer profiles do not cover: Adreno force flags, the VM map limit and
 * capacity-based governor pinning. Everything goes through [Sysfs], so the same logic runs against
 * real files under su and against a temp tree in tests.
 */
interface Sysfs {
    fun read(path: String): String?
    fun write(path: String, value: String): Boolean
    fun list(dir: String): List<String>
}

@Serializable
data class PerfBaselineEntry(val path: String, val value: String)

@Serializable
data class PerfBaseline(val capturedAt: Long, val appPid: Int, val entries: List<PerfBaselineEntry>)

/** Pure plan + apply/restore, no Android dependency. */
object WoWPerfPlan {

    const val GPU_BASE = "/sys/class/kgsl/kgsl-3d0"
    const val CPU_ROOT = "/sys/devices/system/cpu"
    const val MAX_MAP_PATH = "/proc/sys/vm/max_map_count"
    const val MAX_MAP_VALUE = "1048576"

    enum class Mode { BALANCED, MAX }

    val GPU_FORCE_NODES = listOf(
        "$GPU_BASE/min_pwrlevel" to "0",
        "$GPU_BASE/force_clk_on" to "1",
        "$GPU_BASE/force_bus_on" to "1",
        "$GPU_BASE/force_rail_on" to "1",
        "$GPU_BASE/force_no_nap" to "1",
        "$GPU_BASE/idle_timer" to "0",
    )

    data class Result(
        val baseline: PerfBaseline,
        val writes: List<PerfBaselineEntry>,
        val skipped: List<String>,
        val performanceCores: List<Int>,
    )

    /** Reads the current values, then writes the profile. Missing nodes are skipped, never fatal. */
    fun apply(sysfs: Sysfs, mode: Mode, appPid: Int, now: Long = System.currentTimeMillis()): Result {
        val skipped = mutableListOf<String>()
        val targets = LinkedHashMap<String, String>()

        for ((path, value) in GPU_FORCE_NODES) {
            if (sysfs.read(path) == null) skipped += path else targets[path] = value
        }
        // max_pwrlevel is only forced for a cooled device and only when the node exists.
        if (mode == Mode.MAX && sysfs.read("$GPU_BASE/max_pwrlevel") != null) {
            targets["$GPU_BASE/max_pwrlevel"] = "0"
        }
        if (sysfs.read("$GPU_BASE/devfreq/governor") != null) {
            targets["$GPU_BASE/devfreq/governor"] = "performance"
        }

        val policies = cpuPolicies(sysfs)
        val maxCapacity = policies.map { it.capacity }.maxOrNull() ?: 0
        val performanceCores = mutableListOf<Int>()
        for (policy in policies) {
            if (maxCapacity <= 0 || policy.capacity * 100 < maxCapacity * 75) continue
            performanceCores += policy.cpus
            if (sysfs.read(policy.governorPath) != null) targets[policy.governorPath] = "performance"
            if (sysfs.read(policy.maxFreqPath) != null) targets[policy.maxFreqPath] = policy.maxFreq
        }
        if (sysfs.read(MAX_MAP_PATH) != null) targets[MAX_MAP_PATH] = MAX_MAP_VALUE

        val baselineEntries = targets.keys.mapNotNull { path ->
            sysfs.read(path)?.let { PerfBaselineEntry(path, it) }
        }
        val baseline = PerfBaseline(now, appPid, baselineEntries)

        val writes = mutableListOf<PerfBaselineEntry>()
        for ((path, value) in targets) {
            if (sysfs.write(path, value)) writes += PerfBaselineEntry(path, value) else skipped += path
        }
        return Result(baseline, writes, skipped, performanceCores)
    }

    /** Writes the captured values back; the fan/thermal nodes were never touched. */
    fun restore(sysfs: Sysfs, baseline: PerfBaseline): List<String> {
        val failed = mutableListOf<String>()
        for (entry in baseline.entries.reversed()) {
            if (!sysfs.write(entry.path, entry.value)) failed += entry.path
        }
        return failed
    }

    fun restoreScript(baseline: PerfBaseline): String = buildString {
        appendLine("#!/system/bin/sh")
        for (entry in baseline.entries.reversed()) {
            appendLine("echo ${shellQuote(entry.value)} > ${shellQuote(entry.path)} 2>/dev/null")
        }
        appendLine("rm -f \"\$0\"")
    }

    fun watchdogScript(restoreScriptPath: String, appPid: Int): String =
        "#!/system/bin/sh\n" +
            "while kill -0 $appPid 2>/dev/null; do sleep 5; done\n" +
            "sh ${shellQuote(restoreScriptPath)} >/dev/null 2>&1\n"

    private fun shellQuote(value: String) = "'" + value.replace("'", "'\\''") + "'"

    data class CpuPolicyInfo(
        val policyDir: String,
        val governorPath: String,
        val minFreqPath: String,
        val maxFreqPath: String,
        val cpus: List<Int>,
        val capacity: Long,
        val maxFreq: String,
    )

    fun cpuPolicies(sysfs: Sysfs): List<CpuPolicyInfo> {
        val policyDirs = sysfs.list(CPU_ROOT + "/cpufreq").filter { it.startsWith("policy") }
        return policyDirs.mapNotNull { name ->
            val dir = "$CPU_ROOT/cpufreq/$name"
            val related = sysfs.read("$dir/related_cpus")
                ?.split(' ', ',')?.mapNotNull { it.trim().toIntOrNull() }.orEmpty()
            val capacity = related.firstOrNull()
                ?.let { sysfs.read("$CPU_ROOT/cpu$it/cpu_capacity")?.trim()?.toLongOrNull() }
                ?: return@mapNotNull null
            val maxFreq = sysfs.read("$dir/cpuinfo_max_freq")?.trim() ?: return@mapNotNull null
            CpuPolicyInfo(
                policyDir = dir,
                governorPath = "$dir/scaling_governor",
                minFreqPath = "$dir/scaling_min_freq",
                maxFreqPath = "$dir/scaling_max_freq",
                cpus = related,
                capacity = capacity,
                maxFreq = maxFreq,
            )
        }
    }
}

/** File-backed [Sysfs], used by unit tests and as a fallback for readable nodes. */
class FileSysfs(private val root: File = File("/")) : Sysfs {
    private fun resolve(path: String) = if (root.path == "/") File(path) else File(root, path.trimStart('/'))

    override fun read(path: String): String? = runCatching {
        resolve(path).takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    override fun write(path: String, value: String): Boolean = runCatching {
        val file = resolve(path)
        if (!file.isFile) return false
        file.writeText(value)
        true
    }.getOrDefault(false)

    override fun list(dir: String): List<String> = runCatching {
        resolve(dir).listFiles()?.filter { it.isDirectory }?.map { it.name }.orEmpty()
    }.getOrDefault(emptyList())
}

/** Root-backed [Sysfs] over a [PrivilegedShell]. Batches every write of a step into one shell call. */
class ShellSysfs(private val shell: PrivilegedShell) : Sysfs {
    override fun read(path: String): String? =
        shell.execute("cat ${shellQuote(path)} 2>/dev/null").getOrNull()?.trim()?.takeIf { it.isNotEmpty() }

    override fun write(path: String, value: String): Boolean =
        shell.execute("echo ${shellQuote(value)} > ${shellQuote(path)}").isSuccess

    override fun list(dir: String): List<String> =
        shell.execute("ls ${shellQuote(dir)} 2>/dev/null")
            .getOrNull()
            ?.lineSequence()?.map { it.trim() }?.filter { it.startsWith("policy") }?.toList()
            .orEmpty()

    private fun shellQuote(value: String) = "'" + value.replace("'", "'\\''") + "'"
}

/**
 * Applies the WoW performance profile for a session and makes sure it is undone: on a normal exit, by
 * a root watchdog if the process dies, and by a crash handler best-effort call.
 */
object WoWPerfRuntime {
    private const val TAG = "WoWPerfRuntime"
    private var shell: PrivilegedShell? = null
    private var baseline: PerfBaseline? = null
    private val started = java.util.concurrent.atomic.AtomicBoolean(false)

    fun start(context: Context, mode: WoWPerfPlan.Mode) {
        if (!started.compareAndSet(false, true)) return
        val newShell = SuShell.create()
        shell = newShell
        val plan = WoWPerfPlan.apply(ShellSysfs(newShell), mode, android.os.Process.myPid())
        if (plan.baseline.entries.isEmpty() && plan.writes.isEmpty()) {
            Timber.tag(TAG).w("no controllable node; performance tuning does nothing on this device")
            newShell.close()
            shell = null
            started.set(false)
            return
        }
        baseline = plan.baseline
        persist(context, plan.baseline)
        installWatchdog(context, newShell, plan.baseline)
        if (plan.skipped.isNotEmpty()) Timber.tag(TAG).i("skipped nodes: %s", plan.skipped.joinToString())
        Timber.tag(TAG).i("applied %d nodes, performance cores %s", plan.writes.size, plan.performanceCores)
    }

    fun stop(context: Context? = null) {
        if (!started.compareAndSet(true, false)) return
        val current = baseline
        val currentShell = shell
        shell = null
        baseline = null
        if (current != null && currentShell != null) {
            val failed = WoWPerfPlan.restore(ShellSysfs(currentShell), current)
            if (failed.isNotEmpty()) Timber.tag(TAG).w("could not restore: %s", failed.joinToString())
            runCatching { currentShell.execute("pkill -f 'wow-perf-watchdog' 2>/dev/null; true") }
        }
        runCatching { currentShell?.close() }
        context?.let { File(it.filesDir, BASELINE_FILE).delete() }
    }

    fun isRunning(): Boolean = started.get()

    private const val BASELINE_FILE = "wow-perf-baseline.json"

    private fun persist(context: Context, value: PerfBaseline) {
        runCatching {
            File(context.filesDir, BASELINE_FILE).writeText(Json.encodeToString(PerfBaseline.serializer(), value))
        }.onFailure { Timber.tag(TAG).w(it, "could not persist the baseline") }
    }

    /** Root reads /data/local/tmp even when the app dir is restricted; the script lives there. */
    private fun installWatchdog(context: Context, shell: PrivilegedShell, value: PerfBaseline) {
        runCatching {
            val localDir = File(context.filesDir, "powercontrol").apply { mkdirs() }
            val restore = File(localDir, "wow-perf-restore-${android.os.Process.myPid()}.sh")
            restore.writeText(WoWPerfPlan.restoreScript(value))
            restore.setReadable(true, false)
            val rootRestore = "/data/local/tmp/" + restore.name
            shell.execute("cp ${shellQuote(restore.absolutePath)} $rootRestore && chmod 755 $rootRestore")
            val watchdog = File(localDir, "wow-perf-watchdog-${android.os.Process.myPid()}.sh")
            watchdog.writeText(WoWPerfPlan.watchdogScript(rootRestore, android.os.Process.myPid()))
            val rootWatchdog = "/data/local/tmp/" + watchdog.name
            shell.execute("cp ${shellQuote(watchdog.absolutePath)} $rootWatchdog && chmod 755 $rootWatchdog")
            shell.execute("nohup /system/bin/sh $rootWatchdog >/dev/null 2>&1 & echo \$!")
        }.onFailure { Timber.tag(TAG).w(it, "watchdog install failed; PowerManager.stop still restores") }
    }

    private fun shellQuote(value: String) = "'" + value.replace("'", "'\\''") + "'"
}

/** User choices for the launcher's performance section; read before a launch, written by the UI. */
object WoWPerfSettings {
    private const val PREFS = "wow_perf"
    private const val KEY_MODE = "mode"
    private const val KEY_THERMAL = "thermal_guard"
    private const val KEY_THRESHOLD = "thermal_threshold_c"

    fun mode(context: Context): WoWPerfPlan.Mode =
        if (context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_MODE, null) == "max") {
            WoWPerfPlan.Mode.MAX
        } else {
            WoWPerfPlan.Mode.BALANCED
        }

    fun saveMode(context: Context, mode: WoWPerfPlan.Mode) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_MODE, if (mode == WoWPerfPlan.Mode.MAX) "max" else "balanced").apply()
    }

    fun thermalGuard(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_THERMAL, true)

    fun saveThermalGuard(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_THERMAL, enabled).apply()
    }

    fun threshold(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(KEY_THRESHOLD, ThermalPolicy.DEFAULT_THRESHOLD_C)

    fun saveThreshold(context: Context, celsius: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt(KEY_THRESHOLD, celsius.coerceIn(ThermalPolicy.MIN_THRESHOLD_C, ThermalPolicy.MAX_THRESHOLD_C))
            .apply()
    }
}
