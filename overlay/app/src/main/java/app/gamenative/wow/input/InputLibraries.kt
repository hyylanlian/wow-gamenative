package app.gamenative.wow.input

import android.content.Context
import android.hardware.display.DisplayManager
import android.util.DisplayMetrics
import android.view.Display
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persisted library of layouts, binding presets and profiles.
 *
 * DroidDeck's stock Deck/Trackpad layouts, controller-artwork migrations and legacy preference
 * upgrades are not ported: GameNative starts from a single WoW touch layout and the user's saved
 * library is the only state that matters.
 */
object InputLibraries {
    private const val VERSION = 1
    private const val LAYOUT_VERSION = 7
    private const val KEY = "library"
    private const val KEY_LAYOUT_VERSION = "layout_version"
    const val OVERLAY = "builtin.overlay"
    const val DECK = "builtin.deck"
    const val TRACKPAD = "builtin.trackpad"

    private fun prefs(context: Context) = WoWInputPrefs.prefs(context)

    @Synchronized
    fun read(context: Context): InputLibrary {
        if (prefs(context).getInt(KEY_LAYOUT_VERSION, 0) < LAYOUT_VERSION) {
            return defaults().also {
                write(context, it)
                prefs(context).edit().putInt(KEY_LAYOUT_VERSION, LAYOUT_VERSION).apply()
            }
        }
        val raw = prefs(context).getString(KEY, null)
        val decoded = raw?.let { decode(it) }
        if (decoded != null) return decoded
        return defaults().also { write(context, it) }
    }

    @Synchronized
    fun update(context: Context, change: (InputLibrary) -> InputLibrary): InputLibrary {
        val updated = change(read(context)).validate()
        write(context, updated)
        return updated
    }

    private fun write(context: Context, library: InputLibrary) {
        prefs(context).edit().putString(KEY, encode(library.validate())).apply()
    }

    fun setAdaptiveSticks(context: Context, layoutId: String, on: Boolean): Boolean = runCatching {
        update(context) { library ->
            library.copy(layouts = library.layouts.map { layout ->
                if (layout.id != layoutId || !layout.editable) layout
                else layout.copy(elements = layout.elements.map { if (it.kind == InputElementKind.STICK) it.copy(floating = on, hideWhenIdle = on) else it })
            })
        }
    }.onSuccess { WoWInputPrefs.setAdaptiveSticks(context, on) }.isSuccess

    fun defaultPositions(context: Context, library: InputLibrary, layout: SavedInputLayout): Pair<List<InputSurfaceElement>, Float>? {
        val origin = layout.origin ?: layout.id
        if (origin == "wow.default") return defaultElements() to 0f
        return library.layouts.firstOrNull { it.id == origin && it.id != layout.id }?.let { it.elements to it.aspect }
    }

    fun primaryDisplay(context: Context): Pair<Context, DisplayMetrics> {
        val display = context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
        val surfaceContext = display?.let(context::createDisplayContext) ?: context
        return surfaceContext to DisplayMetrics().also {
            if (display != null) display.getRealMetrics(it) else it.setTo(context.resources.displayMetrics)
        }
    }

    // ---------------------------------------------------------------- defaults

    /**
     * The default touch layout is DroidDeck's stock gamepad verbatim: shoulder pills, both sticks,
     * the D-pad cross, the ABXY diamond, SELECT/START. Every control is a native pad binding — the
     * merged state reaches the game as XInput through gamepad_shm/evshim. No keyboard mapping.
     */
    fun defaultElements(): List<InputSurfaceElement> {
        fun round(c: InputControl, x: Float, y: Float, size: Float) =
            InputSurfaceElement(c, x, y, size, size, buttonShape = InputButtonShape.CIRCLE)
        fun pill(c: InputControl, x: Float) =
            InputSurfaceElement(c, x, .02f, .2f, .12f, buttonShape = InputButtonShape.PILL)
        return listOf(
            pill(InputControl.LT, .02f), pill(InputControl.LB, .24f), pill(InputControl.RB, .56f), pill(InputControl.RT, .78f),
            InputSurfaceElement(InputControl.LS, .02f, .17f, .4f, .4f),
            InputSurfaceElement(InputControl.RS, .58f, .59f, .4f, .39f),
            round(InputControl.UP, .14f, .6f, .12f), round(InputControl.LEFT, .03f, .73f, .12f),
            round(InputControl.RIGHT, .25f, .73f, .12f), round(InputControl.DOWN, .14f, .86f, .12f),
            round(InputControl.Y, .72f, .17f, .12f), round(InputControl.X, .61f, .3f, .12f),
            round(InputControl.B, .83f, .3f, .12f), round(InputControl.A, .72f, .43f, .12f),
            InputSurfaceElement(InputControl.SELECT, .42f, .3f, .07f, .1f, buttonShape = InputButtonShape.PILL),
            InputSurfaceElement(InputControl.START, .51f, .3f, .07f, .1f, buttonShape = InputButtonShape.PILL),
        )
    }

