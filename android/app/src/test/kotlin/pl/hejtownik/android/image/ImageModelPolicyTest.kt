package pl.hejtownik.android.image

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ImageModelPolicyTest {

    @Test
    fun httpsUrlsAreLoaded() {
        assertTrue(isHttpsImageModel("https://cdn.hejto.pl/uploads/posts/images/1200x900/a.jpg"))
        assertTrue(isHttpsImageModel("HTTPS://CDN.hejto.pl/a.jpg"))
        assertTrue(isHttpsImageModel("https://example.com:8443/a.png?x=1#y"))
        assertTrue(isHttpsImageModel("https://example.com/@user/a.png"))
    }

    @Test
    fun everyOtherSchemeIsRefused() {
        for (url in listOf(
            "http://cdn.hejto.pl/a.jpg",
            "file:///sdcard/Download/secret.jpg",
            "content://com.android.contacts/contacts/1/photo",
            "android.resource://pl.hejtownik.app/1234",
            "data:image/png;base64,AAAA",
            "ftp://example.com/a.jpg",
            "javascript:alert(1)",
            "blob:https://example.com/3b0c7d7e",
        )) {
            assertFalse(isHttpsImageModel(url), url)
        }
    }

    @Test
    fun schemelessStringsAreRefusedBecauseCoilWouldReadThemAsFilePaths() {
        for (url in listOf("", "   ", "/sdcard/a.jpg", "a.jpg", "cdn.hejto.pl/a.jpg", "//cdn.hejto.pl/a.jpg", "../a.jpg")) {
            assertFalse(isHttpsImageModel(url), url)
        }
    }

    @Test
    fun malformedOrSuspiciousHttpsUrlsAreRefused() {
        for (url in listOf(
            " https://cdn.hejto.pl/a.jpg",
            "https://cdn.hejto.pl/a.jpg ",
            "https://cdn.hejto.pl/a b.jpg",
            "https://cdn.hejto.pl/a\n.jpg",
            "https://",
            "https:///a.jpg",
            "https://good.example@evil.example/a.jpg",
            "https://${Char(0x200B)}cdn.hejto.pl/a.jpg",
        )) {
            assertFalse(isHttpsImageModel(url), url.replace("\n", "\\n"))
        }
    }

    @Test
    fun anythingThatIsNotAStringIsRefused() {
        assertFalse(isHttpsImageModel(null))
        assertFalse(isHttpsImageModel(42))
        assertFalse(isHttpsImageModel(Any()))
        assertFalse(isHttpsImageModel(ByteArray(4)))
        assertFalse(isHttpsImageModel(java.io.File("/sdcard/a.jpg")))
    }
}
