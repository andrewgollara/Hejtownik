package pl.hejtownik.core.link

import pl.hejtownik.core.model.ContentLink
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VideoLinksTest {

    private fun link(url: String, type: String? = "rich") = ContentLink(url = url, type = type)

    @Test
    fun theKnownVideoHostsAreRecognisedWhateverTheShapeOfTheirUrl() {
        val videoUrls = listOf(
            "https://www.youtube.com/watch?v=fQHEBL9Izn0&feature=youtu.be",
            "https://m.youtube.com/shorts/VLR3rVf4X5M",
            "https://youtube.com/shorts/4UG3H1Bl-kg?is=smzsOinnnP4udC2N",
            "https://music.youtube.com/watch?v=KBYOz2ojps4",
            "https://youtu.be/fQHEBL9Izn0",
            "https://www.youtube-nocookie.com/embed/fQHEBL9Izn0",
            "https://streamable.com/g8l1sj",
            "https://streamable.com/e/g8l1sj",
            "https://www.tiktok.com/@user/video/7300000000000000000",
            "https://vm.tiktok.com/ZMabc123/",
            "https://vimeo.com/76979871",
            "https://player.vimeo.com/video/76979871",
            "HTTPS://WWW.YOUTUBE.COM/watch?v=abc",
            "http://www.youtube.com/watch?v=abc",
        )
        for (url in videoUrls) {
            assertTrue(isKnownVideoHost(url), url)
            assertTrue(link(url).isVideoLink(), url)
        }
    }

    @Test
    fun otherSitesAreNotVideoHostsEvenWhenTheyMentionOne() {
        val notVideo = listOf(
            "https://www.rmf24.pl/fakty/swiat/news-x,nId,1",
            "https://hejtostats.pl/pletwalztwarogu",
            "https://www.hejto.pl/wpis/film-z-youtube-com",
            "https://example.com/?u=https://www.youtube.com/watch?v=abc",
            "https://example.com/youtube.com",
            "https://example.com/#youtube.com",
            "https://x.com/RepYassAnsari/status/2118054336077127797",
        )
        for (url in notVideo) {
            assertFalse(isKnownVideoHost(url), url)
            assertFalse(link(url).isVideoLink(), url)
        }
    }

    @Test
    fun lookAlikeHostsAreNotVideoHosts() {
        val hostile = listOf(
            "https://youtube.com.evil.com/watch?v=abc",
            "https://www.youtube.com.evil.com/watch?v=abc",
            "https://evil-youtube.com/watch?v=abc",
            "https://evilyoutube.com/watch?v=abc",
            "https://notyoutu.be/abc",
            "https://youtu.be.evil.example/abc",
            "https://streamable.com.evil.example/abc",
            "https://mystreamable.com/abc",
            "https://tiktok.com.cn.evil.example/@u/video/1",
            "https://vimeo.com.evil.example/1",
            "https://youtube.com@evil.com/watch?v=abc",
            "https://user:pw@youtube.com/watch?v=abc",
            "https://youtube.com\\@evil.com/",
            "https://you${0x0442.toChar()}ube.com/watch?v=abc",
            "https://youtube.com./watch?v=abc",
            "https://tikto${0x212A.toChar()}.com/@u/video/1",
            "https://xn--youtub-8ya.com/watch?v=abc",
        )
        for (url in hostile) {
            assertFalse(isKnownVideoHost(url), url)
            assertFalse(link(url).isVideoLink(), url)
        }
    }

    @Test
    fun whatIsNotAWebAddressIsNotAVideoHost() {
        for (url in listOf("", "youtube.com/watch?v=abc", "//youtube.com/watch", "javascript:youtube.com", "ftp://youtube.com/x", "mailto:a@youtube.com", "data:text/html,youtube.com")) {
            assertFalse(isKnownVideoHost(url), url)
        }
    }

    @Test
    fun aLinkThePostMarksAsVideoIsAVideoOnAnyHost() {
        assertTrue(link("https://polskieradio24.pl/swiat/francuskie-szkoly", type = "video").isVideoLink())
        assertTrue(link("https://example.com/a", type = "VIDEO").isVideoLink(), "the type is compared without case")
        assertFalse(link("https://example.com/a", type = "rich").isVideoLink())
        assertFalse(link("https://example.com/a", type = null).isVideoLink())
        assertEquals(false, link("https://example.com/a", type = "photo").isVideoLink())
    }
}
