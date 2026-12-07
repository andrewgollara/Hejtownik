package pl.hejtownik.android.media

import pl.hejtownik.core.link.EmbedProvider
import kotlin.test.Test
import kotlin.test.assertEquals

class EmbedRequestHeadersTest {

    @Test
    fun youtubeIsToldWhichAppAsksForItsPlayer() {
        assertEquals(mapOf("Referer" to "https://pl.hejtownik.app", "Sec-GPC" to "1", "DNT" to "1"), embedRequestHeaders(EmbedProvider.YouTube))
    }

    @Test
    fun theOtherProvidersGetOnlyThePrivacySignals() {
        for (provider in EmbedProvider.entries.filter { it != EmbedProvider.YouTube }) {
            assertEquals(mapOf("Sec-GPC" to "1", "DNT" to "1"), embedRequestHeaders(provider), provider.name)
        }
    }
}
