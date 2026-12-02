package pl.hejtownik.android.media

import pl.hejtownik.core.link.EmbedProvider
import kotlin.test.Test
import kotlin.test.assertEquals

class EmbedRequestHeadersTest {

    @Test
    fun youtubeIsToldWhichAppAsksForItsPlayer() {
        assertEquals(mapOf("Referer" to "https://pl.hejtownik.app"), embedRequestHeaders(EmbedProvider.YouTube))
    }

    @Test
    fun theOtherProvidersGetNoHeaderAtAll() {
        for (provider in EmbedProvider.entries.filter { it != EmbedProvider.YouTube }) {
            assertEquals(emptyMap(), embedRequestHeaders(provider), provider.name)
        }
    }
}
