package app.gamenative.wow.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The default WoW layout is DroidDeck's stock gamepad: all-native pad bindings, no keyboard. */
class InputDefaultsProfileTest {
    @Test
    fun activeProfileCarriesNativePadActions() {
        val library = InputLibraries.defaults()
        val game = library.compileActive(isDesktop = false)
        // Stock elements use legacy ids and fall through to Native() without explicit actions.
        val elements = game.elements[InputRole.PRIMARY].orEmpty()
        assertTrue(elements.isEmpty())
    }

    @Test
    fun defaultLayoutIsTheDroidDeckGamepad() {
        val library = InputLibraries.defaults()
        val layout = library.layouts.first { it.id == "wow.default" }
        assertEquals("DroidDeck gamepad", layout.name)
        assertTrue(layout.editable)
        // The stock gamepad: shoulder pills, both sticks, dpad cross, ABXY diamond, SELECT/START.
        val controls = layout.elements.map { it.control }
        for (control in listOf(InputControl.LT, InputControl.LB, InputControl.RB, InputControl.RT,
            InputControl.LS, InputControl.RS, InputControl.UP, InputControl.LEFT, InputControl.RIGHT,
            InputControl.DOWN, InputControl.Y, InputControl.X, InputControl.B, InputControl.A,
            InputControl.SELECT, InputControl.START)) {
            assertTrue("missing ${control.id}", control in controls)
        }
        // Neutral DroidDeck look: no Steam-blue tint.
        assertEquals(null, layout.style.tint)
    }

    @Test
    fun defaultBindingsCarryNoKeyboardOrMouseMapping() {
        val library = InputLibraries.defaults()
        val bindings = library.bindings.first { it.id == "game.primary" }
        assertTrue(bindings.elements.isEmpty())
        assertTrue(bindings.controls.isEmpty())
        assertTrue(bindings.clicks.isEmpty())
    }

    @Test
    fun stockElementsResolveToNativePadBindings() {
        val library = InputLibraries.defaults()
        val layout = library.layouts.first { it.id == "wow.default" }
        val bindings = library.bindings.first { it.id == "game.primary" }
        for (element in layout.elements) {
            assertTrue("${element.id} not native", bindings.action(element) is InputAction.Native)
        }
        // Stick clicks fall through to the native L3/R3 pad buttons.
        val look = layout.elements.first { it.control == InputControl.RS }
        assertTrue(bindings.clickAction(look) is InputAction.Native)
    }
}
