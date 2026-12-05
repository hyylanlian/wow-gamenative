package app.gamenative.wow.input

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.Drawable
import app.gamenative.R

object InputButtonIcons {
    // Persisted symbol IDs must not depend on Android resource IDs or overlap Linux key codes.
    const val MENU = 1001
    const val KEYBOARD = 1002
    const val QUICK_ACCESS = 1004

    fun has(code: Int): Boolean = code in codes

    private val keyCodes = listOf(28, 14, 15, 57, 42, 54, 29, 97, 125, 103, 108, 105, 106)
    val codes = listOf(MENU, KEYBOARD, QUICK_ACCESS) + keyCodes

    fun label(context: Context, code: Int): String = when (code) {
        MENU -> context.getString(R.string.input_button_menu)
        KEYBOARD -> context.getString(R.string.drawer_keyboard)
        QUICK_ACCESS -> context.getString(R.string.drawer_open_qam)
        else -> pcKeyLabel(code)
    }

    fun drawable(context: Context, code: Int): Drawable? = when (code) {
        MENU -> R.drawable.ic_wow_input_menu
        KEYBOARD -> R.drawable.ic_wow_input_keyboard
        QUICK_ACCESS -> R.drawable.ic_wow_input_quick_access
        else -> null
    }?.let { context.getDrawable(it)?.mutate() }

    fun draw(canvas: Canvas, code: Int, cx: Float, cy: Float, box: Float, paint: Paint, drawable: Drawable? = null): Boolean {
        if (drawable != null) {
            drawable.setTint(paint.color)
            val half = box / 2f
            drawable.setBounds((cx - half).toInt(), (cy - half).toInt(), (cx + half).toInt(), (cy + half).toInt())
            drawable.draw(canvas)
            return true
        }
        if (code !in keyCodes) return false
        val h = box / 2f
        val stroke = box * 0.085f
        val path = Path()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = stroke
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        when (code) {
            28 -> {
                path.moveTo(cx - 0.34f * h, cy - 0.22f * h)
                path.lineTo(cx + 0.30f * h, cy - 0.22f * h)
                path.lineTo(cx + 0.30f * h, cy + 0.24f * h)
                path.lineTo(cx - 0.04f * h, cy + 0.24f * h)
                canvas.drawPath(path, paint)
                path.reset()
                path.moveTo(cx + 0.12f * h, cy + 0.06f * h)
                path.lineTo(cx - 0.04f * h, cy + 0.24f * h)
                path.lineTo(cx + 0.12f * h, cy + 0.42f * h)
                canvas.drawPath(path, paint)
            }

            14 -> {
                path.moveTo(cx - 0.72f * h, cy)
                path.lineTo(cx - 0.10f * h, cy - 0.50f * h)
                path.lineTo(cx + 0.74f * h, cy - 0.50f * h)
                path.lineTo(cx + 0.74f * h, cy + 0.50f * h)
                path.lineTo(cx - 0.10f * h, cy + 0.50f * h)
                path.close()
                canvas.drawPath(path, paint)
                path.reset()
                path.moveTo(cx + 0.10f * h, cy - 0.20f * h)
                path.lineTo(cx + 0.44f * h, cy + 0.20f * h)
                path.moveTo(cx + 0.44f * h, cy - 0.20f * h)
                path.lineTo(cx + 0.10f * h, cy + 0.20f * h)
                canvas.drawPath(path, paint)
            }

            15 -> {
                path.moveTo(cx - 0.72f * h, cy)
                path.lineTo(cx + 0.44f * h, cy)
                path.moveTo(cx + 0.14f * h, cy - 0.30f * h)
                path.lineTo(cx + 0.46f * h, cy)
                path.lineTo(cx + 0.14f * h, cy + 0.30f * h)
                canvas.drawPath(path, paint)
                path.reset()
                path.moveTo(cx + 0.70f * h, cy - 0.48f * h)
                path.lineTo(cx + 0.70f * h, cy + 0.48f * h)
                canvas.drawPath(path, paint)
            }

            57 -> {
                path.moveTo(cx - 0.64f * h, cy - 0.22f * h)
                path.lineTo(cx - 0.64f * h, cy + 0.20f * h)
                path.lineTo(cx + 0.64f * h, cy + 0.20f * h)
                path.lineTo(cx + 0.64f * h, cy - 0.22f * h)
                canvas.drawPath(path, paint)
            }

            42, 54 -> {
                paint.style = Paint.Style.FILL
                path.moveTo(cx, cy - 0.55f * h)
                path.lineTo(cx + 0.62f * h, cy + 0.02f * h)
                path.lineTo(cx + 0.26f * h, cy + 0.02f * h)
                path.lineTo(cx + 0.26f * h, cy + 0.32f * h)
                path.lineTo(cx - 0.26f * h, cy + 0.32f * h)
                path.lineTo(cx - 0.26f * h, cy + 0.02f * h)
                path.lineTo(cx - 0.62f * h, cy + 0.02f * h)
                path.close()
                canvas.drawPath(path, paint)
                path.reset()
                path.moveTo(cx - 0.26f * h, cy + 0.44f * h)
                path.lineTo(cx + 0.26f * h, cy + 0.44f * h)
                path.lineTo(cx + 0.26f * h, cy + 0.58f * h)
                path.lineTo(cx - 0.26f * h, cy + 0.58f * h)
                path.close()
                canvas.drawPath(path, paint)
            }

            29, 97 -> {
                path.moveTo(cx - 0.58f * h, cy + 0.26f * h)
                path.lineTo(cx, cy - 0.28f * h)
                path.lineTo(cx + 0.58f * h, cy + 0.26f * h)
                canvas.drawPath(path, paint)
            }

            125 -> {
                paint.style = Paint.Style.FILL
                val gap = 0.07f * h
                val side = 0.34f * h
                for (dxi in -1..1 step 2) for (dyi in -1..1 step 2) {
                    val left = cx + dxi * (gap + side / 2f) - side / 2f
                    val top = cy + dyi * (gap + side / 2f) - side / 2f
                    path.addRect(left, top, left + side, top + side, Path.Direction.CW)
                }
                canvas.drawPath(path, paint)
            }

            103, 108, 105, 106 -> {
                paint.style = Paint.Style.FILL
                val r = 0.52f * h
                when (code) {
                    103 -> {
                        path.moveTo(cx, cy - r)
                        path.lineTo(cx + r * 0.80f, cy + r * 0.55f)
                        path.lineTo(cx - r * 0.80f, cy + r * 0.55f)
                    }

                    108 -> {
                        path.moveTo(cx, cy + r)
                        path.lineTo(cx + r * 0.80f, cy - r * 0.55f)
                        path.lineTo(cx - r * 0.80f, cy - r * 0.55f)
                    }

                    105 -> {
                        path.moveTo(cx - r, cy)
                        path.lineTo(cx + r * 0.55f, cy - r * 0.80f)
                        path.lineTo(cx + r * 0.55f, cy + r * 0.80f)
                    }

                    else -> {
                        path.moveTo(cx + r, cy)
                        path.lineTo(cx - r * 0.55f, cy - r * 0.80f)
                        path.lineTo(cx - r * 0.55f, cy + r * 0.80f)
                    }
                }
                path.close()
                canvas.drawPath(path, paint)
            }
        }
        paint.style = Paint.Style.FILL
        paint.strokeCap = Paint.Cap.BUTT
        paint.strokeJoin = Paint.Join.MITER
        return true
    }
}


