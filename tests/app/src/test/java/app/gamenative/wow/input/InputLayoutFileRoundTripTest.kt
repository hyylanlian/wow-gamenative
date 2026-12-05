package app.gamenative.wow.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/** The .icp interchange format (legacy winlator key layouts) must survive an export/parse round trip. */
class InputLayoutFileRoundTripTest {
    @Test
    fun exportedIcpParsesBackToSameKeys() {
        val layout = SavedInputLayout("t.layout", "test", listOf(
            InputSurfaceElement(InputControl.A, .1f, .2f, .05f, .08f, id = "k1", name = "K",
                buttonShape = InputButtonShape.CIRCLE),
        ))
        val bindings = SavedInputBindings("t.bindings", "test", false, "t.layout",
            elements = mapOf("k1" to InputAction.Keys(listOf(57))))
        val raw = InputLayoutFile.export(layout, bindings, 720, 1600)
        assertNotNull(raw)
        val parsed = InputLayoutFile.parse(raw!!, 720, 2f)
        assertNotNull(parsed)
        assertEquals(1, parsed!!.size)
        assertEquals(listOf(57), parsed.first().codes)
    }

    @Test
    fun nativePadElementsAreSkippedByTheKeyOnlyFormat() {
        val layout = SavedInputLayout("t.layout", "test", listOf(
            InputSurfaceElement(InputControl.A, .1f, .2f, .05f, .08f),
        ))
        val bindings = SavedInputBindings("t.bindings", "test", false, "t.layout",
            elements = mapOf("legacy:a" to InputAction.Native()))
        // A pad-only layout has no keyboard representation: export declines instead of writing an empty file.
        assertEquals(null, InputLayoutFile.export(layout, bindings, 720, 1600))
    }
}
