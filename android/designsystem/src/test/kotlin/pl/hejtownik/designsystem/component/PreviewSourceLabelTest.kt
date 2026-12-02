package pl.hejtownik.designsystem.component

import kotlin.test.Test
import kotlin.test.assertEquals

class PreviewSourceLabelTest {

    private val dot = " · "

    @Test
    fun talkBackHearsTheTitleAndTheHost() {
        assertEquals("Nowe ustalenia, golero.pl", previewSpokenName(title = "Nowe ustalenia", host = "golero.pl", separator = ", "))
        assertEquals("Nowe ustalenia, golero.pl", previewSpokenName(title = "  Nowe ustalenia ", host = "golero.pl", separator = ", "))
    }

    @Test
    fun talkBackHearsTheHostAloneWhenThereIsNoTitle() {
        assertEquals("golero.pl", previewSpokenName(title = null, host = "golero.pl", separator = ", "))
        assertEquals("golero.pl", previewSpokenName(title = "   ", host = "golero.pl", separator = ", "))
    }

    @Test
    fun theHostAloneWhenThePageHasNoNameOfItsOwn() {
        assertEquals("golero.pl", previewSourceLabel(site = null, host = "golero.pl", separator = dot))
        assertEquals("golero.pl", previewSourceLabel(site = "", host = "golero.pl", separator = dot))
        assertEquals("golero.pl", previewSourceLabel(site = "   ", host = "golero.pl", separator = dot))
    }

    @Test
    fun aSiteNameThatIsTheHostIsNotRepeated() {
        assertEquals("golero.pl", previewSourceLabel(site = "golero.pl", host = "golero.pl", separator = dot))
        assertEquals("golero.pl", previewSourceLabel(site = "Golero.PL", host = "golero.pl", separator = dot))
    }

    @Test
    fun aDifferentSiteNameComesInFrontOfTheHost() {
        assertEquals("YouTube · youtube.com", previewSourceLabel(site = "YouTube", host = "youtube.com", separator = dot))
        assertEquals("Polskieradio24 · polskieradio24.pl", previewSourceLabel(site = " Polskieradio24 ", host = "polskieradio24.pl", separator = dot))
    }

    @Test
    fun aPageThatCallsItselfByAnotherSitesNameStillShowsItsRealHost() {

        assertEquals("youtube.com · evil.example", previewSourceLabel(site = "youtube.com", host = "evil.example", separator = dot))
    }
}
