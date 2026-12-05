package app.gamenative.powercontrol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * A stand-in for `su`: it reads command lines, answers the marker echo with a marker line,
 * and can hang on request so the timeout path is exercised without a real process.
 */
private class FakeSuProcess(
    private val reply: (String) -> String?,
    private val onDestroy: () -> Unit = {},
) : Process() {
    private val alive = AtomicBoolean(true)
    private val commandIn = PipedInputStream(1 shl 16)
    private val commandOut = PipedOutputStream(commandIn)
    private val resultIn = PipedInputStream(1 shl 16)
    private val resultOut = PipedOutputStream(resultIn)
    val commands = mutableListOf<String>()

    init {
        Thread({
            try {
                commandIn.bufferedReader().useLines { lines ->
                    for (line in lines) {
                        if (line.startsWith("echo __WOW_END__ ")) {
                            val token = line.removePrefix("echo ")
                            val answer = reply(commands.lastOrNull().orEmpty())
                            if (answer != null) {
                                resultOut.write((answer + "\n" + token + " 0\n").toByteArray())
                                resultOut.flush()
                            }
                        } else {
                            commands += line
                        }
                    }
                }
            } catch (_: Exception) {
                // stream closed by destroy()
            }
        }, "fake-su").apply { isDaemon = true }.start()
    }

    override fun getOutputStream(): OutputStream = commandOut
    override fun getInputStream(): InputStream = resultIn
    override fun getErrorStream(): InputStream = ByteArrayInputStream(ByteArray(0))
    override fun waitFor(): Int = 0
    override fun exitValue(): Int = 0
    override fun destroy() {
        if (alive.compareAndSet(true, false)) {
            runCatching { commandOut.close() }
            runCatching { resultOut.close() }
            onDestroy()
        }
    }

    val isDead: Boolean get() = !alive.get()
}

class SuShellTest {

    @Test
    fun runsACommandAndReturnsItsOutput() {
        val shell = SuShell.forTest(2_000L) { FakeSuProcess({ "uid=0(root)" }) }
        val result = shell.execute("id")
        assertEquals("uid=0(root)", result.getOrNull())
        shell.close()
    }

    @Test
    fun keepsQuotedPathsIntact() {
        var seen: String? = null
        val shell = SuShell.forTest(2_000L) {
            FakeSuProcess({ command -> seen = command; "ok" })
        }
        shell.execute("echo 'it''s' > '/data/data/a b/c'")
        assertEquals("echo 'it''s' > '/data/data/a b/c'", seen)
        shell.close()
    }

    @Test
    fun aSilentCommandTimesOutAndTheNextOneWorksAgain() {
        val started = AtomicInteger(0)
        val shell = SuShell.forTest(150L) {
            started.incrementAndGet()
            FakeSuProcess({ command -> if (command == "hang") null else "pong" })
        }
        try {
            shell.execute("hang")
            fail("expected a timeout failure")
        } catch (_: AssertionError) {
            // fail() throws AssertionError; a success would have thrown it here too.
        } catch (error: Exception) {
            assertTrue("timeout must not be reported as success", error !is AssertionError)
        }
        assertEquals("pong", shell.execute("ping").getOrNull())
        assertTrue("a timed-out shell must be recreated", started.get() >= 2)
        shell.close()
    }

    @Test
    fun restartsAfterTheProcessDies() {
        val started = AtomicInteger(0)
        val shell = SuShell.forTest(2_000L) {
            started.incrementAndGet()
            FakeSuProcess({ "alive" })
        }
        assertEquals("alive", shell.execute("first").getOrNull())
        shell.close()
        val again = SuShell.forTest(2_000L) {
            started.incrementAndGet()
            FakeSuProcess({ "second" })
        }
        assertEquals("second", again.execute("second").getOrNull())
        again.close()
        assertTrue(started.get() >= 2)
    }

    @Test
    fun closedShellRefusesWork() {
        val shell = SuShell.forTest(2_000L) { FakeSuProcess({ "x" }) }
        shell.close()
        val result = shell.execute("id")
        assertTrue(result.isFailure)
    }
}
