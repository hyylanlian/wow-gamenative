package app.gamenative.wow.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The default WoW layout: pad-native everywhere, no keyboard or mouse game mappings. */
class WoWInputLayoutsTest {

    private val library = InputLibraries.defaults()
    private val layout = library.layouts.first { it.id == "wow.default" }
    private val bindings = library.bindings.first { it.id == "game.primary" }

    private fun action(id: String): InputAction = requireNotNull(bindings.elements[id]) { "no action for $id" }

    @Test
    fun everyElementIdIsUnique() {
        val ids = layout.elements.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun movementAndLookAreNativePadBindings() {
        assertEquals(InputAction.Native(InputControl.LS), action("wow:move"))
        assertEquals(InputAction.Native(InputControl.RS), action("wow:look"))
        // Stick clicks fall through to the native L3/R3 pad buttons; no mouse button anywhere.
        assertEquals(null, bindings.clicks["wow:look"])
    }

    @Test
    fun actionClusterAndBarsArePadNative() {
        val expected = listOf(
            "wow:jump", "wow:bar1", "wow:bar2", "wow:bar3",
            "wow:tab", "wow:interact", "wow:shift", "wow:ctrl", "wow:map",
        )
        for (id in expected) {
            assertTrue("binding for $id", action(id) is InputAction.Native)
        }
    }

    @Test
    fun everyElementHasAnActionAndNoGameKeyIsMapped() {
        for (element in layout.elements) {
            assertTrue("missing action for ${element.id}", element.id in bindings.elements)
        }
        val mapped = bindings.elements.values.filter {
            it is InputAction.Keys || it is InputAction.Directions || it is InputAction.MouseButton
        }
        assertEquals("keyboard/mouse mappings remain: $mapped", 0, mapped.size)
    }

    @Test
    fun theDefaultLayoutIsEditableAndTranslucent() {
        assertTrue(layout.editable)
        assertEquals(75, layout.style.opacity)
    }
}
