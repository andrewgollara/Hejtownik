package pl.hejtownik.designsystem.component

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GeneratedBannerTest {

    @Test
    fun theSameNameAlwaysGivesTheSameField() {
        assertEquals(bannerCookies("kasia"), bannerCookies("kasia"))
    }

    @Test
    fun caseAndBlanksAroundTheNameDoNotChangeIt() {
        assertEquals(bannerCookies("kasia"), bannerCookies("  Kasia "))
    }

    @Test
    fun differentNamesGiveDifferentFields() {
        val names = listOf("kasia", "alaMAkota", "user_10", "Zażółć", "a", "b", "")
        assertEquals(names.size, names.map { bannerCookies(it) }.toSet().size)
    }

    @Test
    fun everyCookieIsWithinTheBannerAndItsChoices() {
        for (name in listOf("kasia", "", "ŁÓDŹ", "x".repeat(10_000), "😀")) {
            val cookies = bannerCookies(name)
            assertEquals(BannerCookieCount, cookies.size)
            for (c in cookies) {
                assertTrue(c.x in 0f..1f && c.y in 0f..1f, "$name: a cookie centre is off the banner: $c")
                assertTrue(c.size in 0.5f..1.3f, "$name: size ${c.size}")
                assertTrue(c.rotation in 0f..360f)
                assertTrue(c.tone in 0 until BannerTones && c.shape in 0 until BannerShapes, "$name: $c")
            }
        }
    }

    @Test
    fun theCookiesSpreadAcrossTheWholeWidth() {
        val xs = bannerCookies("kasia").map { it.x }
        assertTrue(xs.min() < 0.2f && xs.max() > 0.8f, "the field leaves an end bare: $xs")
    }
}
