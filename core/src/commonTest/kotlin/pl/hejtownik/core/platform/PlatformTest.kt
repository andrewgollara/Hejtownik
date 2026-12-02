package pl.hejtownik.core.platform

import pl.hejtownik.core.HejtownikCore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlatformTest {

    @Test
    fun userAgentIsHonestAndNamesThePlatform() {
        val ua = defaultUserAgent()
        assertEquals("Hejtownik/${HejtownikCore.VERSION} (${platformName()})", ua)
        assertTrue(platformName() in setOf("Android", "iOS", "JVM"), platformName())
        assertTrue(Regex("""^Hejtownik/\d+\.\d+\.\d+ \((Android|iOS|JVM)\)$""").matches(ua), ua)
    }

    @Test
    fun platformEngineCanBeCreatedAndClosed() {
        val engine = createHttpClientEngine()
        engine.close()
    }
}
