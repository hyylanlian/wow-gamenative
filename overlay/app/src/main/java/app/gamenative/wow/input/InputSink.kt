package app.gamenative.wow.input

import com.winlator.inputcontrols.GamepadState

/**
 * Transport boundary for the on-screen input layer.
 *
 * The layout engine, router and editor only ever talk to this interface. The host application
 * supplies the implementation (XServer key/mouse injection plus the WinHandler/evshim pad path).
 */
interface InputSink {
    fun key(evdevCode: Int, down: Boolean)
    fun button(evdevCode: Int, down: Boolean)
    fun pointer(dx: Float, dy: Float)
    fun scroll(steps: Int, horizontal: Boolean = false)
    fun pad(state: GamepadState)
    fun command(command: InputCommand)
}

/** Host actions that cannot be expressed as a key, button, pointer or pad report. */
enum class InputCommand { KEYBOARD, MENU, QUICK_ACCESS }

/**
 * Projects the touch pad model onto GameNative's virtual gamepad state.
 *
 * Button indices follow [PadState] (A=0 … R3=9, GUIDE=12, QAM=13), which is exactly the
 * index order `GamepadState.setPressed` assumes.
 */
fun PadState.toGamepadState(): GamepadState {
    val state = GamepadState()
    state.thumbLX = leftX
    state.thumbLY = leftY
    state.thumbRX = rightX
    state.thumbRY = rightY
    state.triggerL = leftTrigger
    state.triggerR = rightTrigger
    state.dpad[0] = up
    state.dpad[1] = right
    state.dpad[2] = down
    state.dpad[3] = left
    for (index in 0..13) if (isDown(index)) state.setPressed(index, true)
    return state
}
