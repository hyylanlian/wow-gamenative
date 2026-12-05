package app.gamenative.wow.input

/**
 * Merges pad state contributed by several on-screen elements into one GamepadState report.
 *
 * DroidDeck fed this through its fake-input bridge; here the merged state goes straight to
 * [InputSink.pad].
 */
internal class SurfacePadBus(private val sink: InputSink) {
    private val states = LinkedHashMap<Any, PadState>()

    fun apply(owner: Any, mutation: (PadState) -> Unit) {
        val state = states.getOrPut(owner) { PadState() }
        mutation(state)
        emit()
    }

    fun release(owner: Any) {
        if (states.remove(owner) != null) emit()
    }

    fun clear() {
        if (states.isEmpty()) return
        states.values.forEach { it.clear() }
        emit()
    }

    private fun emit() {
        val merged = PadState()
        for (state in states.values) merged.merge(state)
        sink.pad(merged.toGamepadState())
    }
}

class InputSurfaceSource internal constructor(
    private val sink: InputSink,
    private val router: InputRouter?,
    private val pads: SurfacePadBus,
    private val role: InputRole,
    val element: InputSurfaceElement,
) {
    private val route = router?.channel(role, element.control, element = element)
    private val clickOwner = Any()
    private val clickRoute = if (element.hasClick) router?.channel(role, InputControl.A, element = element, elementClick = true) else null
    private val gestureWheel = if (element.mouseGestures) router?.channel(role, InputControl.RIGHT_PAD, fixedAction = InputAction.Scroll()) else null
    private val gestureRight = if (element.mouseGestures) router?.channel(role, InputControl.A, fixedAction = InputAction.MouseButton(273)) else null
    private val gestureMiddle = if (element.mouseGestures) router?.channel(role, InputControl.A, fixedAction = InputAction.MouseButton(274)) else null
    val mouseGestures get() = element.mouseGestures && route?.action is InputAction.Pointer
    val directions get() = route?.action as? InputAction.Directions

    fun gestureContact(touching: Boolean) { if (!closed) route?.update(0f, 0f, touching) }
    fun pointerDelta(dx: Float, dy: Float) {
        if (closed) return
        val timing = InputTiming.begin()
        route?.pointerDelta(dx, dy)
        InputTiming.end(timing)
    }
    fun gestureWheel(steps: Int) { if (!closed && route?.acceptsPointerGesture() == true) gestureWheel?.wheelSteps(steps) }
    fun gestureButton(code: Int, down: Boolean) {
        if (closed || down && route?.acceptsPointerGesture() != true) return
        when (code) {
            272 -> click(down)
            273 -> gestureRight?.update(if (down) 1f else 0f)
            274 -> gestureMiddle?.update(if (down) 1f else 0f)
        }
    }

    private var nativePad = false
    private var clickPad = false
    private var closed = false
    private var fingerDown = false
    private var latchBlocked = false
    var latched = false
        private set
    var onStateChanged: () -> Unit = {}
    private fun resetLatch() { latched = false; latchBlocked = fingerDown; onStateChanged() }
    private val snapshot: () -> Unit = { releaseNative(); resetLatch(); if (element.toggle) route?.release() }

    init { router?.beforeProfileChange(snapshot) }

    fun update(value: Float, y: Float = 0f, touching: Boolean = false) {
        if (closed) return
        val timing = InputTiming.begin()
        val x = if (element.toggle && route?.action !is InputAction.Command && route?.action !is InputAction.Disabled) {
            val down = value > .5f
            if (!down) latchBlocked = false
            if (down && !fingerDown && !latchBlocked) latched = !latched
            fingerDown = down
            if (latched) 1f else 0f
        } else value
        val target = if (router == null) element.control else route?.update(x, y, touching)
        val toPad = target?.isPad == true
        if (toPad || nativePad) pads.apply(this) { state ->
            state.clear()
            if (toPad) {
                if (element.kind == InputElementKind.DPAD) {
                    state.up = y < -.5f; state.down = y > .5f; state.left = x < -.5f; state.right = x > .5f
                } else state.add(target!!, x, y)
            }
        }
        if (!toPad && nativePad) pads.apply(this) { it.clear() }
        if (target != null && !target.isPad) nativeTarget(target, x > .5f)
        nativePad = toPad
        if (element.toggle) onStateChanged()
        InputTiming.end(timing)
    }

    fun cancel() {
        if (closed) return
        route?.takeIf { it.action is InputAction.Command }?.release()
        update(0f)
    }

    fun click(down: Boolean) {
        if (closed) return
        val timing = InputTiming.begin()
        val target = if (router == null) when (element.control) { InputControl.LS -> InputControl.L3; InputControl.RS -> InputControl.R3; else -> null }
            else clickRoute?.update(if (down) 1f else 0f)
        val toPad = target?.isPad == true
        if (toPad || clickPad) pads.apply(clickOwner) { state ->
            state.clear()
            if (toPad && down) state.add(target!!, 1f)
        }
        if (!toPad && target != null) nativeTarget(target, down)
        clickPad = toPad
        InputTiming.end(timing)
    }

    /**
     * Maps a native (pass-through) target that has no pad representation in this app.
     * Trackpad clicks become real mouse buttons; GUIDE/QAM become host commands.
     * Deck-only rear buttons (L4/L5/R4/R5) have no GameNative equivalent and are dropped.
     */
    private fun nativeTarget(target: InputControl, down: Boolean) {
        when (target) {
            InputControl.LEFT_CLICK -> sink.button(272, down)
            InputControl.RIGHT_CLICK -> sink.button(273, down)
            InputControl.GUIDE -> if (down) sink.command(InputCommand.MENU)
            InputControl.QAM -> if (down) sink.command(InputCommand.QUICK_ACCESS)
            else -> Unit
        }
    }

    private fun releaseNative() {
        if (nativePad) pads.release(this)
        if (clickPad) pads.release(clickOwner)
        clickPad = false
        nativePad = false
    }

    fun close() {
        if (closed) return
        closed = true
        router?.removeSnapshot(snapshot)
        releaseNative(); resetLatch()
        route?.close(); clickRoute?.close(); gestureWheel?.close(); gestureRight?.close(); gestureMiddle?.close()
    }

    fun release() {
        if (closed) return
        releaseNative(); resetLatch()
        route?.release(); clickRoute?.release(); gestureWheel?.release(); gestureRight?.release(); gestureMiddle?.release()
    }
}
