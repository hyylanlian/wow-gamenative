package app.gamenative.utils

import android.content.Context
import android.os.Environment
import android.util.Log
import timber.log.Timber
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Crash/run diagnostics that survive the process. Writes to Download/wow-run.log (plus the app's
 * external files dir when Download is not writable). Native or Java crashes both leave the last
 * milestone; uncaught Java throwables get their own wow-crash-*.txt.
 */
object WowRunLog {
    private const val TAG = "WowRunLog"
    private const val MAX_RING = 400
    private val lock = Any()
    private val ring = ArrayDeque<String>()
    private var targets: List<File> = emptyList()
    @Volatile private var installed = false

    fun install(context: Context) {
        if (installed) return
        synchronized(lock) {
            if (installed) return
            installed = true
            val app = context.applicationContext
            val downloads = runCatching {
                File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "wow-run.log")
            }.getOrNull()
            val ext = app.getExternalFilesDir(null)?.let { File(it, "wow-run.log") }
            targets = listOfNotNull(downloads, ext).filter { canWrite(it) }
            targets.forEach { runCatching { it.writeText("") } }
            val vn = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()
            append("=== WoW run started ${timestamp()} build=offline-seed-2 version=$vn ===")
        }
        Timber.plant(object : Timber.DebugTree() {
            override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
                super.log(priority, tag, message, t)
                if (priority >= Log.INFO) {
                    val line = "${timestamp()} ${tag ?: "?"}: $message"
                    append(if (t == null) line else line + "\n" + Log.getStackTraceString(t))
                }
            }
        })
        Thread {
            copyCrashHandlerReports(context.applicationContext)
            captureSystemCrash(context.applicationContext)
            captureExitReasons(context.applicationContext)
        }.apply { isDaemon = true }.start()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        // Always outermost: CrashHandler's own save can throw, which would skip any handler installed
        // below it (this was the reason early crashes left no report at all).
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            append("FATAL in ${thread.name}: ${Log.getStackTraceString(throwable)}")
            writeCrashFiles(throwable)
            previous?.uncaughtException(thread, throwable)
        }
    }

    private var guestLog: File? = null

    fun startGuestLog(context: Context) {
        val download = runCatching { Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS) }.getOrNull() ?: return
        guestLog = File(download, "wow-guest.log").also { runCatching { it.writeText("") } }
    }

    fun appendGuest(line: String) {
        val file = guestLog ?: return
        runCatching {
            if (file.length() < 4L * 1024 * 1024) file.appendText(line + "\n")
        }
    }

    fun append(line: String) {
        synchronized(lock) {
            ring.addLast(line)
            while (ring.size > MAX_RING) ring.removeFirst()
            for (file in targets) runCatching { file.appendText(line + "\n") }
        }
    }

    private fun canWrite(file: File): Boolean = runCatching {
        file.parentFile?.mkdirs()
        file.appendText("")
        true
    }.getOrDefault(false)

    /** CrashHandler writes into the app's external files dir; mirror those into Download. */
    private fun copyCrashHandlerReports(context: Context) {
        val src = File(context.getExternalFilesDir(null), "crash_logs")
        val download = runCatching { Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS) }.getOrNull() ?: return
        src.listFiles()?.forEach { file ->
            runCatching {
                file.copyTo(File(download, "wow-crashhandler-${file.name}"), overwrite = true)
                append("crashhandler report copied: ${file.name}")
            }
        }
    }

    /** ApplicationExitInfo is readable for our own package and carries the native trace on API 30+. */
    private fun captureExitReasons(context: Context) {
        val am = context.getSystemService(android.app.ActivityManager::class.java) ?: return
        val report = StringBuilder()
        runCatching {
            @Suppress("DEPRECATION")
            for (info in am.getHistoricalProcessExitReasons(context.packageName, 0, 5)) {
                report.append("time=").append(info.timestamp).append(" reason=").append(info.reason)
                    .append(" desc=").append(info.description).append('\n')
                runCatching {
                    info.traceInputStream?.bufferedReader()?.use { report.append(it.readText()).append('\n') }
                }
                report.append("---\n")
            }
        }.onFailure { report.append("exit reasons unavailable: ").append(it).append('\n') }
        val text = report.toString()
        if (text.isBlank()) return
        for (dir in listOfNotNull(
            runCatching { Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS) }.getOrNull(),
            context.getExternalFilesDir(null),
        )) {
            runCatching { File(dir, "wow-last-exit.txt").writeText(text) }
        }
    }

    /** Best effort: after a native crash the crash buffer usually survives; keep it next to the run log. */
    private fun captureSystemCrash(context: Context) {
        val dirs = listOfNotNull(
            runCatching { Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS) }.getOrNull(),
            context.getExternalFilesDir(null),
        )
        val cmds = listOf(
            "logcat -d -b crash -t 1500",
            "logcat -d -t 800 --pid=" + android.os.Process.myPid(),
        )
        for (dir in dirs) {
            if (!canWrite(File(dir, "probe"))) continue
            val out = StringBuilder()
            for (cmd in cmds) {
                runCatching {
                    val p = Runtime.getRuntime().exec(cmd)
                    p.inputStream.bufferedReader().use { out.append("$ $cmd\n").append(it.readText()).append('\n') }
                    p.waitFor()
                }.onFailure { out.append("$ $cmd -> ${it.message}\n") }
            }
            runCatching { File(dir, "wow-logcat.txt").writeText(out.toString()) }
        }
    }

    private fun writeCrashFiles(throwable: Throwable) {
        val report = buildString {
            appendLine("Timestamp: ${timestamp()}")
            appendLine("App: app.wowforever")
            appendLine("Device: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}, Android ${android.os.Build.VERSION.RELEASE} (SDK ${android.os.Build.VERSION.SDK_INT})")
            appendLine()
            appendLine("---------- last ${ring.size} log lines ----------")
            ring.forEach { appendLine(it) }
            appendLine()
            appendLine("---------- stack ----------")
            appendLine(Log.getStackTraceString(throwable))
        }
        val name = "wow-crash-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())}.txt"
        val dirs = buildList {
            runCatching { add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)) }
        }
        for (dir in dirs) runCatching { dir.mkdirs(); File(dir, name).writeText(report) }
    }

    private fun timestamp(): String = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
}