    fun defaultActions(): Map<String, InputAction> = emptyMap()

    fun defaults(): InputLibrary {
        val layoutId = "wow.default"
        val layout = SavedInputLayout(
            layoutId, "DroidDeck gamepad",
            defaultElements(),
            screen = InputLayoutScreen.BOTH,
            // DroidDeck's stock neutral look: white controls on the game, no Steam-blue tint.
            style = InputSurfaceStyle(tint = null, opacity = 75),
        )
        val gameControls = InputProfile.defaults(InputProfile.GAME)
        val desktopControls = InputProfile.defaults(InputProfile.DESKTOP)
        val actions = defaultActions()
        val parts = mutableMapOf<String, SavedInputProfile>()
        val bindings = mutableListOf<SavedInputBindings>()
        for (base in listOf(InputProfile.GAME, InputProfile.DESKTOP)) {
            val controls = if (base == InputProfile.GAME) gameControls else desktopControls
            val physical = SavedInputBindings("$base.physical", "Physical / $base", true)
            // No explicit clicks: stick clicks fall through to the native L3/R3 pad buttons.
            val primary = SavedInputBindings("$base.primary", "Touch / $base", false, layoutId,
                controls.bindings[InputRole.PRIMARY].orEmpty(), actions)
            val secondary = SavedInputBindings("$base.secondary", "Panel / $base", false, layoutId,
                controls.bindings[InputRole.SECONDARY].orEmpty(), actions)
            bindings += listOf(physical, primary, secondary)
            parts[base] = SavedInputProfile(base, if (base == InputProfile.GAME) "Game" else "Desktop", base,
                mapOf(
                    InputRole.PHYSICAL to InputPart(physical.id),
                    InputRole.PRIMARY to InputPart(primary.id, layoutId),
                    InputRole.SECONDARY to InputPart(secondary.id, layoutId),
                ))
        }
        return InputLibrary(
            profiles = listOf(parts.getValue(InputProfile.GAME), parts.getValue(InputProfile.DESKTOP)),
            layouts = listOf(layout),
            bindings = bindings,
            selected = InputProfiles.AUTO,
            steam = InputProfile.GAME,
            desktop = InputProfile.DESKTOP,
        ).validate()
    }

    // ---------------------------------------------------------------- encoding

    private fun encodeElements(list: List<InputSurfaceElement>) = JSONArray().also { elements ->
        for (e in list) elements.put(JSONObject().put("id", e.id).put("kind", e.kind.name)
            .put("control", e.control.id).put("name", e.name).put("x", e.x.toDouble()).put("y", e.y.toDouble())
            .put("width", e.width.toDouble()).put("height", e.height.toDouble()).put("floating", e.floating)
            .put("hideWhenIdle", e.hideWhenIdle).put("mouseGestures", e.mouseGestures).put("toggle", e.toggle)
            .put("icon", e.icon).put("image", e.image).put("elementOpacity", e.opacity.toDouble())
            .put("buttonShape", e.buttonShape.name).put("showLabel", e.showLabel).put("alwaysShown", e.alwaysShown))
    }

    private fun decodeElements(array: JSONArray) = array.objects(64).map { e ->
        InputSurfaceElement(requireNotNull(InputControl.fromId(e.getString("control"))), e.getDouble("x").toFloat(),
            e.getDouble("y").toFloat(), e.getDouble("width").toFloat(), e.getDouble("height").toFloat(),
            e.getString("id"), InputElementKind.valueOf(e.getString("kind")), e.getString("name"),
            e.optBoolean("floating", true), e.optBoolean("hideWhenIdle", false), e.optBoolean("mouseGestures", false),
            e.optBoolean("toggle", false), e.optInt("icon", 0), e.optString("image", ""),
            e.optDouble("elementOpacity", 1.0).toFloat(),
            InputButtonShape.valueOf(e.optString("buttonShape", InputButtonShape.ROUNDED.name)),
            e.optBoolean("showLabel", true), e.optBoolean("alwaysShown", false))
    }

