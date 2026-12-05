package app.gamenative.wow.input

import android.view.MotionEvent
import com.winlator.xserver.Pointer
import com.winlator.xserver.XServer

/**
 * Touches that miss every on-screen element belong to the game, not to the overlay.
 *
 * The ported surface is a full-screen view, so without this the character-select buttons and the
 * game world would never receive a click. Coordinates are mapped from the overlay view to the
 * X server's virtual screen, and a single left button is driven for the primary pointer.
 */
object WoWTouchPassthrough {
    fun forward(server: XServer?, viewWidth: Int, viewHeight: Int, event: MotionEvent) {
        if (server == null || viewWidth <= 0 || viewHeight <= 0 || event.pointerCount == 0) return
        if (event.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE) return
        val screen = server.screenInfo
        val x = (event.getX(0) / viewWidth * screen.width).toInt().coerceIn(0, (screen.width - 1).coerceAtLeast(0))
        val y = (event.getY(0) / viewHeight * screen.height).toInt().coerceIn(0, (screen.height - 1).coerceAtLeast(0))
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                server.injectPointerMove(x, y)
                server.injectPointerButtonPress(Pointer.Button.BUTTON_LEFT)
            }
            MotionEvent.ACTION_MOVE -> server.injectPointerMove(x, y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                server.injectPointerButtonRelease(Pointer.Button.BUTTON_LEFT)
        }
    }
}
