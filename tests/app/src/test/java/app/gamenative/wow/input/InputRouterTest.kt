package app.gamenative.wow.input

import com.winlator.inputcontrols.GamepadState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ported from DroidDeck's router tests, retargeted at the InputSink transport. */
class InputRouterTest {

    private class RecordingSink : InputSink {
        val events = mutableListOf<String>()
        val keys = mutableListOf<Pair<Int, Boolean>>()
        val buttons = mutableListOf<Pair<Int, Boolean>>()
        var lastPad: GamepadState? = null
        var lastDx = 0f
        var lastDy = 0f
        var scroll = 0

        override fun key(evdevCode: Int, down: Boolean) {
            events += "key $evdevCode $down"
            keys += evdevCode to down
        }

        override fun button(evdevCode: Int, down: Boolean) {
            events += "button $evdevCode $down"
            buttons += evdevCode to down
        }

        override fun pointer(dx: Float, dy: Float) {
            lastDx = dx
            lastDy = dy
            events += "pointer $dx $dy"
        }

        override fun scroll(steps: Int, horizontal: Boolean) {
            scroll += steps
            events += "scroll $steps $horizontal"
        }

        override fun pad(state: GamepadState) {
            lastPad = state
            events += "pad"
        }

        override fun command(command: InputCommand) {
            events += "command $command"
        }
    }

    private fun router(sink: RecordingSink) = InputRouter(sink)

    @Test
    fun aKeyChannelEmitsDownThenUp() {
        val sink = RecordingSink()
        val channel = router(sink).channel(InputRole.PRIMARY, InputControl.A, InputAction.Keys(listOf(57)))
        channel.update(1f, 1f, touching = true)
        assertEquals(listOf(57 to true), sink.keys)
        channel.update(0f, 0f, touching = false)
        assertEquals(listOf(57 to true, 57 to false), sink.keys)
    }

    @Test
    fun directionsEmitWasdForTheStick() {
        val sink = RecordingSink()
        val channel = router(sink).channel(
            InputRole.PRIMARY, InputControl.LS,
            InputAction.Directions(up = 17, right = 32, down = 31, left = 30),
        )
        channel.update(0f, -1f)
        assertEquals(17 to true, sink.keys.first())
        channel.update(0f, 1f)
        assertTrue(sink.keys.contains(17 to false))
        assertTrue(sink.keys.contains(31 to true))
    }

    @Test
    fun aTrackpadPointerMovesByTheScaledDelta() {
        val sink = RecordingSink()
        val channel = router(sink).channel(InputRole.PRIMARY, InputControl.RIGHT_PAD, InputAction.Pointer(speed = 900f))
        channel.update(0f, 0f, touching = true)
        channel.update(0.1f, 0f, touching = true)
        assertEquals(90f, sink.lastDx, 0.01f)
        assertEquals(0f, sink.lastDy, 0.01f)
    }

    @Test
    fun aClickChannelEmitsTheMouseButton() {
        val sink = RecordingSink()
        val element = InputSurfaceElement(InputControl.RIGHT_PAD, 0f, 0f, 1f, 1f, id = "wow:look", kind = InputElementKind.TRACKPAD)
        val channel = router(sink).channel(InputRole.PRIMARY, InputControl.RIGHT_PAD, InputAction.MouseButton(272), element, elementClick = true)
        channel.update(0f, 0f, touching = true)
        channel.update(0f, 0f, touching = false)
        assertTrue(sink.buttons.any { it == 272 to true })
        assertTrue(sink.buttons.any { it == 272 to false })
    }

    @Test
    fun wheelStepsReachTheSink() {
        val sink = RecordingSink()
        val channel = router(sink).channel(InputRole.PRIMARY, InputControl.RIGHT_PAD, InputAction.Scroll(speed = 10f))
        channel.wheelSteps(2)
        assertEquals(2, sink.scroll)
    }

    @Test
    fun aCommandFiresOnRelease() {
        val sink = RecordingSink()
        val channel = router(sink).channel(InputRole.PRIMARY, InputControl.QAM, InputAction.Command(InputCommand.QUICK_ACCESS))
        channel.update(1f, 1f, touching = true)
        channel.update(0f, 0f, touching = false)
        assertEquals(listOf("command QUICK_ACCESS"), sink.events)
    }

    @Test
    fun aPadStateIsRoutedThroughTheProfileMapping() {
        val sink = RecordingSink()
        val router = router(sink)
        router.setProfile(
            InputProfile(
                "test",
                bindings = mapOf(InputRole.PRIMARY to mapOf(InputControl.A to InputAction.Keys(listOf(57)))),
            ),
        )
        val pad = router.pad(InputRole.PRIMARY)
        val raw = PadState().apply { press(PadState.A, true) }
        pad.route(raw)
        assertTrue(sink.keys.contains(57 to true))
    }
}
