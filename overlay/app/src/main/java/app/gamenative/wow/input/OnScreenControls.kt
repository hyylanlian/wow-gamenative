package app.gamenative.wow.input

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Build
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout

class OnScreenControls(context: Context, private val sink: InputSink?, val dock: OnScreenLayout.Dock? = null, private val onMenu: () -> Unit = {}) : FrameLayout(context) {
    private val surface = InputSurfaceView(context, sink, inputRole = InputRole.PRIMARY, haptics = dock != null)
    private var layout: SavedInputLayout? = null
    private val safe = Rect()
    private var viewWidth = 0
    private var viewHeight = 0
    private val placements = object : LinkedHashMap<Placement, List<InputSurfaceElement>>(4, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Placement, List<InputSurfaceElement>>) = size > PLACEMENT_CACHE
    }
    private val quickToggle = QuickToggle(context)
    var isButtonsOnly = false
        private set
    var isQuickHidden = false
        private set
    var isPinnedOnly = false
        private set
    val hasPinned get() = layout?.elements?.any { it.alwaysShown } == true
    val inputSurface: InputSurfaceView get() = surface
    var onTouchMiss: ((MotionEvent) -> Unit)?
        get() = surface.onTouchMiss
        set(value) { surface.onTouchMiss = value }

    init {
        isClickable = true
        isFocusable = true
        addView(surface, LayoutParams(-1, -1))
        val size = (QUICK_HIT_DP * 2 * resources.displayMetrics.density).toInt()
        addView(quickToggle, LayoutParams(size, size, Gravity.START or Gravity.BOTTOM))
        // GameNative's drawer is an edge gesture, not a permanent button: keep both screen edges
        // as thin swipe targets so the menu stays reachable without covering the game.
        if (dock == null) {
            val edge = (28 * resources.displayMetrics.density).toInt()
            // Only a lower-left handle opts out of the system gesture; the right edge and the
            // upper left edge stay available for Android back gestures.
            val handle = (resources.displayMetrics.heightPixels * 0.35f).toInt()
            addView(MenuEdgeSwipe(context, right = false), LayoutParams(edge, handle, Gravity.START or Gravity.BOTTOM))
            addView(MenuButton(context), LayoutParams((44 * resources.displayMetrics.density).toInt(),
                (44 * resources.displayMetrics.density).toInt(), Gravity.TOP or Gravity.END))
        }
    }

    private inner class MenuButton(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCC1A1A1A.toInt() }
        override fun onDraw(canvas: Canvas) {
            canvas.drawCircle(width / 2f, height / 2f, width * 0.42f, paint)
            val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textSize = width * 0.42f; textAlign = Paint.Align.CENTER }
            canvas.drawText("≡", width / 2f, height / 2f + t.textSize * 0.35f, t)
        }
        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_UP) onMenu()
            return true
        }
    }

    private inner class MenuEdgeSwipe(context: Context, private val right: Boolean) : View(context) {
        private var downX = 0f
        private var armed = true
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = event.x; armed = true }
                MotionEvent.ACTION_MOVE -> {
                    val inward = if (right) downX - event.x else event.x - downX
                    if (armed && inward > 28 * resources.displayMetrics.density) {
                        armed = false
                        onMenu()
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> armed = false
            }
            return true
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            app.gamenative.utils.WowRunLog.append("wow touch: controls down x=" + event.x + " y=" + event.y)
        }
        return super.dispatchTouchEvent(event)
    }

    fun setProfile(profile: InputProfile) = surface.setProfile(profile)

    fun setInputEnabled(enabled: Boolean): Boolean = surface.setInputEnabled(enabled)

    fun updateLayout(value: SavedInputLayout?) {
        surface.setProfile(InputProfiles.active(context.applicationContext, false))
        if (layout == value) return
        releaseAll()
        layout = value
        render()
    }

    fun setButtonsOnly(enabled: Boolean) {
        if (isButtonsOnly == enabled) return
        releaseAll()
        isButtonsOnly = enabled
        isQuickHidden = false
        render()
    }

    fun setQuickHidden(hidden: Boolean) {
        if (isButtonsOnly || isQuickHidden == hidden) return
        releaseAll()
        isQuickHidden = hidden
        render()
    }

    fun setPinnedOnly(enabled: Boolean) {
        if (isPinnedOnly == enabled) return
        releaseAll()
        isPinnedOnly = enabled
        render()
    }

    private data class Placement(val layout: SavedInputLayout?, val width: Int, val height: Int, val safe: Rect, val buttonsOnly: Boolean,
        val kit: PadKit?, val optional: Pair<Boolean?, Boolean?>)

    private fun placed(): List<InputSurfaceElement> {
        val optional = OnScreenLayout.optionalControls(context)
        val key = Placement(layout, viewWidth, viewHeight, Rect(safe), isButtonsOnly, PadKit.forOverlay(context, layout), optional)
        return placements.getOrPut(key) {
            OnScreenLayout.elements(context, layout, viewWidth, viewHeight, safe, isButtonsOnly, dock,
                rearButtons = optional.first, trackpads = optional.second)
        }
    }

    private fun render() {
        val elements = placed()
        surface.updateCustomLayout(when {
            isPinnedOnly -> elements.filter { it.alwaysShown }
            isQuickHidden -> elements.filter { it.id == "builtin:keyboard" || it.alwaysShown }
            else -> elements
        })
        quickToggle.visibility = if (isButtonsOnly || isPinnedOnly || layout == null || dock != null) GONE else VISIBLE
        refreshAppearance()
    }

    private fun refreshAppearance() {
        val style = layout?.style ?: InputSurfaceStyle()
        surface.updateStyle(style)
        quickToggle.tint = style.tint
        quickToggle.alpha = style.opacity / 100f
        quickToggle.invalidate()
    }

    fun takesTouchAt(x: Float, y: Float) = surface.takesTouchAt(x, y) ||
        quickToggle.visibility == VISIBLE && x >= quickToggle.left && x < quickToggle.right && y >= quickToggle.top && y < quickToggle.bottom
    fun releaseAll() = surface.releaseInputs()
    fun reload() { releaseAll(); placements.clear(); render() }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            val edge = (28 * resources.displayMetrics.density).toInt()
            val top = (height * 0.65f).toInt()
            systemGestureExclusionRects = listOf(Rect(0, top, edge, height))
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        if (w != viewWidth || h != viewHeight) {
            viewWidth = w
            viewHeight = h
            render()
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    override fun onDetachedFromWindow() { releaseAll(); super.onDetachedFromWindow() }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        val cutout = if (Build.VERSION.SDK_INT >= 28) insets.displayCutout else null
        val offset = ((QUICK_CENTER_DP - QUICK_HIT_DP) * resources.displayMetrics.density).toInt()
        val params = quickToggle.layoutParams as LayoutParams
        val left = (cutout?.safeInsetLeft ?: 0) + offset
        val bottom = (cutout?.safeInsetBottom ?: 0) + offset
        if (params.leftMargin != left || params.bottomMargin != bottom) {
            params.leftMargin = left
            params.bottomMargin = bottom
            quickToggle.layoutParams = params
        }
        val fresh = OnScreenLayout.safeInsets(insets, dock != null)
        if (fresh != safe) {
            safe.set(fresh)
            render()
        }
        return super.onApplyWindowInsets(insets)
    }

    private inner class QuickToggle(context: Context) : View(context) {
        var tint: Int? = WoWInputPrefs.STEAM_BLUE
        private val density = resources.displayMetrics.density
        private var armed = false
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f * density }
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 22 * density
        }

        override fun onDraw(canvas: Canvas) {
            val x = width / 2f
            val y = height / 2f
            val radius = QUICK_RADIUS_DP * density
            val color = tint
            fill.color = if (color != null) InputSurfaceView.shade(color, 190, 0.12f) else (InputSurfaceView.SURFACE and 0x00ffffff) or (190 shl 24)
            canvas.drawCircle(x, y, radius, fill)
            stroke.color = if (color != null) InputSurfaceView.light(color, 150, 0.25f) else InputSurfaceView.LINE
            canvas.drawCircle(x, y, radius, stroke)
            text.color = if (color != null) InputSurfaceView.light(color, 210, 0.75f) else InputSurfaceView.TEXT
            canvas.drawText(if (isQuickHidden) "+" else "−", x, y + text.textSize * 0.35f, text)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> armed = true
                MotionEvent.ACTION_CANCEL -> armed = false
                MotionEvent.ACTION_UP -> {
                    if (armed && event.x in 0f..width.toFloat() && event.y in 0f..height.toFloat()) {
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        setQuickHidden(!isQuickHidden)
                    }
                    armed = false
                }
            }
            return true
        }
    }

    private companion object {
        const val QUICK_CENTER_DP = 34f
        const val QUICK_HIT_DP = 26f
        const val QUICK_RADIUS_DP = 18f
        const val PLACEMENT_CACHE = 4
    }
}
