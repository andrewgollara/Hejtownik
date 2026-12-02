package pl.hejtownik.android.ui.profile

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import pl.hejtownik.android.profile.contrastRatio
import pl.hejtownik.designsystem.theme.HejtoDarkColorScheme
import pl.hejtownik.designsystem.theme.HejtoLightColorScheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProfileRingTest {

    @Test
    fun noRankColourMeansNoRing() {
        assertNull(profileRingColor(null, HejtoLightColorScheme.background))
    }

    @Test
    fun aColourThatIsNotSixHexDigitsMeansNoRing() {
        for (bad in listOf("red", "#fff", " #B266FF", "#B266FFAA", "")) {
            assertNull(profileRingColor(bad, HejtoLightColorScheme.background), "'$bad'")
        }
    }

    @Test
    fun aColourThatAlreadyReadsIsKeptExactly() {
        assertEquals(Color(0xFF2E7D32), profileRingColor("#2E7D32", HejtoLightColorScheme.background))
    }

    @Test
    fun anyColourHoldsThreeToOneOnTheLightAndTheDarkPage() {
        for (hex in listOf("#FFEB3B", "#9fee03", "#1A237E", "#B266FF", "#000000", "#FFFFFF")) {
            for (page in listOf(HejtoLightColorScheme.background, HejtoDarkColorScheme.background)) {
                val ring = checkNotNull(profileRingColor(hex, page)) { hex }
                val ratio = contrastRatio(ring.toArgb() and 0xFFFFFF, page.toArgb() and 0xFFFFFF)
                assertTrue(ratio >= 3.0, "$hex on $page: $ratio")
            }
        }
    }
}
