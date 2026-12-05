package app.gamenative.wow.input

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object InputProfiles {
    const val AUTO = "auto"

    fun selection(context: Context): String = InputLibraries.read(context).selected

    fun select(context: Context, id: String) {
        InputLibraries.update(context) { library ->
            require(id == AUTO || library.profiles.any { it.id == id })
            library.copy(selected = id, selections = emptyMap())
        }
    }

    fun active(context: Context, desktop: Boolean): InputProfile =
        InputLibraries.read(context).compileActive(desktop)

    fun read(context: Context, id: String): InputProfile =
        InputLibraries.read(context).compile(id)

    fun save(context: Context, profile: InputProfile) {
        InputLibraries.update(context) { library ->
            val definition = library.profile(profile.id)
            var updated = library
            for (role in InputRole.entries) {
                val preset = updated.preset(definition.binding(role))
                updated = updated.withPreset(preset.copy(
                    controls = profile.bindings[role].orEmpty(),
                    elements = profile.elements[role].orEmpty(),
                    clicks = profile.clicks[role].orEmpty(),
                ))
            }
            updated
        }
    }

    fun reset(context: Context, id: String) {
        InputLibraries.update(context) { it.resetProfile(id) }
    }

    fun resetAll(context: Context) {
        WoWInputPrefs.prefs(context).edit().remove("library").apply()
        InputSurfaceLayout.resetAll(context)
    }

    internal fun encode(action: InputAction): JSONObject = JSONObject().apply {
        when (action) {
            is InputAction.Native -> { put("type", "native"); action.target?.let { put("target", it.id) } }
            InputAction.Disabled -> put("type", "disabled")
            is InputAction.Keys -> { put("type", "keys"); put("codes", JSONArray(action.codes)) }
            is InputAction.MouseButton -> { put("type", "button"); put("code", action.code) }
            is InputAction.Command -> { put("type", "command"); put("command", action.command.name) }
            is InputAction.Directions -> {
                put("type", "directions")
                put("codes", JSONArray(listOf(action.up, action.right, action.down, action.left)))
                action.diagonals?.let { put("diagonals", JSONArray(it)) }
            }
            is InputAction.Pointer -> { put("type", "pointer"); put("speed", action.speed.toDouble()) }
            is InputAction.Scroll -> { put("type", "scroll"); put("speed", action.speed.toDouble()); put("horizontal", action.horizontal) }
        }
    }

    internal fun decode(json: JSONObject): InputAction? = runCatching {
        when (json.getString("type")) {
            "native" -> InputAction.Native(if (json.has("target")) InputControl.fromId(json.getString("target")) ?: return null else null)
            "disabled" -> InputAction.Disabled
            "keys" -> InputAction.Keys(json.getJSONArray("codes").let { a -> (0 until a.length()).map { a.getInt(it) } })
            "button" -> InputAction.MouseButton(json.getInt("code"))
            "command" -> InputAction.Command(InputCommand.valueOf(json.getString("command")))
            "directions" -> json.getJSONArray("codes").let {
                InputAction.Directions(it.getInt(0), it.getInt(1), it.getInt(2), it.getInt(3),
                    json.optJSONArray("diagonals")?.let { d -> (0 until d.length()).map { i -> d.getInt(i) } })
            }
            "pointer" -> InputAction.Pointer(json.getDouble("speed").toFloat())
            "scroll" -> InputAction.Scroll(json.getDouble("speed").toFloat(), json.optBoolean("horizontal", false))
            else -> null
        }
    }.getOrNull()
}
