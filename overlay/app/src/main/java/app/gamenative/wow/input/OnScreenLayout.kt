package app.gamenative.wow.input

import android.content.Context
import android.graphics.Rect
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Places saved layout elements on screen.
 *
 * DroidDeck regenerated Steam Deck gamepad artwork for known aspect ratios; that artwork is not
 * bundled here, so a layout is always the elements the user saved, scaled and fitted into the
 * current bounds and safe area.
 */
object OnScreenLayout {
    data class Dock(val portrait: Boolean, val grips: Boolean, val left: InputControl = InputControl.LS, val right: InputControl = InputControl.RS)

    fun elements(context: Context, saved: SavedInputLayout?, width: Int, height: Int, safe: Rect,
        buttonsOnly: Boolean = false, dock: Dock? = null, rearButtons: Boolean? = null,
        trackpads: Boolean? = null): List<InputSurfaceElement> {
        if (saved == null) return emptyList()
        if (width <= 0 || height <= 0) return saved.elements
        val layout = oriented(saved, dock?.portrait ?: (height > width))
        val stored = if (buttonsOnly && dock == null) layout.elements.filter { it.kind == InputElementKind.BUTTON || it.kind == InputElementKind.TRIGGER }
            else layout.elements
        val aspect = layout.aspect.takeIf { it > 0f } ?: (width.toFloat() / height.coerceAtLeast(1))
        return fit(stored, aspect, 1f, width, height, safe)
    }

    fun oriented(layout: SavedInputLayout, width: Int, height: Int): SavedInputLayout = oriented(layout, height > width)

    private fun oriented(layout: SavedInputLayout, portrait: Boolean): SavedInputLayout {
        if (layout.rotated.isEmpty() || layout.aspect <= 0f || (layout.aspect < 1f) == portrait || (layout.rotatedAspect < 1f) != portrait) return layout
        val rotated = layout.rotated.associateBy { it.id }
        return layout.copy(elements = layout.elements.map { e -> rotated[e.id]?.let { e.copy(x = it.x, y = it.y, width = it.width, height = it.height) } ?: e } +
            layout.rotated.filter { r -> optional(r) && layout.elements.none { it.id == r.id } },
            aspect = layout.rotatedAspect, scale = layout.rotatedScale, rotated = emptyList(), rotatedAspect = 0f, rotatedScale = 1f)
    }

    fun withFrame(context: Context, saved: SavedInputLayout, elements: List<InputSurfaceElement>, aspect: Float, scale: Float = saved.scale): SavedInputLayout {
        val portraitMain = saved.aspect > 0f && saved.aspect < 1f
        if (aspect <= 0f || aspect >= 1f || portraitMain) {
            val rotated = if (aspect >= 1f && portraitMain) Triple(saved.elements, saved.aspect, saved.scale)
                else Triple(saved.rotated, saved.rotatedAspect, saved.rotatedScale)
            return saved.copy(elements = elements, aspect = aspect, scale = scale, rotated = rotated.first,
                rotatedAspect = if (rotated.first.isEmpty()) 0f else rotated.second,
                rotatedScale = if (rotated.first.isEmpty()) 1f else rotated.third)
        }
        val main = if (portraitMain) 1f / saved.aspect else saved.aspect.takeIf { it > 0f } ?: (1f / aspect)
        val ids = elements.associateBy { it.id }
        val kept = saved.elements.mapNotNull { e -> ids[e.id]?.copy(x = e.x, y = e.y, width = e.width, height = e.height) }
        val added = fit(elements.filter { d -> !optional(d) && saved.elements.none { it.id == d.id } }, aspect, 1f,
            (main * 1000).roundToInt().coerceAtLeast(1), 1000, Rect())
        return saved.copy(elements = kept + added, aspect = main, rotated = elements, rotatedAspect = aspect, rotatedScale = scale)
    }

    fun optionalControls(context: Context): Pair<Boolean?, Boolean?> = null to null

    fun editorElements(context: Context, layout: SavedInputLayout, width: Int, height: Int, edited: Boolean = false, safe: Rect = Rect()): List<InputSurfaceElement> =
        elements(context, if (edited && width > 0 && height > 0) layout.copy(aspect = width.toFloat() / height) else layout,
            width, height, safe)

    fun editorFrame(layout: SavedInputLayout, displayed: List<InputSurfaceElement>): List<InputSurfaceElement> {
        val byId = displayed.associateBy { it.id }
        return layout.elements.map { byId[it.id] ?: it } + displayed.filter { d ->
            optional(d) && layout.elements.none { it.id == d.id }
        }
    }

    fun safeInsets(insets: android.view.WindowInsets?, docked: Boolean): Rect {
        val cutout = if (android.os.Build.VERSION.SDK_INT >= 28) insets?.displayCutout else null
        return Rect(cutout?.safeInsetLeft ?: 0, if (docked) 0 else cutout?.safeInsetTop ?: 0,
            cutout?.safeInsetRight ?: 0, cutout?.safeInsetBottom ?: 0)
    }

    fun fit(elements: List<InputSurfaceElement>, referenceWidth: Float, referenceHeight: Float, width: Int, height: Int, safe: Rect): List<InputSurfaceElement> {
        val w = width.toFloat()
        val h = height.toFloat()
        val scale = min(w / referenceWidth, h / referenceHeight)
        return elements.map { e ->
            val ew = e.width * referenceWidth * scale
            val eh = e.height * referenceHeight * scale
            val left = anchor(e.x, e.width, referenceWidth, w, scale).coerceIn(safe.left.toFloat(), max(safe.left.toFloat(), w - safe.right - ew))
            val top = anchor(e.y, e.height, referenceHeight, h, scale).coerceIn(safe.top.toFloat(), max(safe.top.toFloat(), h - safe.bottom - eh))
            e.copy(x = left / w, y = top / h, width = ew / w, height = eh / h).bounded()
        }
    }

    private fun anchor(start: Float, size: Float, reference: Float, actual: Float, scale: Float): Float {
        val centre = start + size / 2f
        val scaled = size * reference * scale
        return when {
            centre < 1f / 3f -> start * reference * scale
            centre > 2f / 3f -> actual - (1f - start - size) * reference * scale - scaled
            else -> centre * actual - scaled / 2f
        }
    }

    private fun optional(e: InputSurfaceElement) = e.id == "legacy:${e.control.id}" && e.control.isTrackpad
}
