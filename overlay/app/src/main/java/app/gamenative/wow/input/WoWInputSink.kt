package app.gamenative.wow.input

import com.winlator.inputcontrols.GamepadState
import com.winlator.winhandler.WinHandler
import com.winlator.xserver.Pointer
import com.winlator.xserver.XKeycode
import com.winlator.xserver.XServer
import timber.log.Timber

/**
 * GameNative's transport for the ported on-screen controls: keys/pointer through the X server,
 * pad reports through the running WinHandler. No second input stack, no fake uinput device.
 */
class WoWInputSink(
    private val xServer: () -> XServer?,
    private val winHandler: () -> WinHandler?,
    private val onKeyboard: () -> Unit = {},
    private val onMenu: () -> Unit = {},
    private val onQuickAccess: () -> Unit = {},
) : InputSink {

    companion object {
        private const val TAG = "WoWInputSink"

        // Linux input-event-codes used by the layout files.
        const val BTN_LEFT = 272
        const val BTN_RIGHT = 273
        const val BTN_MIDDLE = 274
        const val BTN_SIDE = 275
        const val BTN_EXTRA = 276

        /** X keycodes are evdev codes shifted by 8 on this server. */
        fun keycodeFor(evdevCode: Int): XKeycode? {
            if (evdevCode < 0) return null
            val target = (evdevCode + 8) and 0xFF
            return XKeycode.entries.firstOrNull { (it.id.toInt() and 0xFF) == target }
        }

        fun pointerButtonFor(evdevCode: Int): Pointer.Button? = when (evdevCode) {
            BTN_LEFT -> Pointer.Button.BUTTON_LEFT
            BTN_RIGHT -> Pointer.Button.BUTTON_RIGHT
            BTN_MIDDLE -> Pointer.Button.BUTTON_MIDDLE
            else -> null
        }
    }

    private var pendingX = 0f
    private var pendingY = 0f

    override fun key(evdevCode: Int, down: Boolean) {
        val server = xServer() ?: return
        val keycode = keycodeFor(evdevCode)
        if (keycode == null) {
            Timber.tag(TAG).w("no X keycode for evdev %d", evdevCode)
            return
        }
        if (down) Timber.tag(TAG).i("key evdev=%d x=%s", evdevCode, keycode)
        runCatching {
            if (down) server.injectKeyPress(keycode) else server.injectKeyRelease(keycode)
        }.onFailure { Timber.tag(TAG).w(it, "key injection failed for %s", keycode) }
    }

    override fun button(evdevCode: Int, down: Boolean) {
        val button = pointerButtonFor(evdevCode) ?: return
        val server = xServer() ?: return
        runCatching {
            if (down) server.injectPointerButtonPress(button) else server.injectPointerButtonRelease(button)
        }.onFailure { Timber.tag(TAG).w(it, "button injection failed for %s", button) }
    }

    override fun pointer(dx: Float, dy: Float) {
        val server = xServer() ?: return
        // X takes whole pixels; keep the fraction so slow drags are not rounded away.
        pendingX += dx
        pendingY += dy
        val stepX = pendingX.toInt()
        val stepY = pendingY.toInt()
        pendingX -= stepX
        pendingY -= stepY
        if (stepX == 0 && stepY == 0) return
        runCatching { server.injectPointerMoveDelta(stepX, stepY) }
            .onFailure { Timber.tag(TAG).w(it, "pointer move failed") }
    }

    override fun scroll(steps: Int, horizontal: Boolean) {
        if (steps == 0) return
        val server = xServer() ?: return
        val button = if (steps > 0) Pointer.Button.BUTTON_SCROLL_UP else Pointer.Button.BUTTON_SCROLL_DOWN
        val shift = XKeycode.KEY_SHIFT_L
        runCatching {
            if (horizontal) server.injectKeyPress(shift)
            repeat(kotlin.math.abs(steps)) {
                server.injectPointerButtonPress(button)
                server.injectPointerButtonRelease(button)
            }
            if (horizontal) server.injectKeyRelease(shift)
        }.onFailure { Timber.tag(TAG).w(it, "scroll injection failed") }
    }

    override fun pad(state: GamepadState) {
        val handler = winHandler()
        if (handler == null) {
            // The XServerScreen assigns and starts the WinHandler before the surface is created, so
            // this only fires on an abnormal session. Throttled: a stuck stick reports at frame rate.
            if (missingPadWarns < 10) {
                missingPadWarns++
                Timber.tag(TAG).w("winhandler not running; virtual pad report dropped (#%d)", missingPadWarns)
                if (missingPadWarns == 1) app.gamenative.utils.WowRunLog.append("wow input: pad dropped, no winhandler")
            }
            return
        }
        runCatching { handler.sendVirtualGamepadState(state) }
            .onFailure { Timber.tag(TAG).w(it, "virtual pad report failed") }
    }

    private var missingPadWarns = 0

    override fun command(command: InputCommand) {
        Timber.tag(TAG).i("command %s", command)
        when (command) {
            InputCommand.KEYBOARD -> onKeyboard()
            InputCommand.MENU -> onMenu()
            InputCommand.QUICK_ACCESS -> onQuickAccess()
        }
    }

    /** Test seam: last pointer remainder, so tests can assert sub-pixel accumulation. */
    internal fun pendingPointer(): Pair<Float, Float> = pendingX to pendingY
}
