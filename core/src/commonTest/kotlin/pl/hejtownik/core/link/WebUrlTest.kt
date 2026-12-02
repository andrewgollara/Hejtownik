package pl.hejtownik.core.link

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WebUrlTest {

    @Test
    fun aPlainHttpsUrlIsReadIntoItsParts() {
        val url = assertNotNull(parseWebUrl("https://www.youtube.com/watch?v=abc#t=1"))
        assertEquals("https", url.scheme)
        assertEquals("www.youtube.com", url.host)
        assertNull(url.port)
        assertEquals("/watch", url.path)
        assertEquals("v=abc", url.query)
        assertEquals("t=1", url.fragment)
    }

    @Test
    fun theSchemeAndTheHostAreCaseInsensitiveAndComeBackLowerCase() {
        val url = assertNotNull(parseWebUrl("HTTPS://WwW.YouTube.COM/Watch?v=AbC"))
        assertEquals("https", url.scheme)
        assertEquals("www.youtube.com", url.host)
        assertEquals("/Watch", url.path, "the path is case-sensitive and kept as written")
        assertEquals("v=AbC", url.query)
    }

    @Test
    fun aMissingPathIsEmptyAndAPortIsRead() {
        assertEquals("", assertNotNull(parseWebUrl("http://example.com")).path)
        assertEquals(8080, assertNotNull(parseWebUrl("http://example.com:8080/x")).port)
        assertEquals("", assertNotNull(parseWebUrl("https://example.com?a=1")).path)
        assertEquals("a=1", assertNotNull(parseWebUrl("https://example.com?a=1")).query)
    }

    @Test
    fun onlyHttpAndHttpsAreWebUrls() {
        for (url in listOf(
            "javascript:alert(1)", "data:text/html,<b>x</b>", "file:///etc/passwd", "content://x/y", "intent://x#Intent;end",
            "ftp://example.com/a", "mailto:a@b.pl", "//example.com/a", "/watch?v=abc", "example.com/watch", "https:example.com", "https:/example.com",
            "", " ", "https://",
        )) {
            assertNull(parseWebUrl(url), url)
        }
    }

    @Test
    fun userinfoAndBackslashesInTheAuthorityAreRefused() {
        for (url in listOf(
            "https://youtube.com@evil.com/", "https://user:pass@example.com/", "https://@example.com/", "https://example.com@/",
            "https://example.com\\@evil.com/", "https:\\\\example.com/", "https://example.com\\.evil.com/",
        )) {
            assertNull(parseWebUrl(url), url)
        }
    }

    @Test
    fun anAtSignAfterTheAuthorityIsJustPathOrQuery() {
        assertEquals("example.com", assertNotNull(parseWebUrl("https://example.com/@user/video/1")).host)
        assertEquals("example.com", assertNotNull(parseWebUrl("https://example.com/?a=b@c")).host)
        assertEquals("example.com", assertNotNull(parseWebUrl("https://example.com#a@b")).host)
    }

    @Test
    fun whitespaceControlAndInvisibleCharactersAnywhereRefuseTheUrl() {
        val zeroWidthSpace = 0x200B.toChar()
        val bidiOverride = 0x202E.toChar()
        for (url in listOf(
            " https://example.com/", "https://example.com/ ", "https://exa mple.com/", "https://example.com/a b", "https://example.com/a\tb",
            "https://example.com/a\nb", "https://example.com/a\u0000b", "https://example.com/a${zeroWidthSpace}b", "https://example.com/a${bidiOverride}b",
            "https://exam${zeroWidthSpace}ple.com/", "ht\ttps://example.com/",
        )) {
            assertNull(parseWebUrl(url), url.replace(zeroWidthSpace, '?').replace(bidiOverride, '?'))
        }
    }

    @Test
    fun theHostIsAsciiLettersDigitsHyphensAndDots() {
        val cyrillicA = 0x0430.toChar()
        val dotlessI = 0x0131.toChar()
        for (host in listOf(
            "ex${cyrillicA}mple.com", "youtub${dotlessI}.com", "exa..mple.com", "exa_mple.com", "exa%6Dple.com",
            "-example.com", "example-.com", "example..com", ".example.com", "example.com.", "ex ample.com", "exa*mple.com", "[::1]", "[2001:db8::1]",
        )) {
            assertNull(parseWebUrl("https://$host/"), host)
        }
    }

    @Test
    fun punycodeAndNumericHostsStayPlainHostNames() {
        assertEquals("xn--e1afmkfd.xn--p1ai", assertNotNull(parseWebUrl("https://xn--e1afmkfd.xn--p1ai/")).host)
        assertEquals("127.0.0.1", assertNotNull(parseWebUrl("https://127.0.0.1/")).host)
    }

    @Test
    fun aMalformedPortRefusesTheUrl() {
        for (port in listOf("", "0", "65536", "99999999999", "-1", "80a", "+80", " 80", "0x50")) {
            assertNull(parseWebUrl("https://example.com:$port/x"), "port '$port'")
        }
        assertEquals(65535, assertNotNull(parseWebUrl("https://example.com:65535/x")).port)
        assertEquals(1, assertNotNull(parseWebUrl("https://example.com:1/x")).port)
    }

    @Test
    fun aHostIsNoLongerThan253CharactersAndALabelNoLongerThan63() {
        val label = "a".repeat(63)
        assertNotNull(parseWebUrl("https://$label.com/"))
        assertNull(parseWebUrl("https://${label}a.com/"))
        assertNull(parseWebUrl("https://" + "a.".repeat(130) + "com/"))
    }

    @Test
    fun hostMatchesAnExactHostOrARealSubdomainOnly() {
        assertTrue(hostMatches("youtube.com", "youtube.com"))
        assertTrue(hostMatches("www.youtube.com", "youtube.com"))
        assertTrue(hostMatches("m.music.youtube.com", "youtube.com"))
        assertFalse(hostMatches("youtube.com.evil.com", "youtube.com"))
        assertFalse(hostMatches("evil-youtube.com", "youtube.com"))
        assertFalse(hostMatches("evilyoutube.com", "youtube.com"))
        assertFalse(hostMatches("youtube.co", "youtube.com"))
        assertFalse(hostMatches("com", "youtube.com"))
        assertFalse(hostMatches(".youtube.com", "youtube.com"), "an empty label is no subdomain")
        assertFalse(hostMatches("", "youtube.com"))
    }
}
