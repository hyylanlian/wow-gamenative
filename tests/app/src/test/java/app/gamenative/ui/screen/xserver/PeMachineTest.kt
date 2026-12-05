package app.gamenative.ui.screen.xserver

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PeMachineTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun pe(machine: Int, peOffset: Int = 0x80, peSignature: String = "PE\u0000\u0000", truncateAt: Int? = null): File {
        val bytes = ByteArray(maxOf(0x200, peOffset + 8))
        bytes[0] = 'M'.code.toByte()
        bytes[1] = 'Z'.code.toByte()
        bytes[0x3C] = (peOffset and 0xFF).toByte()
        bytes[0x3D] = ((peOffset shr 8) and 0xFF).toByte()
        for (i in peSignature.indices) bytes[peOffset + i] = peSignature[i].code.toByte()
        bytes[peOffset + 4] = (machine and 0xFF).toByte()
        bytes[peOffset + 5] = ((machine shr 8) and 0xFF).toByte()
        val file = temp.newFile()
        val length = truncateAt ?: bytes.size
        file.writeBytes(bytes.copyOfRange(0, length))
        return file
    }

    @Test
    fun arm64MachineIsRecognised() {
        val file = pe(PeMachine.MACHINE_ARM64)
        assertTrue(PeMachine.isArm64(file))
        assertEquals(PeMachine.MACHINE_ARM64, PeMachine.machine(file))
    }

    @Test
    fun amd64IsNotArm64() {
        val file = pe(PeMachine.MACHINE_AMD64)
        assertFalse(PeMachine.isArm64(file))
        assertEquals(PeMachine.MACHINE_AMD64, PeMachine.machine(file))
    }

    @Test
    fun truncatedAndJunkFilesAnswerFalseInsteadOfThrowing() {
        val truncated = pe(PeMachine.MACHINE_ARM64, truncateAt = 0x20)
        assertFalse(PeMachine.isArm64(truncated))
        val junk = temp.newFile().apply { writeBytes(ByteArray(0x100) { 0x41 }) }
        assertFalse(PeMachine.isArm64(junk))
        assertFalse(PeMachine.isArm64(File(temp.root, "missing.exe")))
        assertNull(PeMachine.machine(File(temp.root, "missing.exe")))
    }

    @Test
    fun offsetBeyondFileIsRejected() {
        val file = pe(PeMachine.MACHINE_ARM64, peOffset = 0x1000, truncateAt = 0x200)
        assertFalse(PeMachine.isArm64(file))
    }

    @Test
    fun badSignatureIsRejected() {
        val file = pe(PeMachine.MACHINE_ARM64, peSignature = "PE\u0000\u0001")
        assertFalse(PeMachine.isArm64(file))
    }
}
