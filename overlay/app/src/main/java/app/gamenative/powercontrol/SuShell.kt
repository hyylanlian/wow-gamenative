package app.gamenative.powercontrol

import timber.log.Timber
import java.io.BufferedWriter
import java.io.File
import java.io.OutputStreamWriter
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Root channel over Magisk's `su`. One persistent shell process, one command at a time, and a marker
 * line that tells a finished command from a slow one. Never call [checkRoot] on the main thread.
 */
class SuShell private constructor(
    private val commandTimeoutMs: Long = DEFAULT_TIMEOUT_MS,
    private val processFactory: () -> Process = { ProcessBuilder("su").redirectErrorStream(true).start() },
) : PrivilegedShell {

    companion object {
        private const val TAG = "SuShell"
        const val MARKER = "__WOW_END__"
        const val DEFAULT_TIMEOUT_MS = 10_000L
        const val ROOT_CHECK_TIMEOUT_MS = 5_000L
        private val cache = java.util.concurrent.atomic.AtomicReference<Boolean?>(null)

        /** Cached answer of the last probe. Cheap enough for any thread, triggers no process. */
        fun knownRoot(): Boolean? = cache.get()

        /**
         * Probes `su -c id`, accepting only uid=0. Blocking: call it from a worker thread.
         */
        fun checkRoot(): Boolean {
            val rooted = runCatching {
                val process = ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start()
                try {
                    if (!process.waitFor(ROOT_CHECK_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
                        process.destroyForcibly()
                        return@runCatching false
                    }
                    val output = process.inputStream.bufferedReader().use { it.readText() }
                    process.exitValue() == 0 && Regex("uid=0\\b").containsMatchIn(output)
                } finally {
                    process.destroy()
                }
            }.getOrElse {
                Timber.tag(TAG).i("su not available: %s", it.message)
                false
            }
            cache.set(rooted)
            return rooted
        }

        fun create(): SuShell = SuShell()

        /** Builds a shell around a fake process, for unit tests only. */
        internal fun forTest(timeoutMs: Long, factory: () -> Process): SuShell = SuShell(timeoutMs, factory)
    }

    private val lock = Object()
    private val alive = AtomicBoolean(true)
    private var process: Process? = null
    private var writer: BufferedWriter? = null
    private var lines: LinkedBlockingQueue<String>? = null
    private var readerThread: Thread? = null

    override fun execute(command: String): Result<String?> = synchronized(lock) {
        if (!alive.get()) return Result.failure(IllegalStateException("SuShell is closed"))
        val shell = ensureProcess() ?: return Result.failure(IllegalStateException("su could not be started"))
        val queue = lines ?: return Result.failure(IllegalStateException("su reader is gone"))
        return try {
            val out = writer ?: return Result.failure(IllegalStateException("su stream is gone"))
            // Drain anything a previous timed-out command left behind.
            queue.clear()
            val marker = MARKER + " " + System.nanoTime()
            out.write("$command\n")
            out.write("echo $marker\n")
            out.flush()

            val collected = StringBuilder()
            val deadline = System.currentTimeMillis() + commandTimeoutMs
            var exitCode: Int? = null
            while (true) {
                val left = deadline - System.currentTimeMillis()
                if (left <= 0) {
                    Timber.tag(TAG).w("su command timed out after %d ms: %s", commandTimeoutMs, command)
                    closeProcess()
                    return Result.failure(java.util.concurrent.TimeoutException("su command timed out"))
                }
                val line = queue.poll(left, TimeUnit.MILLISECONDS) ?: continue
                val at = line.indexOf(marker)
                if (at >= 0) {
                    // Anything after the marker on the same line is noise; the exit code follows it.
                    if (at > 0) collected.append(line.substring(0, at)).append('\n')
                    exitCode = line.substring(at + marker.length).trim().trimStart(';').trim().toIntOrNull() ?: 0
                    break
                }
                collected.append(line).append('\n')
            }
            if (exitCode != null && exitCode != 0) {
                Result.failure(IllegalStateException("su exit $exitCode: $command"))
            } else {
                Result.success(collected.toString().trimEnd('\n'))
            }
        } catch (error: Exception) {
            closeProcess()
            Result.failure(error)
        }
    }

    private fun ensureProcess(): Process? {
        process?.let { if (it.isAlive) return it }
        closeProcess()
        return runCatching {
            val started = processFactory()
            val queue = LinkedBlockingQueue<String>()
            val reader = Thread({
                val input = started.inputStream.bufferedReader()
                try {
                    while (true) {
                        val line = input.readLine() ?: break
                        queue.offer(line)
                    }
                } catch (_: Exception) {
                } finally {
                    runCatching { input.close() }
                }
            }, "SuShell-Reader").apply { isDaemon = true }
            reader.start()
            process = started
            writer = BufferedWriter(OutputStreamWriter(started.outputStream))
            lines = queue
            readerThread = reader
            Timber.tag(TAG).i("su shell started")
            started
        }.onFailure { Timber.tag(TAG).w(it, "could not start su shell") }.getOrNull()
    }

    private fun closeProcess() {
        runCatching { writer?.close() }
        runCatching { process?.destroyForcibly() }
        writer = null
        process = null
        lines = null
        readerThread = null
    }

    override fun close() {
        synchronized(lock) {
            alive.set(false)
            closeProcess()
        }
    }

    /** Test seam: whether the shell currently holds a live process. */
    internal fun hasLiveProcess(): Boolean = process?.isAlive == true
}

/** Command channel over the PServer binder, for AYN/Retroid devices without Magisk su. */
class PServerShell : PrivilegedShell {

    private var binder: android.os.IBinder? = null

    override fun execute(command: String): Result<String?> {
        val target = binderAlive() ?: return Result.failure(IllegalStateException("PServer binder unavailable"))
        val data = android.os.Parcel.obtain()
        val reply = android.os.Parcel.obtain()
        return try {
            data.writeStringArray(arrayOf(command, "1"))
            target.transact(0, data, reply, 0)
            val bytes = reply.createByteArray()
            val text = bytes?.toString(Charsets.UTF_8)?.trim()?.let { if (it == "null") null else it }
            Result.success(text)
        } catch (error: Exception) {
            binder = null
            Result.failure(error)
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun binderAlive(): android.os.IBinder? {
        binder?.let { if (it.isBinderAlive) return it }
        val found = runCatching {
            val manager = Class.forName("android.os.ServiceManager")
            val getService = manager.getDeclaredMethod("getService", String::class.java)
            getService.invoke(manager, "PServerBinder") as? android.os.IBinder
        }.getOrNull()
        binder = found
        return found
    }

    override fun close() {
        binder = null
    }
}

/** Files a root-side helper writes must be readable by the shell user too. */
internal fun File.prepareRootScript(): File {
    setReadable(true, false)
    setExecutable(true, false)
    return this
}

/** Keeps `su` input free of a shell's own quoting rules when the path itself holds quotes. */
internal fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"
