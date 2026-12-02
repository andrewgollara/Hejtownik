package pl.hejtownik.designsystem.component

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PreviewPictureTest {

    private val trusted = "https://i.ytimg.com/vi/x/hq.jpg"
    private val other = "https://golero.pl/a.png"

    @Test
    fun withTheSwitchOffOnlyTheTrustedAddressIsEverLoaded() {
        assertEquals(trusted, previewPictureUrl(trusted, other, otherSitesAllowed = false))
        assertEquals(trusted, previewPictureUrl(trusted, null, otherSitesAllowed = false))
        assertNull(previewPictureUrl(null, other, otherSitesAllowed = false), "a stranger's picture is not loaded unasked")
        assertNull(previewPictureUrl(null, null, otherSitesAllowed = false))
    }

    @Test
    fun withTheSwitchOnATrustedAddressStillWinsAndOtherSitesFillTheGap() {
        assertEquals(trusted, previewPictureUrl(trusted, other, otherSitesAllowed = true))
        assertEquals(other, previewPictureUrl(null, other, otherSitesAllowed = true))
        assertNull(previewPictureUrl(null, null, otherSitesAllowed = true))
    }

    @Test
    fun aBlankAddressIsNoAddress() {
        for (blank in listOf("", "   ")) {
            assertNull(previewPictureUrl(blank, blank, otherSitesAllowed = true), "blank=[$blank]")
            assertEquals(other, previewPictureUrl(blank, other, otherSitesAllowed = true))
            assertNull(previewPictureUrl(blank, other, otherSitesAllowed = false))
        }
    }

    @Test
    fun theLoadSwitchIsOffUntilSomeoneProvidesIt() {

        assertEquals(false, DefaultLoadPreviewsFromOtherSites)
    }
}
