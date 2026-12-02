package pl.hejtownik.designsystem.markdown

import android.content.ActivityNotFoundException
import androidx.compose.ui.platform.UriHandler
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ExternalUrlTest {

    private fun assertRejected(raw: String) {
        assertNull(safeExternalUrlOrNull(raw), "must be rejected: ${raw.escaped()}")
    }

    private fun String.escaped() = map { if (it.code < 0x20 || it.code > 0x7e) "\\u%04x".format(it.code) else it.toString() }.joinToString("")

    @Test
    fun httpHttpsAndMailtoPassUnchanged() {
        for (url in listOf(
            "https://www.hejto.pl/wpis/abc",
            "http://example.com",
            "https://example.com:8443/a/b?c=d&e=f#frag",
            "https://medium.com/@kasia/post",
            "https://example.com/?email=kasia@example.com",
            "https://example.com/#@frag",
            "https://example.com/zażółć%20gęślą",
            "mailto:kasia@example.com",
            "mailto:kasia@example.com?subject=Hej",
        )) {
            assertEquals(url, safeExternalUrlOrNull(url), url)
        }
    }

    @Test
    fun theSchemeIsMatchedCaseInsensitivelyAndNormalisedToLowerCase() {

        assertEquals("https://Example.com/Path", safeExternalUrlOrNull("HTTPS://Example.com/Path"))
        assertEquals("http://example.com", safeExternalUrlOrNull("HtTp://example.com"))
        assertEquals("mailto:A@B.pl", safeExternalUrlOrNull("MAILTO:A@B.pl"))
    }

    @Test
    fun whitespaceAndControlCharactersAroundTheUrlAreTrimmed() {
        assertEquals("https://example.com/", safeExternalUrlOrNull("  https://example.com/\n"))
        assertEquals("https://example.com/", safeExternalUrlOrNull("\u0000\t https://example.com/\u0085"))
    }

    @Test
    fun scriptAndIntentSchemesAreRejected() {
        for (url in listOf(
            "javascript:alert(1)",
            "javascript://https://example.com/%0Aalert(1)",
            "vbscript:msgbox(1)",
            "data:text/html;base64,PHNjcmlwdD5hbGVydCgxKTwvc2NyaXB0Pg==",
            "intent://scan/#Intent;scheme=zxing;package=com.google.zxing.client.android;end",
            "intent:#Intent;action=android.intent.action.CALL;end",
            "android-app://com.example/https/example.com",
            "market://details?id=com.example",
        )) {
            assertRejected(url)
        }
    }

    @Test
    fun localAndDeviceSchemesAreRejected() {
        for (url in listOf(
            "file:///sdcard/Download/secret.txt",
            "content://com.android.contacts/contacts",
            "tel:+48123456789",
            "sms:+48123456789",
            "ftp://example.com/file",
            "blob:https://example.com/3b0c7d7e",
            "view-source:https://example.com",
            "about:blank",
        )) {
            assertRejected(url)
        }
    }

    @Test
    fun mixedCaseSchemesDoNotSlipThrough() {
        for (url in listOf("JaVaScRiPt:alert(1)", "JAVASCRIPT:alert(1)", "Intent://x#Intent;end", "FILE:///etc/hosts", "Data:text/html,x")) {
            assertRejected(url)
        }
    }

    @Test
    fun whitespaceAndControlCharacterTricksAreRejected() {
        for (url in listOf(
            " javascript:alert(1)",
            "\tjavascript:alert(1)",
            "\u0000javascript:alert(1)",
            "\u0001\u001f javascript:alert(1)",
            "java\tscript:alert(1)",
            "java\nscript:alert(1)",
            "java\rscript:alert(1)",
            "java\u0000script:alert(1)",
            "javascript\u0000:alert(1)",
            "\u200Bjavascript:alert(1)",
            "java\u200Bscript:alert(1)",
            "\uFEFFjavascript:alert(1)",
            "https\n://example.com",
            "ht\ttps://example.com",
            "https://exa mple.com",
            "https://example.com/a\nb",
            "https://example.com/a\u0000b",
            "https://exam\u200Bple.com",
            "https://example.com/\u202Egpj.exe",
            "https://example.com/a\u2028b",
            "https://example.com/a\u00a0b",
        )) {
            assertRejected(url)
        }
    }

    @Test
    fun relativeAndSchemelessInputIsRejected() {
        for (url in listOf("", "   ", "\n", "/wpis/abc", "//example.com/x", "example.com", "www.hejto.pl", "#top", "?q=1", "javascript")) {
            assertRejected(url)
        }
    }

    @Test
    fun httpWithoutAHostIsRejected() {
        for (url in listOf("https://", "https:///x", "http://?q=1", "http://#x", "https:example.com", "https:/example.com", "https:\\\\example.com", "http://:80/")) {
            assertRejected(url)
        }
    }

    @Test
    fun mailtoWithoutAnAddressIsRejected() {
        assertRejected("mailto:")
        assertRejected("mailto: ")
    }

    @Test
    fun schemeCharactersThatCouldHideAnotherSchemeAreRejected() {
        for (url in listOf("javascript&colon;alert(1)", "java%73cript:alert(1)", "&#106;avascript:alert(1)", "1http://example.com", "+https://example.com", "-https://example.com")) {
            assertRejected(url)
        }
    }

    @Test
    fun userinfoInTheAuthorityIsRejected() {

        for (url in listOf(
            "https://good@evil",
            "https://good@evil/",
            "https://good.example@evil.example/path",
            "http://good.example:443@evil.example/",
            "https://user:secret@example.com/",
            "https://user:@example.com",
            "https://@example.com",
            "https://a@b@example.com/",
            "https://good.example\\@evil.example/",
            "HTTPS://good.example@evil.example",
            "https://[::1]@evil.example/",
        )) {
            assertRejected(url)
        }
    }

    @Test
    fun anAtSignAfterTheAuthorityIsJustPathOrQuery() {
        assertEquals("https://example.com/@kasia?x=a@b#c@d", safeExternalUrlOrNull("https://example.com/@kasia?x=a@b#c@d"))
        assertEquals("https://example.com?x=a@b", safeExternalUrlOrNull("https://example.com?x=a@b"))
        assertEquals("https://example.com#@x", safeExternalUrlOrNull("https://example.com#@x"))
    }

    @Test
    fun mailtoKeepsItsAtSign() {
        assertEquals("mailto:kasia@example.com", safeExternalUrlOrNull("mailto:kasia@example.com"))
    }

    private class RecordingHandler(private val failWith: Exception? = null) : UriHandler {
        val opened = mutableListOf<String>()
        override fun openUri(uri: String) {
            failWith?.let { throw it }
            opened += uri
        }
    }

    @Test
    fun openExternalUrlOpensOnlyWhatTheAllowListPasses() {
        val handler = RecordingHandler()
        assertTrue(handler.openExternalUrl(" HTTPS://www.hejto.pl/x "))
        assertTrue(handler.openExternalUrl("mailto:kasia@example.com"))
        assertFalse(handler.openExternalUrl("javascript:alert(1)"))
        assertFalse(handler.openExternalUrl("intent:#Intent;end"))
        assertFalse(handler.openExternalUrl("file:///sdcard/x"))
        assertFalse(handler.openExternalUrl("java\tscript:alert(1)"))

        assertEquals(listOf("https://www.hejto.pl/x", "mailto:kasia@example.com"), handler.opened)
    }

    @Test
    fun openExternalUrlReportsFailureWhenNoAppCanHandleTheLink() {

        assertFalse(RecordingHandler(IllegalArgumentException("no browser")).openExternalUrl("https://example.com"))
        assertFalse(RecordingHandler(ActivityNotFoundException("no browser")).openExternalUrl("https://example.com"))
    }
}
