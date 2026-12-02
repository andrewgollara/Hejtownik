package pl.hejtownik.android.root

import kotlin.test.Test
import kotlin.test.assertEquals

class RootUiStateTest {

    @Test
    fun eachVariantHasItsOwnFixedKey() {

        assertEquals("splash", RootUiState.Splash.contentKey)
        assertEquals("login", RootUiState.Login().contentKey)
        assertEquals("main", RootUiState.Main(username = null).contentKey)
    }

    @Test
    fun theKeyDoesNotDependOnThePayload() {

        assertEquals(
            RootUiState.Login().contentKey,
            RootUiState.Login(sessionExpired = true, fromGuest = true).contentKey,
        )
        assertEquals(
            RootUiState.Main(username = null).contentKey,
            RootUiState.Main(username = "kasia").contentKey,
        )
    }
}