    internal fun encode(library: InputLibrary): String {
        val layouts = JSONArray()
        for (layout in library.layouts) {
            val encoded = JSONObject().put("id", layout.id).put("name", layout.name)
                .put("template", layout.template.name).put("elements", encodeElements(layout.elements))
            if (layout.rotated.isNotEmpty()) encoded.put("rotated", encodeElements(layout.rotated))
                .put("rotatedAspect", layout.rotatedAspect.toDouble()).put("rotatedScale", layout.rotatedScale.toDouble())
            layouts.put(encoded
                .put("tint", layout.style.tint ?: JSONObject.NULL).put("opacity", layout.style.opacity)
                .put("screen", layout.screen.name).put("aspect", layout.aspect.toDouble())
                .put("scale", layout.scale.toDouble())
                .put("hidden", JSONArray(layout.style.hidden.map { it.name }.sorted()))
                .put("origin", layout.origin ?: JSONObject.NULL))
        }
        val bindings = JSONArray()
        for (b in library.bindings) {
            val controls = JSONObject(); b.controls.forEach { (c, a) -> controls.put(c.id, InputProfiles.encode(a)) }
            val elements = JSONObject(); b.elements.forEach { (id, a) -> elements.put(id, InputProfiles.encode(a)) }
            val clicks = JSONObject(); b.clicks.forEach { (id, a) -> clicks.put(id, InputProfiles.encode(a)) }
            bindings.put(JSONObject().put("id", b.id).put("name", b.name).put("physical", b.physical)
                .put("layout", b.layoutId).put("controls", controls).put("elements", elements).put("clicks", clicks))
        }
        val profiles = JSONArray()
        for (p in library.profiles) {
            val parts = JSONObject()
            p.parts.forEach { (role, part) -> parts.put(role.name, JSONObject().put("bindings", part.bindings).put("layout", part.layout)) }
            profiles.put(JSONObject().put("id", p.id).put("name", p.name).put("base", p.base).put("parts", parts))
        }
        val selections = JSONObject()
        for ((mode, selection) in library.selections) {
            val parts = JSONObject()
            selection.parts.forEach { (role, id) -> parts.put(role.name, id) }
            selections.put(mode, JSONObject().put("profile", selection.profile).put("parts", parts)
                .put("profileSelected", selection.profileSelected))
        }
        return JSONObject().put("selections", selections).put("version", VERSION)
            .put("selected", library.selected).put("steam", library.steam).put("desktop", library.desktop)
            .put("profiles", profiles).put("layouts", layouts).put("bindings", bindings).toString()
    }

    internal fun decode(raw: String): InputLibrary? = runCatching {
        require(raw.length <= 2_000_000)
        val doc = JSONObject(raw)
        require(doc.getInt("version") in 1..VERSION)
        val layouts = doc.getJSONArray("layouts").objects(256).map { layout ->
            SavedInputLayout(layout.getString("id"), layout.getString("name"),
                decodeElements(layout.getJSONArray("elements")),
                InputLayoutTemplate.valueOf(layout.getString("template")),
                InputSurfaceStyle(
                    if (!layout.has("tint") || layout.isNull("tint")) null else layout.getInt("tint"),
                    layout.optInt("opacity", 100),
                    layout.optJSONArray("hidden")?.let { hidden ->
                        (0 until hidden.length()).map { InputCommand.valueOf(hidden.getString(it)) }.toSet()
                    }.orEmpty()),
                InputLayoutScreen.valueOf(layout.optString("screen", InputLayoutScreen.BOTH.name)),
                layout.optDouble("aspect", 0.0).toFloat(), layout.optionalString("origin"),
                layout.optDouble("scale", 1.0).toFloat(),
                layout.optJSONArray("rotated")?.let(::decodeElements).orEmpty(),
                layout.optDouble("rotatedAspect", 0.0).toFloat(),
                layout.optDouble("rotatedScale", layout.optDouble("scale", 1.0)).toFloat())
        }
        val bindings = doc.getJSONArray("bindings").objects(512).map { b ->
            SavedInputBindings(b.getString("id"), b.getString("name"), b.getBoolean("physical"),
                b.optionalString("layout"),
                b.getJSONObject("controls").actions(28).mapKeys { requireNotNull(InputControl.fromId(it.key)) },
                b.getJSONObject("elements").actions(64),
                b.optJSONObject("clicks")?.actions(64).orEmpty())
        }
        val profiles = doc.getJSONArray("profiles").objects(64).map { p ->
            val parts = p.getJSONObject("parts")
            SavedInputProfile(p.getString("id"), p.getString("name"), p.getString("base"),
                InputRole.entries.associateWith { role ->
                    val part = parts.getJSONObject(role.name)
                    InputPart(part.getString("bindings"), part.optionalString("layout"))
                })
        }
        val selections = doc.optJSONObject("selections")?.let { saved ->
            require(saved.length() <= 2)
            saved.keys().asSequence().associateWith { mode ->
                val value = saved.getJSONObject(mode)
                val parts = value.getJSONObject("parts")
                require(parts.length() <= InputRole.entries.size)
                val profile = value.getString("profile")
                InputSelection(profile,
                    parts.keys().asSequence().associate { role -> InputRole.valueOf(role) to parts.getString(role) },
                    value.optBoolean("profileSelected", profile != InputProfiles.AUTO || parts.length() == 0))
            }
        }.orEmpty()
        InputLibrary(profiles, layouts, bindings, doc.getString("selected"), doc.getString("steam"),
            doc.getString("desktop"), selections).validate()
    }.getOrNull()

    private fun JSONArray.objects(limit: Int): List<JSONObject> {
        require(length() <= limit)
        return (0 until length()).map { getJSONObject(it) }
    }

    private fun JSONObject.actions(limit: Int): Map<String, InputAction> {
        require(length() <= limit)
        return keys().asSequence().associateWith { requireNotNull(InputProfiles.decode(getJSONObject(it))) }
    }

    private fun JSONObject.optionalString(key: String): String? = if (isNull(key)) null else getString(key)
}
