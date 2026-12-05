package app.gamenative.wow.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** default library is what every first launch compiles before any user edit; it must validate. */
class InputDefaultsTest {
    @Test
    fun defaultsValidateAndCompile() {
        val library = InputLibraries.defaults()
        assertTrue(library.layouts.isNotEmpty())
        assertNotNull(library.profiles.firstOrNull { it.id == InputProfile.GAME })
        val game = library.compileActive(isDesktop = false)
        assertTrue(game.elements[InputRole.PRIMARY].orEmpty().isNotEmpty())
        assertEquals(InputProfile.GAME, library.compile(InputProfile.GAME).id)
    }
}
