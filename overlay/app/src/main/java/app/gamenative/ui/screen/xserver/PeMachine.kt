package app.gamenative.ui.screen.xserver

import java.io.File

/**
 * Reads a PE file's machine field. Only the DOS/NT headers are touched, so a multi-hundred-MB
 * client executable costs four seeks instead of a full read.
 */
object PeMachine {

    const val MACHINE_ARM64 = 0xAA64
    const val MACHINE_AMD64 = 0x8664
    const val MACHINE_I386 = 0x014C

    /** True when the file is a PE32+ Aarch64 image. Unreadable or truncated files answer false. */
    fun isArm64(file: File): Boolean = machine(file) == MACHINE_ARM64

    fun machine(file: File): Int? {
        if (!file.isFile || file.length() < 0x40) return null
        return runCatching {
            file.inputStream().buffered().use { stream ->
                val dos = ByteArray(0x40)
                if (stream.readFully(dos) != dos.size) return null
                if (dos[0] != 'M'.code.toByte() || dos[1] != 'Z'.code.toByte()) return null
                val peOffset = readIntLe(dos, 0x3C).toLong()
                if (peOffset < 0x40 || peOffset + 6 > file.length()) return null
                // The DOS header is already consumed; the NT header starts at e_lfanew.
                stream.skipFully(peOffset - 0x40)
                val nt = ByteArray(6)
                if (stream.readFully(nt) != nt.size) return null
                if (nt[0] != 'P'.code.toByte() || nt[1] != 'E'.code.toByte() || nt[2] != 0.toByte() || nt[3] != 0.toByte()) return null
                (nt[4].toInt() and 0xFF) or ((nt[5].toInt() and 0xFF) shl 8)
            }
        }.getOrNull()
    }

    private fun readIntLe(bytes: ByteArray, at: Int): Int =
        (bytes[at].toInt() and 0xFF) or
            ((bytes[at + 1].toInt() and 0xFF) shl 8) or
            ((bytes[at + 2].toInt() and 0xFF) shl 16) or
            ((bytes[at + 3].toInt() and 0xFF) shl 24)

    private fun java.io.InputStream.readFully(target: ByteArray): Int {
        var filled = 0
        while (filled < target.size) {
            val read = read(target, filled, target.size - filled)
            if (read <= 0) break
            filled += read
        }
        return filled
    }

    private fun java.io.InputStream.skipFully(count: Long) {
        var left = count
        while (left > 0) {
            val skipped = skip(left)
            if (skipped <= 0) {
                if (read() < 0) return
                left -= 1
            } else {
                left -= skipped
            }
        }
    }
}
