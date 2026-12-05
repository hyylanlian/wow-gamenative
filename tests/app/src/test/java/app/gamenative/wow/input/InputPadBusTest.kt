package app.gamenative.wow.input

import com.winlator.inputcontrols.GamepadState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The virtual pad closure: pad-bound elements merge through [SurfacePadBus] into one GamepadState
 * report on the sink, which WoWInputSink forwards to the gamepad_shm/evshim bridge as XInput.
 */
class InputPadBusTest {
    private class RecordingSink : InputSink {
        val pads = mutableListOf<GamepadState>()
        val commands = mutableListOf<InputCommand>()
        override fun key(evdevCode: Int, down: Boolean) {}
        override fun button(evdevCode: Int, down: Boolean) {}
        override fun pointer(dx: Float, dy: Float) {}
        override fun scroll(steps: Int, horizontal: Boolean) {}
        override fun pad(state: GamepadState) { pads += state }
        override fun command(command: InputCommand) { commands += command }
    }

    @Test
    fun stickButtonAndTriggerMergeIntoOnePadReport() {
        val sink = RecordingSink()
        val bus = SurfacePadBus(sink)
        val stick = InputSurfaceSource(sink, null, bus, InputRole.PRIMARY,
            InputSurfaceElement(InputControl.LS, .02f, .17f, .4f, .4f))
        val jump = InputSurfaceSource(sink, null, bus, InputRole.PRIMARY,
            InputSurfaceElement(InputControl.A, .72f, .43f, .12f, .12f))
        val trigger = InputSurfaceSource(sink, null, bus, InputRole.PRIMARY,
            InputSurfaceElement(InputControl.LT, .02f, .02f, .2f, .12f))

        stick.update(.5f, -.25f)
        jump.update(1f)
        trigger.update(.75f)
        val merged = sink.pads.last()
        assertEquals(.5f, merged.thumbLX, 1e-6f)
        assertEquals(-.25f, merged.thumbLY, 1e-6f)
        assertTrue("A must be pressed", merged.isPressed(PadState.A))
        assertEquals(.75f, merged.triggerL, 1e-6f)

        // Releasing clears the merged report.
        jump.update(0f)
        stick.update(0f, 0f)
        trigger.update(0f)
        val cleared = sink.pads.last()
        assertEquals(0f, cleared.thumbLX, 1e-6f)
        assertEquals(0f, cleared.triggerL, 1e-6f)
        assertFalse("A must be released", cleared.isPressed(PadState.A))

        stick.close(); jump.close(); trigger.close()
    }

    @Test
    fun hostCommandsDoNotTouchThePadState() {
        val sink = RecordingSink()
        val router = InputRouter(sink)
        router.setProfile(InputProfile(InputProfile.GAME, bindings = mapOf(
            InputRole.PRIMARY to mapOf(InputControl.QAM to InputAction.Command(InputCommand.QUICK_ACCESS)),
        )))
        val bus = SurfacePadBus(sink)
        val qam = InputSurfaceSource(sink, router, bus, InputRole.PRIMARY,
            InputSurfaceElement(InputControl.QAM, .8f, .9f, .036f, .08f))
        qam.update(1f)
        qam.update(0f)
        assertTrue(sink.pads.isEmpty())
        assertEquals(listOf(InputCommand.QUICK_ACCESS), sink.commands)
        qam.close()
    }
}
