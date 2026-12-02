package pl.hejtownik.core.link

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PublicHttpsImageTest {

    @Test
    fun anOrdinaryHttpsSiteIsAllowed() {
        for (url in listOf(
            "https://golero.pl/wp-content/uploads/2026/08/a.png",
            "https://CDN6.PolskieRadio.pl/cdn/815443d1/img.jpeg?w=1200&h=630",
            "https://www.rmf24.pl/a.jpg",
            "https://sub.sub.example.co.uk/x.webp",
            "https://xn--hejto-6ya.pl/a.png",
            "https://example.xn--p1ai/a.png",
            "https://1.example.com/a.png",
            "https://i.ytimg.com/vi/x/hq.jpg",
            "https://cdn.hejto.pl/a.png",
            "https://example.com/a.png#frag",
        )) {
            assertTrue(isPublicHttpsImage(url), url)
        }
    }

    @Test
    fun anAddressOfThePhonesOwnNetworkIsNeverAllowed() {
        for (url in listOf(
            "https://192.168.0.1/a.png", "https://192.168.1.254/admin/logo.png", "https://10.0.0.1/a.png", "https://172.16.0.1/a.png",
            "https://127.0.0.1/a.png", "https://127.1/a.png", "https://169.254.169.254/latest/meta-data", "https://8.8.8.8/a.png",
            "https://0x7f.0.0.1/a.png", "https://2130706433/a.png", "https://0/a.png", "https://[::1]/a.png", "https://[fe80::1]/a.png",
            "https://localhost/a.png", "https://LOCALHOST/a.png", "https://app.localhost/a.png",
            "https://printer.local/a.png", "https://nas.lan/a.png", "https://router.home.arpa/a.png", "https://x.internal/a.png",
            "https://wiki.intranet/a.png", "https://files.corp/a.png", "https://box.home/a.png", "https://box.private/a.png",
            "https://1.0.0.127.in-addr.arpa/a.png", "https://intranet/a.png", "https://router/a.png",

            "https://0x7f.0x0.0x0.0x1/a.png", "https://127.0.0.0x1/a.png", "https://0x7f.0x1/a.png", "https://1.2.3.4a/a.png",
            "https://0177.0.0.01/a.png", "https://10.0.0.0x1/a.png", "https://192.168.0.1x/a.png",

            "https://x.test/a.png", "https://x.invalid/a.png", "https://x.example/a.png", "https://abc.onion/a.png",
            "https://fritz.box/a.png", "https://speedport.ip/a.png",

            "https://x.alt/a.png", "https://nas.domain/a.png", "https://fritz.gateway/a.png", "https://pc.workgroup/a.png", "https://x.dhcp/a.png",
            "https://host.ts.net/a.png", "https://x.mshome.net/a.png", "https://x.localhost/a.png", "https://x.lan/a.png", "https://x.corp/a.png",
        )) {
            assertFalse(isPublicHttpsImage(url), url)
        }
    }

    @Test
    fun onlyPlainHttpsOnTheDefaultPortIsAllowed() {
        for (url in listOf(
            "http://golero.pl/a.png", "//golero.pl/a.png", "golero.pl/a.png", "file:///sdcard/a.png", "content://media/external/images/1",
            "data:image/png;base64,AAAA", "javascript:alert(1)", "ftp://golero.pl/a.png", "https://golero.pl:8443/a.png", "https://golero.pl:443/a.png",
            "", " https://golero.pl/a.png", "https://golero.pl/a b.png", "https://user:pw@golero.pl/a.png", "https://golero.pl@evil.example/a.png",
            "https://golero.pl\\@evil.example/a.png", "https://golero.pl./a.png", "https://-golero.pl/a.png",
        )) {
            assertFalse(isPublicHttpsImage(url), url)
        }
    }

    @Test
    fun aHostWithLettersThatLookLikeAsciiIsNotAllowed() {
        val cyrillicO = 0x043E.toChar()
        val kelvin = 0x212A.toChar()
        for (url in listOf("https://g${cyrillicO}lero.pl/a.png", "https://${kelvin}ino.pl/a.png", "https://gol\u200Bero.pl/a.png", "https://z\u0142oty.pl/a.png")) {
            assertFalse(isPublicHttpsImage(url), url)
        }
    }

    @Test
    fun theTrustedHostsAreAmongTheAllowedOnesSoTheSwitchOnlyAddsSites() {
        for (url in listOf("https://i.ytimg.com/vi/x/hq.jpg", "https://www.youtube.com/favicon.ico", "https://cdn.hejto.pl/a.png", "https://i.vimeocdn.com/a.jpg")) {
            assertTrue(isTrustedPreviewImage(url) && isPublicHttpsImage(url), url)
        }
    }
}
