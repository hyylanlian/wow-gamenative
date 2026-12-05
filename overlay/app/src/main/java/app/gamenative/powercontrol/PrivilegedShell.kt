package app.gamenative.powercontrol

/**
 * A root command channel. The power driver only ever needs "run this as root and give me stdout",
 * so the transport (Magisk su, PServer binder) is swappable behind this interface.
 */
interface PrivilegedShell {

    /** Runs [command] as root and returns its combined output, or a failure when it did not run. */
    fun execute(command: String): Result<String?>

    fun close()
}
