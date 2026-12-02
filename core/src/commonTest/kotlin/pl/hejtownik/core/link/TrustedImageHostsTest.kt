package pl.hejtownik.core.link

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TrustedImageHostsTest {

    @Test
    fun theHostsTheRecordedPreviewsActuallyUseAreTrusted() {

        for (url in listOf(
            "https://i.ytimg.com/vi/x62SWQr22L4/hqdefault.jpg",
            "https://www.youtube.com/s/desktop/abc/img/favicon_144x144.png",
            "https://cdn-cf-east.streamable.com/image/g8l1sj-screenshot515072.jpg?Expires=1&Key-Pair-Id=REDACTED&Signature=REDACTED",
            "https://cdn.hejto.pl/uploads/posts/videos/thumbnail/00000000000000000000000000000059.jpg",
            "https://hejto.pl/a.png",
            "https://i.vimeocdn.com/video/1234_640.jpg",
            "https://p16-sign-va.tiktokcdn.com/obj/a.jpeg",
            "https://p19-sign.tiktokcdn-eu.com/obj/a.jpeg",
            "https://YOUTUBE.com/favicon.ico",
        )) {
            assertTrue(isTrustedPreviewImage(url), url)
        }
    }

    @Test
    fun anyOtherSiteIsNotTrusted() {
        for (url in listOf(
            "https://golero.pl/wp-content/uploads/2026/08/a.png",
            "https://cdn6.polskieradio.pl/cdn/815443d1/img.jpeg",
            "https://www.rmf24.pl/a.jpg",
            "https://example.com/youtube.com/a.png",
            "https://example.com/a.png?u=https://i.ytimg.com/x.jpg",
            "https://example.com/#cdn.hejto.pl",
        )) {
            assertFalse(isTrustedPreviewImage(url), url)
        }
    }

    @Test
    fun lookAlikeHostsAreNotTrusted() {
        for (url in listOf(
            "https://cdn.hejto.pl.evil.example/a.png",
            "https://evil-hejto.pl/a.png",
            "https://nothejto.pl/a.png",
            "https://hejto.pl.evil.example/a.png",
            "https://i.ytimg.com.evil.example/a.png",
            "https://ytimg.com.cn/a.png",
            "https://myoutube.com/a.png",
            "https://youtube.com.evil.example/a.png",
            "https://fakestreamable.com/a.png",
            "https://streamable.com.evil.example/a.png",
            "https://vimeocdn.com.evil.example/a.png",
            "https://tiktokcdn.com.evil.example/a.png",
            "https://hejto.pl@evil.example/a.png",
            "https://user:pw@hejto.pl/a.png",
            "https://hejto.pl\\@evil.example/a.png",
            "https://hejt${0x043E.toChar()}.pl/a.png",
            "https://cdn.hejto.pl./a.png",
            "https://xn--hejto-6ya.pl/a.png",
        )) {
            assertFalse(isTrustedPreviewImage(url), url)
        }
    }

    @Test
    fun onlyPlainHttpsOnTheDefaultPortIsTrusted() {
        assertTrue(isTrustedPreviewImage("https://cdn.hejto.pl/a.png"))
        for (url in listOf(
            "http://cdn.hejto.pl/a.png", "//cdn.hejto.pl/a.png", "cdn.hejto.pl/a.png", "file:///cdn.hejto.pl/a.png", "content://cdn.hejto.pl/a",
            "data:image/png;base64,AAAA", "javascript:alert(1)", "https://cdn.hejto.pl:8443/a.png", "https://cdn.hejto.pl:443/a.png", "", " https://cdn.hejto.pl/a.png",
            "https://cdn.hejto.pl/a b.png",
        )) {
            assertFalse(isTrustedPreviewImage(url), url)
        }
    }

    @Test
    fun theKnownDomainsAreTheDocumentedOnes() {
        assertEquals(
            setOf("hejto.pl", "ytimg.com", "youtube.com", "streamable.com", "vimeocdn.com", "tiktokcdn.com", "tiktokcdn-eu.com"),
            TrustedPreviewImageDomains.toSet(),
        )
    }

    @Test
    fun onlyHejtoItselfIsHejto() {
        for (url in listOf("https://cdn.hejto.pl/uploads/posts/videos/1080p/a.mp4", "https://hejto.pl/a", "https://a.b.hejto.pl/a")) {
            assertTrue(isHejtoHttpsUrl(url), url)
        }
        for (url in listOf(
            "http://cdn.hejto.pl/a", "https://cdn.hejto.pl:8443/a", "https://cdn.hejto.pl.evil.example/a", "https://evilhejto.pl/a", "https://hejto.pl@evil.example/a",
            "https://i.ytimg.com/a", "https://streamable.com/a", "//cdn.hejto.pl/a", "cdn.hejto.pl/a", "", "https://cdn.hejto.pl./a",
        )) {
            assertFalse(isHejtoHttpsUrl(url), url)
        }
    }
}
