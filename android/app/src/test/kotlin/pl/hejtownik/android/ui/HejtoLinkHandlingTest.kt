package pl.hejtownik.android.ui

import androidx.compose.ui.platform.UriHandler
import pl.hejtownik.designsystem.markdown.HejtoLink
import pl.hejtownik.designsystem.markdown.classifyHejtoLink
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HejtoLinkHandlingTest {

    private class RecordingHandler : UriHandler {
        val opened = mutableListOf<String>()
        override fun openUri(uri: String) {
            opened += uri
        }
    }

    @Test
    fun anExternalWebLinkIsOpened() {
        val handler = RecordingHandler()
        assertTrue(handler.open(HejtoLink.External("https://example.com/x"), Visits()))
        assertEquals(listOf("https://example.com/x"), handler.opened)
    }

    private class Visits {
        val posts = mutableListOf<String>()
        val profiles = mutableListOf<String>()
        val tags = mutableListOf<String>()
    }

    private fun UriHandler.open(link: HejtoLink, visits: Visits): Boolean =
        openHejtoLink(link, onOpenPost = { visits.posts += it }, onOpenProfile = { visits.profiles += it }, onOpenTag = { visits.tags += it })

    @Test
    fun aMentionOpensTheProfileInTheAppAndNeverTheBrowser() {
        val handler = RecordingHandler()
        val visits = Visits()
        assertTrue(handler.open(HejtoLink.Mention("kasia"), visits))
        assertTrue(handler.open(HejtoLink.Mention("Jan.Kowalski_2"), visits))
        assertEquals(listOf("kasia", "Jan.Kowalski_2"), visits.profiles)
        assertEquals(emptyList(), visits.tags + visits.posts)
        assertEquals(emptyList(), handler.opened)
    }

    @Test
    fun aHashtagOpensTheTagPageInTheAppAndNeverTheBrowser() {
        val handler = RecordingHandler()
        val visits = Visits()
        assertTrue(handler.open(HejtoLink.Tag("kotlin"), visits))
        assertTrue(handler.open(HejtoLink.Tag("#żółć"), visits))
        assertEquals(listOf("kotlin", "żółć"), visits.tags)
        assertEquals(emptyList(), visits.profiles + visits.posts)
        assertEquals(emptyList(), handler.opened)
    }

    @Test
    fun aMentionOrHashtagThatIsNotAPlainNameGoesNowhereAtAll() {

        val handler = RecordingHandler()
        val visits = Visits()
        for (name in listOf("", " ", "..", "a/b", "a b", "a?x=1", "a#b", "x".repeat(200), "ka" + Char(10) + "sia", Char(8238).toString() + "x")) {
            assertFalse(handler.open(HejtoLink.Mention(name), visits), "mention [$name]")
            assertFalse(handler.open(HejtoLink.Tag(name), visits), "tag [$name]")
        }
        assertEquals(emptyList(), visits.profiles + visits.tags + visits.posts)
        assertEquals(emptyList(), handler.opened)
    }

    @Test
    fun hostileMarkdownLinksToProfilesAndTagsNeverOpenAnythingOutsideTheApp() {

        val handler = RecordingHandler()
        val visits = Visits()
        val links = listOf(
            "https://www.hejto.pl/uzytkownik/a%2Fb", "/uzytkownik/..", "/uzytkownik/%2e%2e", "/tag/a%2Fb", "/tag/%2e%2e/x",
            "https://hejto.pl.evil.example/uzytkownik/kasia", "https://www.hejto.pl@evil.example/tag/kot",
        )
        for (url in links) {
            val link = classifyHejtoLink(url)
            val opened = handler.open(link, visits)
            if (link is HejtoLink.External) {

                assertEquals(emptyList(), visits.profiles + visits.tags, url)
            } else {
                assertFalse(opened, url)
            }
        }
        assertEquals(emptyList(), visits.profiles + visits.tags + visits.posts)
    }

    @Test
    fun externalLinksWithAnyOtherSchemeAreNotOpened() {
        val handler = RecordingHandler()
        for (url in listOf("javascript:alert(1)", "intent:#Intent;end", "file:///sdcard/x", "content://x/y", "JAVASCRIPT:alert(1)", "java\tscript:alert(1)")) {
            assertFalse(handler.open(HejtoLink.External(url), Visits()), url)
        }
        assertEquals(emptyList(), handler.opened)
    }

    @Test
    fun aHejtoPostLinkOpensThePostInTheAppAndNeverTheBrowser() {
        val handler = RecordingHandler()
        val opened = mutableListOf<String>()
        assertTrue(handler.openHejtoLink(HejtoLink.Post("ala-ma-kota"), onOpenPost = { opened += it }, onOpenProfile = ::noName, onOpenTag = ::noName))
        assertEquals(listOf("ala-ma-kota"), opened)
        assertEquals(emptyList(), handler.opened)
    }

    private fun noName(name: String) = Unit
}