/** Display label for an evdev key code, used by the layout/binding editors. */
internal fun pcKeyLabel(code: Int): String = PC_KEY_LABELS[code] ?: code.toString()

internal val PC_KEY_LABELS: Map<Int, String> = buildMap {
    (2..11).forEach { put(it, ((it - 1) % 10).toString()) }
    put(12, "-"); put(13, "="); put(14, "Backspace"); put(15, "Tab")
    "QWERTYUIOP".forEachIndexed { i, c -> put(16 + i, c.toString()) }
    put(26, "["); put(27, "]"); put(28, "Enter"); put(29, "Ctrl"); put(30, "A"); put(31, "S"); put(32, "D"); put(33, "F")
    put(34, "G"); put(35, "H"); put(36, "J"); put(37, "K"); put(38, "L"); put(39, ";"); put(40, "'"); put(41, "`")
    put(42, "Shift"); put(43, "\\"); put(44, "Z"); put(45, "X"); put(46, "C"); put(47, "V"); put(48, "B"); put(49, "N"); put(50, "M")
    put(51, ","); put(52, "."); put(53, "/"); put(54, "Shift"); put(56, "Alt"); put(57, "Space"); put(58, "Caps")
    put(1, "Esc"); put(59, "F1"); put(60, "F2"); put(61, "F3"); put(62, "F4"); put(63, "F5"); put(64, "F6")
    put(65, "F7"); put(66, "F8"); put(67, "F9"); put(68, "F10"); put(87, "F11"); put(88, "F12")
    put(97, "Ctrl"); put(100, "Alt"); put(102, "Home"); put(103, "Up"); put(104, "PgUp"); put(105, "Left")
    put(106, "Right"); put(107, "End"); put(108, "Down"); put(109, "PgDn"); put(110, "Ins"); put(111, "Del")
    put(125, "Super")
}

internal val PC_MODIFIERS = setOf(42, 54, 29, 97, 56, 100, 125)

/** Ordered evdev codes offered by the key picker. */
internal val PC_KEY_CHOICES: List<Int> = PC_KEY_LABELS.keys.sorted()
