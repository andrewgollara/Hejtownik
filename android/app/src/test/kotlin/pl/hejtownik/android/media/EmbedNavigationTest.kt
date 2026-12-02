package pl.hejtownik.android.media

import pl.hejtownik.core.link.EmbedSpec
import pl.hejtownik.core.link.embedSpecOrNull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class EmbedNavigationTest {

    private val youtube: EmbedSpec = assertNotNull(embedSpecOrNull("https://youtu.be/dQw4w9WgXcQ"))

    @Test
    fun theProvidersOwnPagesLoadInTheEmbedWithOrWithoutATouch() {
        for (url in listOf(
            "https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ",
            "https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ?controls=1",
            "https://youtube-nocookie.com/embed/other",
        )) {
            assertEquals(EmbedNavigation.Allow, embedNavigationFor(youtube, url, hasGesture = false), url)
            assertEquals(EmbedNavigation.Allow, embedNavigationFor(youtube, url, hasGesture = true), url)
        }
    }

    @Test
    fun aLinkThePersonPressedGoesToTheBrowser() {
        for (url in listOf(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            "https://www.google.com/",
            "http://example.com/a",
            "https://youtube-nocookie.com.evil.example/embed/x",
            "https://evil-youtube-nocookie.com/embed/x",
            "https://www.youtube-nocookie.com@evil.example/",
            "https://www.youtube-nocookie.com:8443/embed/x",
        )) {
            assertEquals(EmbedNavigation.OpenExternally(url), embedNavigationFor(youtube, url, hasGesture = true), url)
        }
    }

    @Test
    fun theSameLinkWithoutATouchIsIgnoredSoNothingOpensByItself() {
        for (url in listOf("https://www.youtube.com/watch?v=dQw4w9WgXcQ", "https://evil.example/", "http://example.com/a")) {
            assertEquals(EmbedNavigation.Ignore, embedNavigationFor(youtube, url, hasGesture = false), url)
        }
    }

    @Test
    fun noSchemeButWebIsEverHandedToAnything() {
        for (url in listOf(
            "javascript:alert(1)", "data:text/html,<b>x</b>", "file:///sdcard/a.html", "content://media/external/1", "intent://x#Intent;scheme=https;end",
            "market://details?id=com.google.android.youtube", "vnd.youtube:dQw4w9WgXcQ", "mailto:a@b.pl", "tel:112", "about:blank", "blob:https://x/1",
            "//evil.example/", "/relative", "", " ", "ftp://example.com/a", "https:", "https://",
        )) {
            assertEquals(EmbedNavigation.Ignore, embedNavigationFor(youtube, url, hasGesture = true), url)
            assertEquals(EmbedNavigation.Ignore, embedNavigationFor(youtube, url, hasGesture = false), url)
        }
    }

    @Test
    fun anotherProvidersPageIsNotThisProvidersToLoad() {
        val tiktok = assertNotNull(embedSpecOrNull("https://www.tiktok.com/@a/video/6718335390845095173"))
        assertEquals(EmbedNavigation.Allow, embedNavigationFor(tiktok, "https://www.tiktok.com/embed/v2/6718335390845095173", hasGesture = false))
        assertEquals(
            EmbedNavigation.OpenExternally("https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ"),
            embedNavigationFor(tiktok, "https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ", hasGesture = true),
        )
    }

    @Test
    fun aPressedLinkInAHiddenFrameOrAfterARedirectIsIgnored() {
        val url = "https://www.google.com/"
        assertEquals(EmbedNavigation.OpenExternally(url), embedNavigationFor(youtube, url, hasGesture = true, isMainFrame = true, isRedirect = false))
        assertEquals(EmbedNavigation.Ignore, embedNavigationFor(youtube, url, hasGesture = true, isMainFrame = false, isRedirect = false), "a frame inside the page")
        assertEquals(EmbedNavigation.Ignore, embedNavigationFor(youtube, url, hasGesture = true, isMainFrame = true, isRedirect = true), "a redirect, whatever the touch flag says")
        assertEquals(EmbedNavigation.Ignore, embedNavigationFor(youtube, url, hasGesture = true, isMainFrame = false, isRedirect = true))
    }

    @Test
    fun theProvidersOwnPlayerPageStillLoadsInAFrameOrAfterARedirect() {
        val player = "https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ"
        assertEquals(EmbedNavigation.Allow, embedNavigationFor(youtube, player, hasGesture = false, isMainFrame = false, isRedirect = true))
    }

    @Test
    fun theRestOfAProvidersSiteIsAnOrdinaryPageForTheBrowser() {
        val tiktok = assertNotNull(embedSpecOrNull("https://www.tiktok.com/@a/video/6718335390845095173"))
        val streamable = assertNotNull(embedSpecOrNull("https://streamable.com/g8l1sj"))
        val vimeo = assertNotNull(embedSpecOrNull("https://vimeo.com/76979871"))
        for ((spec, url) in listOf(
            tiktok to "https://www.tiktok.com/@a/video/1",
            tiktok to "https://www.tiktok.com/login",
            streamable to "https://streamable.com/login",
            streamable to "https://streamable.com/g8l1sj",
            youtube to "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            youtube to "https://www.youtube-nocookie.com/watch?v=dQw4w9WgXcQ",
            vimeo to "https://player.vimeo.com/other",
        )) {
            assertEquals(EmbedNavigation.OpenExternally(url), embedNavigationFor(spec, url, hasGesture = true), url)
            assertEquals(EmbedNavigation.Ignore, embedNavigationFor(spec, url, hasGesture = false), url)
        }
    }

    @Test
    fun theWebViewCancelsEveryLoadThatIsNotTheProvidersOwnPage() {
        assertEquals(false, EmbedNavigation.Allow.cancelsLoad())
        assertEquals(true, EmbedNavigation.OpenExternally("https://www.google.com/").cancelsLoad())
        assertEquals(true, EmbedNavigation.Ignore.cancelsLoad())
    }
}
