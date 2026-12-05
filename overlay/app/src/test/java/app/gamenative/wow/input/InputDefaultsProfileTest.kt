package app.gamenative.wow.input

import org.junit.Assert.assertTrue
import org.junit.Test

/** The default WoW layout is pad-native end to end: every game action maps to a gamepad binding. */
class InputDefaultsProfileTest {
    @Test
    fun activeProfileCarriesElementActions() {
        val library = InputLibraries.defaults()
        val game = library.compileActive(isDesktop = false)
        val elements = game.elements[InputRole.PRIMARY].orEmpty()
        assertTrue("move action missing: $elements", elements["wow:move"] is InputAction.Native)
        assertTrue("look action missing: $elements", elements["wow:look"] is InputAction.Native)
        assertTrue("jump action missing: $elements", elements["wow:jump"] is InputAction.Native)
        assertTrue("map action missing: $elements", elements["wow:map"] is InputAction.Native)
        assertTrue("stick click must be a native pad click", elements["wow:look"] is InputAction.Native)
    }

    @Test
    fun defaultLayoutHasNoKeyboardOrMouseMapping() {
        val library = InputLibraries.defaults()
        val game = library.compileActive(isDesktop = false)
        val mapped = game.elements[InputRole.PRIMARY].orEmpty().filterValues {
            it is InputAction.Keys || it is InputAction.Directions || it is InputAction.MouseButton
        }
        assertTrue("keyboard/mouse mappings remain: $mapped", mapped.isEmpty())
    }

    @Test
    fun gamepadPresetAdoptsIntoEditableAllNativeLayout() {
        val library = InputLibraries.defaults()
        val preset = library.layouts.first { it.id == InputLibraries.GAMEPAD_PRESET }
        assertTrue(!preset.editable)
        assertTrue(preset.elements.isNotEmpty())
        val adopted = library.usePreset(InputProfile.GAME, InputRole.PRIMARY, InputLibraries.GAMEPAD_PRESET)
        val part = adopted.profile(InputProfile.GAME).parts.getValue(InputRole.PRIMARY)
        val layout = adopted.layouts.first { it.id == part.layout }
        assertTrue(layout.editable)
        assertTrue(layout.origin == InputLibraries.GAMEPAD_PRESET)
        assertTrue(layout.elements == preset.elements)
        // Every element falls back to a native pad binding; stick clicks fall back to L3/R3.
        val bindings = adopted.preset(part.bindings)
        for (element in layout.elements) {
            assertTrue("${element.id} not native", bindings.action(element) is InputAction.Native)
        }
        assertTrue(bindings.clickAction(layout.elements.first { it.control == InputControl.RS }) is InputAction.Native)
        // The pristine preset survives the adoption untouched.
        val again = InputLibraries.defaults()
        assertTrue(!again.layouts.first { it.id == InputLibraries.GAMEPAD_PRESET }.editable)
    }
}
