package app.gamenative.ui.screen.xserver

import com.winlator.container.Container
import com.winlator.core.FileUtils
import java.io.File

/**
 * Maps a container executable path onto the host file it names and decides whether the client is
 * already the machine's own architecture (Aarch64 PE) so Wine can exec it directly instead of
 * routing the call through winhandler.exe's x86 shim.
 */
object DirectLaunch {

    /** Host file for a Windows path such as `G:\_forever_\Wow-ARM64.exe`, or null when it does not resolve. */
    fun hostFile(container: Container, windowsPath: String): File? {
        if (windowsPath.length < 4) return null
        val drive = windowsPath.substring(0, 1)
        if (!windowsPath.substring(1, 3).equals(":\\", ignoreCase = true) &&
            !windowsPath.substring(1, 3).equals(":/", ignoreCase = true)
        ) {
            return null
        }
        var root: String? = null
        for (entry in Container.drivesIterator(container.drives)) {
            if (entry[0].equals(drive, ignoreCase = true)) {
                root = entry[1]
                break
            }
        }
        if (root.isNullOrBlank()) return null
        val relative = windowsPath.substring(3).replace('\\', '/').trimStart('/')
        val file = File(root, relative)
        return if (file.isFile) file else null
    }

    fun isArm64(container: Container, windowsPath: String): Boolean =
        hostFile(container, windowsPath)?.let { PeMachine.isArm64(it) } == true

    /**
     * Guest command line for an ARM64 client: the host path (Wine converts it to a Z: path) and the
     * executable's own directory as the working dir. Null when the path is not one.
     */
    fun directCommand(container: Container, windowsPath: String): String? {
        val file = hostFile(container, windowsPath) ?: return null
        if (!PeMachine.isArm64(file)) return null
        FileUtils.chmod(file, 0b111101101)
        return "\"" + file.absolutePath + "\""
    }
}
