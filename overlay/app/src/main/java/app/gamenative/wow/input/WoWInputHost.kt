package app.gamenative.wow.input

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Environment
import app.gamenative.PrefManager
import com.winlator.inputcontrols.GamepadState
import com.winlator.winhandler.WinHandler
import com.winlator.xserver.XServer
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

/**
 * Glue between XServerScreen and the ported touch layer: one view, one sink, one layout source.
 * The launcher's settings toggle (`wow_input_surface`) selects this host or the legacy controls.
 */
object WoWInputHost {

    /** Settings key read by XServerScreen and the launcher; true means the ported surface is used. */
    const val PREF = "wow_input_surface"

    fun enabled(context: Context): Boolean = runCatching { PrefManager.getBoolean(PREF, true) }.getOrDefault(true)

    fun create(
        context: Context,
        xServer: () -> XServer?,
        winHandler: () -> WinHandler?,
        onKeyboard: () -> Unit,
        onMenu: () -> Unit,
        onQuickAccess: () -> Unit,
    ): OnScreenControls {
        val sink = WoWInputSink(xServer, winHandler, onKeyboard, onMenu, onQuickAccess)
        val controls = OnScreenControls(context, sink, onMenu = onMenu)
        reload(context, controls)
        app.gamenative.utils.WowRunLog.append("wow input: host created layout=" + (app.gamenative.wow.input.InputLibraries.read(context).activeLayout(false, InputRole.PRIMARY)?.id ?: "null") + " elements=" + controls.inputSurface.shownElements.size)
        return controls
    }

    /** Re-reads the selected layout, e.g. after the editor saved a change. */
    fun reload(context: Context, controls: OnScreenControls) {
        val library = InputLibraries.read(context)
        val layout = library.activeLayout(isDesktop = false, role = InputRole.PRIMARY)
        controls.updateLayout(layout)
    }

    /** Layout used by the in-game editor dialog. */
    fun activeProfileId(): String = InputProfile.GAME

    /** Direct pad injection for code that has a GamepadState but no view (tests, scripts). */
    fun sendPad(winHandler: WinHandler?, state: GamepadState) {
        winHandler?.sendVirtualGamepadState(state)
    }

    /**
     * Layout QA export for the host-side tools/compare_layout.py loop: one tab-separated line per
     * element (id, name, x, y, w, h in view pixels) plus the overlay rendered to a bitmap. The game
     * behind the overlay is a separate surface and is not captured; the rect dump is the source of
     * truth, the system screenshot is the visual reference.
     */
    fun exportLayoutDebug(context: Context, controls: OnScreenControls) {
        runCatching {
            val width = controls.width.coerceAtLeast(1)
            val height = controls.height.coerceAtLeast(1)
            val lines = StringBuilder("# wow layout debug\n# view=${width}x${height}\n")
            for (e in controls.inputSurface.shownElements) {
                lines.append(e.id).append('\t').append(e.name).append('\t')
                    .append((e.x * width).roundToInt()).append('\t').append((e.y * height).roundToInt()).append('\t')
                    .append((e.width * width).roundToInt()).append('\t').append((e.height * height).roundToInt()).append('\n')
            }
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "wow-layout-debug")
            dir.mkdirs()
            File(dir, "wow-layout-debug.txt").writeText(lines.toString())
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            controls.draw(Canvas(bitmap))
            FileOutputStream(File(dir, "wow-layout-overlay.jpg")).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }
            bitmap.recycle()
            app.gamenative.utils.WowRunLog.append("wow input: layout debug exported to " + dir)
        }.onFailure {
            app.gamenative.utils.WowRunLog.append("wow input: layout debug export failed: " + it)
        }
    }
}
