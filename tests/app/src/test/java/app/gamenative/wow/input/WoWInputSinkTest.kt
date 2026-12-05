package app.gamenative.wow.input

import com.winlator.inputcontrols.GamepadState
import com.winlator.xserver.Pointer
import com.winlator.xserver.XKeycode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WoWInputSinkTest {

    private fun sink(
        commands: MutableList<InputCommand> = mutableListOf(),
    ) = WoWInputSink(
        xServer = { null },
        winHandler = { null },
        onKeyboard = { commands += InputCommand.KEYBOARD },
        onMenu = { commands += InputCommand.MENU },
        onQuickAccess = { commands += InputCommand.QUICK_ACCESS },
    )

    @Test
    fun evdevCodesMapToXKeycodesThroughTheEightOffset() {
        assertEquals(XKeycode.KEY_A, WoWInputSink.keycodeFor(30))
        assertEquals(XKeycode.KEY_W, WoWInputSink.keycodeFor(17))
        assertEquals(XKeycode.KEY_SPACE, WoWInputSink.keycodeFor(57))
        assertEquals(XKeycode.KEY_ESC, WoWInputSink.keycodeFor(1))
        assertEquals(XKeycode.KEY_1, WoWInputSink.keycodeFor(2))
        assertNull(WoWInputSink.keycodeFor(-1))
    }

    @Test
    fun pointerButtonsFollowEvdev() {
        assertEquals(Pointer.Button.BUTTON_LEFT, WoWInputSink.pointerButtonFor(272))
        assertEquals(Pointer.Button.BUTTON_RIGHT, WoWInputSink.pointerButtonFor(273))
        assertEquals(Pointer.Button.BUTTON_MIDDLE, WoWInputSink.pointerButtonFor(274))
        assertNull(WoWInputSink.pointerButtonFor(275))
    }

    @Test
    fun padStateProjectsOntoGameNativeButtonOrder() {
        val pad = PadState().apply {
            press(PadState.A, true)
            press(PadState.START, true)
            up = true
            leftTrigger = 0.5f
            leftX = 0.25f
        }
        val state: GamepadState = pad.toGamepadState()
        assertTrue(state.isPressed(PadState.A))
        assertTrue(state.isPressed(PadState.START))
        assertEquals(true, state.dpad[0])
        assertEquals(0.5f, state.triggerL, 0.001f)
        assertEquals(0.25f, state.thumbLX, 0.001f)
        assertTrue(!state.isPressed(PadState.B))
    }

    @Test
    fun commandsReachTheHostAndAMissingXServerIsHarmless() {
        val seen = mutableListOf<InputCommand>()
        val target = sink(seen)
        target.command(InputCommand.KEYBOARD)
        target.command(InputCommand.MENU)
        target.command(InputCommand.QUICK_ACCESS)
        assertEquals(listOf(InputCommand.KEYBOARD, InputCommand.MENU, InputCommand.QUICK_ACCESS), seen)

        // No X server / WinHandler: every injection must be dropped without throwing.
        target.key(30, true)
        target.key(30, false)
        target.button(272, true)
        target.pointer(1.5f, -2f)
        target.scroll(1)
        target.pad(GamepadState())
    }
}
