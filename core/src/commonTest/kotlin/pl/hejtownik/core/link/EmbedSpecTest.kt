package pl.hejtownik.core.link

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EmbedSpecTest {

    private fun embed(url: String): String? = embedSpecOrNull(url)?.embedUrl

    private val cyrillicO = 0x043E.toChar()
    private val kelvin = 0x212A.toChar()
    private val zeroWidthSpace = 0x200B.toChar()
    private val bidiOverride = 0x202E.toChar()
    private val fullWidthSlash = 0xFF0F.toChar()

    @Test
    fun youtubeLinksBecomeTheNoCookieEmbed() {
        val table = mapOf(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ" to "https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ",
            "https://youtube.com/watch?v=dQw4w9WgXcQ" to "https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ",
            "https://m.youtube.com/watch?v=dQw4w9WgXcQ" to "https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ",
            "https://music.youtube.com/watch?v=dQw4w9WgXcQ&si=m2Otp6HIAc805sv8" to "https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ",
            "https://www.youtube.com/watch?feature=youtu.be&v=dQw4w9WgXcQ" to "https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ",
            "https://www.youtube.com/watch?is=YRnbbPFjiIAjphP_&v=Q6ImGNRg_kw&feature=youtu.be" to "https://www.youtube-nocookie.com/embed/Q6ImGNRg_kw",
            "https://www.youtube.com/watch?v=-lbJmqGWJrI" to "https://www.youtube-nocookie.com/embed/-lbJmqGWJrI",
            "https://www.youtube.com/watch?v=pJXs7920_Hc&t=30s&list=PLx" to "https://www.youtube-nocookie.com/embed/pJXs7920_Hc",
            "https://youtu.be/dQw4w9WgXcQ" to "https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ",
            "https://youtu.be/dQw4w9WgXcQ?si=abc&t=10" to "https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ",
            "https://www.youtube.com/shorts/4UG3H1Bl-kg" to "https://www.youtube-nocookie.com/embed/4UG3H1Bl-kg",
            "https://m.youtube.com/shorts/VLR3rVf4X5M" to "https://www.youtube-nocookie.com/embed/VLR3rVf4X5M",
            "https://youtube.com/shorts/4UG3H1Bl-kg?is=smzsOinnnP4udC2N" to "https://www.youtube-nocookie.com/embed/4UG3H1Bl-kg",
            "HTTPS://WWW.YOUTUBE.COM/watch?v=dQw4w9WgXcQ" to "https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ",
        )
        for ((url, expected) in table) assertEquals(expected, embed(url), url)
    }

    @Test
    fun streamableLinksBecomeTheEmbedPage() {
        val table = mapOf(
            "https://streamable.com/g8l1sj" to "https://streamable.com/e/g8l1sj",
            "https://www.streamable.com/v4fw2a" to "https://streamable.com/e/v4fw2a",
            "https://streamable.com/e/obypvy" to "https://streamable.com/e/obypvy",
            "https://streamable.com/dnnr51?autoplay=1" to "https://streamable.com/e/dnnr51",
        )
        for ((url, expected) in table) assertEquals(expected, embed(url), url)
    }

    @Test
    fun theIdBoundariesThatAreAllowedAreAllowed() {
        assertEquals("https://streamable.com/e/abcde", embed("https://streamable.com/abcde"))
        assertEquals("https://streamable.com/e/abc123", embed("https://streamable.com/abc123"))
        assertEquals("https://streamable.com/e/obypvy", embed("https://streamable.com/e/obypvy"))
        assertEquals("https://www.tiktok.com/embed/v2/${"7".repeat(10)}", embed("https://www.tiktok.com/@a/video/${"7".repeat(10)}"))
        assertEquals("https://www.tiktok.com/embed/v2/${"7".repeat(25)}", embed("https://www.tiktok.com/@a/video/${"7".repeat(25)}"))
        assertEquals("https://player.vimeo.com/video/123", embed("https://vimeo.com/123"))
        assertEquals("https://player.vimeo.com/video/${"1".repeat(12)}", embed("https://vimeo.com/${"1".repeat(12)}"))
    }

    @Test
    fun aFullTiktokVideoLinkBecomesTheV2Embed() {
        val table = mapOf(
            "https://www.tiktok.com/@scout2015/video/6718335390845095173" to "https://www.tiktok.com/embed/v2/6718335390845095173",
            "https://tiktok.com/@scout2015/video/6718335390845095173" to "https://www.tiktok.com/embed/v2/6718335390845095173",
            "https://m.tiktok.com/@a.b_c/video/7300000000000000000?is_copy_url=1&is_from_webapp=v1" to "https://www.tiktok.com/embed/v2/7300000000000000000",
        )
        for ((url, expected) in table) assertEquals(expected, embed(url), url)
    }

    @Test
    fun vimeoLinksBecomeThePlayerPage() {
        val table = mapOf(
            "https://vimeo.com/76979871" to "https://player.vimeo.com/video/76979871",
            "https://www.vimeo.com/76979871" to "https://player.vimeo.com/video/76979871",
            "https://vimeo.com/76979871?share=copy" to "https://player.vimeo.com/video/76979871",
            "https://player.vimeo.com/video/76979871" to "https://player.vimeo.com/video/76979871",
        )
        for ((url, expected) in table) assertEquals(expected, embed(url), url)
    }

    @Test
    fun theProviderIsReported() {
        assertEquals(EmbedProvider.YouTube, embedSpecOrNull("https://youtu.be/dQw4w9WgXcQ")?.provider)
        assertEquals(EmbedProvider.Streamable, embedSpecOrNull("https://streamable.com/g8l1sj")?.provider)
        assertEquals(EmbedProvider.TikTok, embedSpecOrNull("https://www.tiktok.com/@a/video/6718335390845095173")?.provider)
        assertEquals(EmbedProvider.Vimeo, embedSpecOrNull("https://vimeo.com/76979871")?.provider)
    }

    @Test
    fun onlyHttpsIsEmbedded() {
        for (url in listOf(
            "http://www.youtube.com/watch?v=dQw4w9WgXcQ", "http://youtu.be/dQw4w9WgXcQ", "http://streamable.com/g8l1sj",
            "http://vimeo.com/76979871", "http://www.tiktok.com/@a/video/6718335390845095173",
            "javascript:alert(1)", "data:text/html,<iframe src=https://youtu.be/dQw4w9WgXcQ>", "file:///sdcard/youtu.be/dQw4w9WgXcQ",
            "content://youtube.com/watch?v=dQw4w9WgXcQ", "intent://youtu.be/dQw4w9WgXcQ#Intent;scheme=https;end", "ftp://youtu.be/dQw4w9WgXcQ",
            "//youtu.be/dQw4w9WgXcQ", "youtu.be/dQw4w9WgXcQ", "www.youtube.com/watch?v=dQw4w9WgXcQ", "",
        )) {
            assertNull(embed(url), url)
        }
    }

    @Test
    fun lookAlikeHostsAreNeverEmbedded() {
        for (url in listOf(
            "https://youtube.com.evil.com/watch?v=dQw4w9WgXcQ",
            "https://www.youtube.com.evil.com/watch?v=dQw4w9WgXcQ",
            "https://evil-youtube.com/watch?v=dQw4w9WgXcQ",
            "https://evilyoutube.com/watch?v=dQw4w9WgXcQ",
            "https://youtube.com-evil.com/watch?v=dQw4w9WgXcQ",
            "https://youtube.co/watch?v=dQw4w9WgXcQ",
            "https://youtube.com.au/watch?v=dQw4w9WgXcQ",
            "https://notyoutu.be/dQw4w9WgXcQ",
            "https://youtu.be.evil.com/dQw4w9WgXcQ",
            "https://youtu.bee/dQw4w9WgXcQ",
            "https://streamable.com.evil.com/g8l1sj",
            "https://mystreamable.com/g8l1sj",
            "https://streamable.co/g8l1sj",
            "https://vimeo.com.evil.com/76979871",
            "https://evilvimeo.com/76979871",
            "https://tiktok.com.evil.com/@a/video/6718335390845095173",
            "https://nottiktok.com/@a/video/6718335390845095173",
            "https://evil.com/youtube.com/watch?v=dQw4w9WgXcQ",
            "https://evil.com/?u=https://youtu.be/dQw4w9WgXcQ",
            "https://evil.com/#https://youtu.be/dQw4w9WgXcQ",
            "https://evil.com/watch?v=dQw4w9WgXcQ&host=youtube.com",
        )) {
            assertNull(embed(url), url)
        }
    }

    @Test
    fun userinfoAndAuthorityTricksAreNeverEmbedded() {
        for (url in listOf(
            "https://youtube.com@evil.com/watch?v=dQw4w9WgXcQ",
            "https://www.youtube.com@evil.com/watch?v=dQw4w9WgXcQ",
            "https://user:pw@www.youtube.com/watch?v=dQw4w9WgXcQ",
            "https://youtu.be@evil.com/dQw4w9WgXcQ",
            "https://@youtu.be/dQw4w9WgXcQ",
            "https://youtube.com:pw@evil.com/watch?v=dQw4w9WgXcQ",
            "https://youtube.com\\@evil.com/watch?v=dQw4w9WgXcQ",
            "https://evil.com\\.youtube.com/watch?v=dQw4w9WgXcQ",
            "https:\\\\www.youtube.com/watch?v=dQw4w9WgXcQ",
            "https://youtube.com%40evil.com/watch?v=dQw4w9WgXcQ",
            "https://youtube.com%2eevil.com/watch?v=dQw4w9WgXcQ",
            "https://%79outube.com/watch?v=dQw4w9WgXcQ",
        )) {
            assertNull(embed(url), url)
        }
    }

    @Test
    fun lookAlikeCharactersAreNeverEmbedded() {
        for (url in listOf(
            "https://y${cyrillicO}utube.com/watch?v=dQw4w9WgXcQ",
            "https://yout${0x0443.toChar()}be.com/watch?v=dQw4w9WgXcQ",
            "https://www.tiktoK.com/@a/video/6718335390845095173".replace("K", kelvin.toString()),
            "https://tikto${kelvin}.com/@a/video/6718335390845095173",
            "https://xn--youtub-8ya.com/watch?v=dQw4w9WgXcQ",
            "https://www.youtube.com/watch?v=dQw4w9Wg${zeroWidthSpace}XcQ",
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ${bidiOverride}",
            "https://www.youtube.com${fullWidthSlash}watch?v=dQw4w9WgXcQ",
            "https://www.you${zeroWidthSpace}tube.com/watch?v=dQw4w9WgXcQ",
            " https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ ",
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ\n",
            "https://www.youtube.com/watch?v=dQw4w9\tXcQ",
        )) {
            assertNull(embed(url), url.map { if (it.code > 126 || it.code < 32) '?' else it }.joinToString(""))
        }
    }

    @Test
    fun portsAndFragmentsAreNeverEmbedded() {
        for (url in listOf(
            "https://www.youtube.com:8443/watch?v=dQw4w9WgXcQ",
            "https://www.youtube.com:443/watch?v=dQw4w9WgXcQ",
            "https://youtu.be:443/dQw4w9WgXcQ",
            "https://streamable.com:444/g8l1sj",
            "https://www.tiktok.com:80/@a/video/6718335390845095173",
            "https://vimeo.com:1/76979871",
            "https://www.youtube.com:/watch?v=dQw4w9WgXcQ",
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ#t=30",
            "https://youtu.be/dQw4w9WgXcQ#",
            "https://youtu.be/dQw4w9WgXcQ#@evil.com/",
            "https://streamable.com/g8l1sj#autoplay",
            "https://vimeo.com/76979871#t=10s",
            "https://www.tiktok.com/@a/video/6718335390845095173#x",
        )) {
            assertNull(embed(url), url)
        }
    }

    @Test
    fun aVideoIdThatIsNotAnIdIsNeverEmbedded() {
        for (url in listOf(

            "https://www.youtube.com/watch?v=", "https://www.youtube.com/watch?v=short", "https://www.youtube.com/watch?v=dQw4w9WgXcQQ",
            "https://www.youtube.com/watch?v=dQw4w9WgXc!", "https://www.youtube.com/watch?v=dQw4w9WgXc.", "https://www.youtube.com/watch?v=dQw4w9WgXc%2F",
            "https://www.youtube.com/watch?v=dQw4w9WgXc/", "https://www.youtube.com/watch?v=<script>", "https://www.youtube.com/watch?v=dQw4w9WgXcQ%00",
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ&v=evil", "https://www.youtube.com/watch?x=dQw4w9WgXcQ", "https://www.youtube.com/watch",
            "https://www.youtube.com/watch?vv=dQw4w9WgXcQ", "https://www.youtube.com/watch?V=dQw4w9WgXcQ", "https://www.youtube.com/watch?v==dQw4w9WgXcQ",
            "https://youtu.be/", "https://youtu.be", "https://youtu.be/short", "https://youtu.be/dQw4w9WgXcQ/extra", "https://youtu.be/dQw4w9WgXcQ/",
            "https://youtu.be/dQw4w9WgXc!", "https://youtu.be/../dQw4w9WgXcQ", "https://youtu.be/%64Qw4w9WgXcQ",
            "https://www.youtube.com/shorts/", "https://www.youtube.com/shorts/short", "https://www.youtube.com/shorts/dQw4w9WgXcQ/extra",
            "https://www.youtube.com/shorts/dQw4w9WgXc!", "https://www.youtube.com/shorts/../dQw4w9WgXcQ",

            "https://streamable.com/", "https://streamable.com", "https://streamable.com/e/", "https://streamable.com/e/g8l1sj/extra",
            "https://streamable.com/g8l1sj/extra", "https://streamable.com/g8l1_j", "https://streamable.com/g8-1sj", "https://streamable.com/ab",
            "https://streamable.com/abcd", "https://streamable.com/abcdefg", "https://streamable.com/G8L1SJ", "https://streamable.com/e/abcd", "https://streamable.com/e/abcdefg",
            "https://streamable.com/${"a".repeat(17)}", "https://streamable.com/${"a".repeat(16)}",
            "https://streamable.com/${"a".repeat(40)}", "https://streamable.com/x/g8l1sj", "https://streamable.com/e/e/g8l1sj", "https://streamable.com/e/%67l",

            "https://www.tiktok.com/@a/video/", "https://www.tiktok.com/@a/video/12345", "https://www.tiktok.com/@a/video/6718335390845095173x",
            "https://www.tiktok.com/@a/video/${"9".repeat(40)}", "https://www.tiktok.com/@a/video/${"9".repeat(26)}", "https://www.tiktok.com/@a/video/${"9".repeat(9)}", "https://www.tiktok.com/@/video/6718335390845095173", "https://www.tiktok.com/a/video/6718335390845095173",
            "https://www.tiktok.com/@a/video", "https://www.tiktok.com/@a/photo/6718335390845095173", "https://www.tiktok.com/@a/video/6718335390845095173/extra",
            "https://www.tiktok.com/@a b/video/6718335390845095173", "https://www.tiktok.com/@a/b/video/6718335390845095173",
            "https://www.tiktok.com/@${"a".repeat(60)}/video/6718335390845095173", "https://www.tiktok.com/@a%2Fb/video/6718335390845095173",
            "https://www.tiktok.com/embed/v2/6718335390845095173", "https://www.tiktok.com/@a/video/${"6".repeat(9)}",

            "https://vimeo.com/", "https://vimeo.com", "https://vimeo.com/abc", "https://vimeo.com/76979871a", "https://vimeo.com/-76979871",
            "https://vimeo.com/76979871/extra", "https://vimeo.com/76979871/abcdef1234", "https://vimeo.com/${"7".repeat(40)}", "https://vimeo.com/channels/staffpicks/76979871",
            "https://player.vimeo.com/video/", "https://player.vimeo.com/video/abc", "https://player.vimeo.com/video/76979871/extra", "https://player.vimeo.com/76979871",
        )) {
            assertNull(embed(url), url)
        }
    }

    @Test
    fun shortLinksThatNeedANetworkCallToResolveAreNeverEmbedded() {
        for (url in listOf(
            "https://vm.tiktok.com/ZMabc123/", "https://vt.tiktok.com/ZSabc123/", "https://www.tiktok.com/t/ZTabc123/", "https://tiktok.com/t/ZTabc123",
            "https://www.tiktok.com/@scout2015", "https://www.tiktok.com/", "https://www.tiktok.com/tag/funny",
            "https://bit.ly/3A8PKfH", "https://t.co/abc", "https://goo.gl/abc", "https://youtube.com/redirect?q=https://youtu.be/dQw4w9WgXcQ",
        )) {
            assertNull(embed(url), url)
        }
    }

    @Test
    fun aPageOfAnAllowListedHostThatIsNotAVideoIsNeverEmbedded() {
        for (url in listOf(
            "https://www.youtube.com/", "https://www.youtube.com/channel/UC1234567890abcdefghijkl", "https://www.youtube.com/@name", "https://www.youtube.com/playlist?list=PLabc",
            "https://www.youtube.com/results?search_query=dQw4w9WgXcQ", "https://www.youtube.com/embed/dQw4w9WgXcQ", "https://www.youtube.com/live/dQw4w9WgXcQ",
            "https://www.youtube.com/v/dQw4w9WgXcQ", "https://www.youtube.com/user/x?v=dQw4w9WgXcQ", "https://www.youtube.com/watch/dQw4w9WgXcQ", "https://www.youtube.com/watch/x?v=dQw4w9WgXcQ",
            "https://www.youtube.com/watch/?v=dQw4w9WgXcQ", "https://www.youtube.com/Watch?v=dQw4w9WgXcQ", "https://www.youtube.com/shorts?v=dQw4w9WgXcQ",
            "https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ", "https://streamable.com/s/g8l1sj",
            "https://streamable.com/about", "https://streamable.com/login", "https://streamable.com/signup", "https://streamable.com/upload", "https://streamable.com/pricing",
            "https://streamable.com/terms", "https://streamable.com/legal", "https://streamable.com/e/login", "https://streamable.com/e/upload",
            "https://vimeo.com/watch", "https://vimeo.com/about", "https://vimeo.com/channels/staffpicks",
        )) {
            assertNull(embed(url), url)
        }
    }

    @Test
    fun theEmbedAddressNeverCarriesAnythingTheLinkHad() {

        val spec = assertNotNull(embedSpecOrNull("https://www.youtube.com/watch?v=dQw4w9WgXcQ&autoplay=1&t=99&list=PLx&index=3"))
        assertEquals("https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ", spec.embedUrl)
        assertFalse('?' in spec.embedUrl || '#' in spec.embedUrl || '&' in spec.embedUrl)
    }

    @Test
    fun anEmbedMayNavigateOnlyWithinItsOwnProviderOverHttps() {
        val youtube = assertNotNull(embedSpecOrNull("https://youtu.be/dQw4w9WgXcQ"))
        assertTrue(youtube.allowsNavigationTo("https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ"))
        assertTrue(youtube.allowsNavigationTo("https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ?autoplay=1"))
        assertTrue(youtube.allowsNavigationTo("https://youtube-nocookie.com/embed/other"))
        for (url in listOf(
            "https://www.youtube-nocookie.com/", "https://www.youtube-nocookie.com/watch?v=dQw4w9WgXcQ", "https://www.youtube-nocookie.com/embed", "https://www.youtube-nocookie.com/embedded/x",
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ", "https://youtube.com/", "https://youtube-nocookie.com.evil.com/embed/x", "https://evil-youtube-nocookie.com/x",
            "http://www.youtube-nocookie.com/embed/dQw4w9WgXcQ", "https://www.youtube-nocookie.com@evil.com/", "https://evil.com/", "javascript:alert(1)",
            "data:text/html,x", "file:///etc/passwd", "intent://x#Intent;end", "market://details?id=x", "https://www.youtube-nocookie.com:8443/embed/x", "",
            "https://www.youtube-nocookie.com\\@evil.com/",
        )) {
            assertFalse(youtube.allowsNavigationTo(url), url)
        }
    }

    @Test
    fun aDotSegmentOrAPercentSignInThePathIsNeverAPlayerPageNorAnEmbed() {
        val youtube = assertNotNull(embedSpecOrNull("https://youtu.be/dQw4w9WgXcQ"))
        for (url in listOf(
            "https://www.youtube-nocookie.com/embed/../login", "https://www.youtube-nocookie.com/embed/./x", "https://www.youtube-nocookie.com/embed/%2e%2e/login",
            "https://www.youtube-nocookie.com/embed/x%2Fy", "https://www.youtube-nocookie.com/embed/..", "https://www.youtube-nocookie.com/embed/%41",
        )) {
            assertFalse(youtube.allowsNavigationTo(url), url)
        }
        assertTrue(youtube.allowsNavigationTo("https://www.youtube-nocookie.com/embed/x?q=%41"), "a percent sign in the QUERY is none of this rule")
        for (url in listOf("https://streamable.com/e/../g8l1sj", "https://www.youtube.com/watch%3Fv=dQw4w9WgXcQ", "https://vimeo.com/%37697987", "https://vimeo.com/./76979871")) {
            assertNull(embedSpecOrNull(url), url)
        }
    }

    @Test
    fun anEmbedMayNavigateOnlyToThePlayerPagesOfItsProviderNotToTheRestOfItsSite() {
        val tiktok = assertNotNull(embedSpecOrNull("https://www.tiktok.com/@a/video/6718335390845095173"))
        assertTrue(tiktok.allowsNavigationTo("https://www.tiktok.com/embed/v2/6718335390845095173"))
        assertTrue(tiktok.allowsNavigationTo("https://www.tiktok.com/embed/v2/1"))
        for (url in listOf("https://www.tiktok.com/@a/video/1", "https://www.tiktok.com/", "https://www.tiktok.com/login", "https://www.tiktok.com/@a", "https://vm.tiktok.com/ZMabc/")) {
            assertFalse(tiktok.allowsNavigationTo(url), url)
        }
        val streamable = assertNotNull(embedSpecOrNull("https://streamable.com/g8l1sj"))
        assertTrue(streamable.allowsNavigationTo("https://streamable.com/e/g8l1sj"))
        for (url in listOf("https://streamable.com/login", "https://streamable.com/g8l1sj", "https://streamable.com/", "https://streamable.com/s/x", "https://streamable.com/embed/x")) {
            assertFalse(streamable.allowsNavigationTo(url), url)
        }
        val vimeo = assertNotNull(embedSpecOrNull("https://vimeo.com/76979871"))
        assertTrue(vimeo.allowsNavigationTo("https://player.vimeo.com/video/76979871"))
        assertTrue(vimeo.allowsNavigationTo("https://player.vimeo.com/video/76979871?h=abc"))
        for (url in listOf("https://player.vimeo.com/other", "https://player.vimeo.com/", "https://vimeo.com/76979871", "https://player.vimeo.com/videos/1")) {
            assertFalse(vimeo.allowsNavigationTo(url), url)
        }
    }

    @Test
    fun everyProviderAllowsItsOwnEmbedHostAndNoOtherProvidersHost() {
        val specs = mapOf(
            EmbedProvider.YouTube to assertNotNull(embedSpecOrNull("https://youtu.be/dQw4w9WgXcQ")),
            EmbedProvider.Streamable to assertNotNull(embedSpecOrNull("https://streamable.com/g8l1sj")),
            EmbedProvider.TikTok to assertNotNull(embedSpecOrNull("https://www.tiktok.com/@a/video/6718335390845095173")),
            EmbedProvider.Vimeo to assertNotNull(embedSpecOrNull("https://vimeo.com/76979871")),
        )
        for ((provider, spec) in specs) {
            assertEquals(provider, spec.provider)
            assertTrue(spec.allowsNavigationTo(spec.embedUrl), "${provider.name} must be allowed to load its own embed address")
            for ((other, otherSpec) in specs) {
                if (other != provider) assertFalse(spec.allowsNavigationTo(otherSpec.embedUrl), "${provider.name} must not navigate to ${other.name}")
            }
        }
    }

    @Test
    fun theEmbedShapeFitsTheProvider() {
        assertEquals(16f / 9f, EmbedProvider.YouTube.aspectRatio)
        assertEquals(16f / 9f, EmbedProvider.Streamable.aspectRatio)
        assertEquals(16f / 9f, EmbedProvider.Vimeo.aspectRatio)
        assertTrue(EmbedProvider.TikTok.aspectRatio < 1f, "a TikTok is taller than wide")
    }
}
