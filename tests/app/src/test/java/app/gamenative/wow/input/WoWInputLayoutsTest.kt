package app.gamenative.wow.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The default WoW layout: DroidDeck's stock gamepad, pad-native everywhere. */
class WoWInputLayoutsTest {

    private val library = InputLibraries.defaults()
    private val layout = library.layouts.first { it.id == "wow.default" }

    @Test
    fun everyElementIdIsUnique() {
        val ids = layout.elements.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun theGamepadGeometryMatchesDroidDeckStock() {
        fun at(control: InputControl) = layout.elements.first { it.control == control }
        assertEquals(.02f, at(InputControl.LT).x, 1e-6f)
        assertEquals(.78f, at(InputControl.RT).x, 1e-6f)
        assertEquals(.4f, at(InputControl.LS).width, 1e-6f)
        assertEquals(.58f, at(InputControl.RS).x, 1e-6f)
        assertEquals(InputButtonShape.PILL, at(InputControl.LB).buttonShape)
        assertEquals(InputButtonShape.CIRCLE, at(InputControl.A).buttonShape)
        assertEquals(.72f, at(InputControl.A).x, 1e-6f)
        assertEquals(.43f, at(InputControl.A).y, 1e-6f)
        assertEquals(.14f, at(InputControl.UP).x, 1e-6f)
        assertEquals(.86f, at(InputControl.DOWN).y, 1e-6f)
    }

    @Test
    fun noElementCarriesAKeyboardOrMouseAction() {
        val bindings = library.bindings.first { it.id == "game.primary" }
        val mapped = bindings.elements.values.filter {
            it is InputAction.Keys || it is InputAction.Directions || it is InputAction.MouseButton
        }
        assertEquals("keyboard/mouse mappings remain: $mapped", 0, mapped.size)
    }

    @Test
    fun theDefaultLayoutIsEditableAndNeutral() {
        assertTrue(layout.editable)
        assertEquals(null, layout.style.tint)
        assertEquals(75, layout.style.opacity)
    }
}
