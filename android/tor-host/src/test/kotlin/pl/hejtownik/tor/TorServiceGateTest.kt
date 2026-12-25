package pl.hejtownik.tor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class TorServiceGateTest {
    @Test
    fun theServiceRefusesToInitialiseBeforeTheVerifiedLoad() {
        val failure = assertFailsWith<UnsatisfiedLinkError> { Class.forName("org.torproject.jni.TorService") }
        assertEquals(true, failure.message?.contains("TorNativeLibrary"), "the message must point at the one way to load: ${failure.message}")
    }

    @Test
    fun theProcessWideLoaderIsNotLoadedByDefault() {
        assertFailsWith<UnsatisfiedLinkError> { TorNativeLibrary.requireLoaded() }
    }
}
