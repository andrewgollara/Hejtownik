package pl.hejtownik.core

import kotlin.test.Test
import kotlin.test.assertEquals

class HejtownikCoreTest {
    @Test
    fun coreIsNamedHejtownik() {
        assertEquals("Hejtownik", HejtownikCore.NAME)
    }
}
