package app.gamenative.wow.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InputLayoutFileTest {

    private fun layout(): Pair<SavedInputLayout, SavedInputBindings> {
        val elements = listOf(
            InputSurfaceElement(InputControl.LS, .02f, .52f, .26f, .34f, id = "wow:move", kind = InputElementKind.STICK),
            InputSurfaceElement(InputControl.A, .86f, .66f, .11f, .10f, id = "wow:jump", name = "Jump"),
        )
        val bindings = SavedInputBindings(
            id = "b", name = "b", physical = false, layoutId = "l",
            elements = mapOf(
                "wow:move" to InputAction.Directions(up = 17, right = 32, down = 31, left = 30),
                "wow:jump" to InputAction.Keys(listOf(57)),
            ),
            controls = emptyMap(),
        )
        return SavedInputLayout("l", "wow-layout", elements) to bindings
    }

    @Test
    fun exportingAnImportedLayoutKeepsItsKeys() {
        val (layout, bindings) = layout()
        val raw = requireNotNull(InputLayoutFile.export(layout, bindings, width = 1920, height = 1080))
        val keys = requireNotNull(InputLayoutFile.parse(raw, width = 1920, density = 2f))
        assertEquals(2, keys.size)
        assertTrue(keys.any { key -> key.codes.contains(57) })
        assertTrue(keys.any { key -> key.codes.firstOrNull() == 17 && key.codes.size >= 4 })
    }

    @Test
    fun theFileNameIsSafeForStorage() {
        val (layout, _) = layout()
        assertEquals("wow-layout.icp", InputLayoutFile.fileName(layout))
    }

    @Test
    fun junkIsRejectedInsteadOfCrashing() {
        assertEquals(null, InputLayoutFile.parse("not a layout", width = 1920, density = 2f))
    }
}
