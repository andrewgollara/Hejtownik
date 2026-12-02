package pl.hejtownik.designsystem.markdown

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShareTextTest {

    @Test
    fun aPostIsSharedAsItsPublicAddressOnHejtoPl() {
        assertEquals("https://www.hejto.pl/wpis/ala-ma-kota", hejtoPostUrl("ala-ma-kota"))
        assertEquals("https://www.hejto.pl/wpis/zażółć_gęślą.jaźń~2", hejtoPostUrl("zażółć_gęślą.jaźń~2"))
    }

    @Test
    fun aSlugThatIsNotAPlainSlugIsNotShared() {

        for (slug in listOf("", " ", ".", "..", "a/b", "a?b=c", "a#b", "a b", "a%2Fb", "a\\b", "a@evil", "a:b", "a\nb", "https://evil.example")) {
            assertNull(hejtoPostUrl(slug), "slug '$slug'")
        }
        val zeroWidthSpace = Char(0x200B).toString()
        assertNull(hejtoPostUrl("a${zeroWidthSpace}b"))
    }

    @Test
    fun blankTextIsNeverHandedToTheChooser() {

        val context: Context = ContextWrapper(null)
        assertFalse(context.shareText("", chooserTitle = null))
        assertFalse(context.shareText("  \n", chooserTitle = "Udostępnij"))
    }

    private class RecordingContext(private val failWith: RuntimeException? = null) : ContextWrapper(null) {
        var started = 0
        override fun startActivity(intent: Intent) {
            started++
            failWith?.let { throw it }
        }
    }

    private val standIn: (String, String?) -> Intent = { _, _ -> Intent() }

    @Test
    fun nonBlankTextIsHandedToTheSystemChooser() {
        val context = RecordingContext()
        var offered: Pair<String, String?>? = null
        val chooserFor: (String, String?) -> Intent = { text, title ->
            offered = text to title
            Intent()
        }
        assertTrue(context.startSharing("https://www.hejto.pl/wpis/ala-ma-kota", "Udostępnij wpis", chooserFor))
        assertEquals(1, context.started)
        assertEquals("https://www.hejto.pl/wpis/ala-ma-kota" to "Udostępnij wpis", offered)
    }

    @Test
    fun blankTextStartsNothingAndAsksForNoChooser() {
        val context = RecordingContext()
        assertFalse(context.startSharing(" ", null) { _, _ -> error("no chooser may be built for blank text") })
        assertEquals(0, context.started)
    }

    @Test
    fun aDeviceWithNothingToShareToIsNotACrash() {
        assertFalse(RecordingContext(ActivityNotFoundException("no share target")).startSharing("tekst", null, standIn))
        assertFalse(RecordingContext(SecurityException("not allowed")).startSharing("tekst", null, standIn))
    }

    @Test
    fun slugsAcceptedForSharingAreExactlyTheOnesTheLinkClassifierAccepts() {

        for (slug in listOf("a", "ala-ma-kota", "ąę", "a.b", "a_b", "a~b", "123")) {
            assertEquals(HejtoLink.Post(slug), classifyHejtoLink("/wpis/$slug"), slug)
            assertEquals("https://www.hejto.pl/wpis/$slug", hejtoPostUrl(slug), slug)
        }
        for (slug in listOf("a%3Fb", "a%2Fb", "%2E%2E")) {
            assertEquals(HejtoLink.External("https://www.hejto.pl/wpis/$slug"), classifyHejtoLink("/wpis/$slug"), slug)
            assertNull(hejtoPostUrl(slug), slug)
        }
    }
}
