package pl.hejtownik.core.auth

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class CookieJarTest {

    @Test
    fun keepsNameAndValueAndIgnoresOddAttributes() {
        val jar = CookieJar()
        jar.absorb(listOf("sesscookie=1790696015.654.43|3ad8; Expires=Thu, 01-Oct-26 15:33:34 GMT; Max-Age=172800; Path=/?(.*); Secure; HttpOnly"))
        assertEquals("1790696015.654.43|3ad8", jar["sesscookie"])
        assertEquals("sesscookie=1790696015.654.43|3ad8", jar.cookieHeader())
    }

    @Test
    fun valuesAreStoredRawWithoutDecoding() {
        val jar = CookieJar()
        jar.absorb(listOf("__Host-authjs.csrf-token=abc%7Cdef; Path=/; HttpOnly; Secure; SameSite=Lax"))
        assertEquals("abc%7Cdef", jar["__Host-authjs.csrf-token"])
    }

    @Test
    fun laterCookieOverridesEarlierAndOrderIsInsertionOrder() {
        val jar = CookieJar()
        jar.absorb(listOf("a=1; Path=/", "b=2; Path=/"))
        jar.absorb(listOf("a=3; Path=/"))
        assertEquals("a=3; b=2", jar.cookieHeader())
        assertEquals(setOf("a", "b"), jar.names())
    }

    @Test
    fun emptyValueOrMaxAgeZeroDeletesTheCookie() {
        val jar = CookieJar()
        jar.absorb(listOf("__Secure-authjs.session-token.1=chunk; Path=/", "keep=me"))
        jar.absorb(listOf("__Secure-authjs.session-token.1=; Path=/; Max-Age=0", "keep=; Path=/"))
        assertNull(jar["__Secure-authjs.session-token.1"])
        assertNull(jar["keep"])
        assertNull(jar.cookieHeader())
        assertEquals(0, jar.size)
    }

    @Test
    fun malformedHeadersAreIgnored() {
        val jar = CookieJar()
        jar.absorb(listOf("", "=novalue", "novalue", "  ; Path=/"))
        assertEquals(0, jar.size)
    }

    @Test
    fun foldedSetCookieHeaderIsSplitOnCookieBoundariesOnly() {

        val folded = "sesscookie=abc|def; Expires=Thu, 01-Oct-26 15:33:34 GMT; Max-Age=172800; Path=/?(.*); Secure; HttpOnly, " +
            "__Host-authjs.csrf-token=tok%7Chash; Path=/; HttpOnly; Secure; SameSite=Lax, " +
            "__Secure-authjs.callback-url=https%3A%2F%2Fwww.hejto.pl; Path=/; Expires=Fri, 02 Oct 2026 07:02:58 GMT; Secure"
        val parts = CookieJar.splitFoldedSetCookie(folded)
        assertEquals(3, parts.size)

        val jar = CookieJar()
        jar.absorb(listOf(folded))
        assertEquals("abc|def", jar["sesscookie"])
        assertEquals("tok%7Chash", jar["__Host-authjs.csrf-token"])
        assertEquals("https%3A%2F%2Fwww.hejto.pl", jar["__Secure-authjs.callback-url"])
    }

    @Test
    fun twoFoldedCookiesWithoutAnyExpiresAreSplit() {
        val parts = CookieJar.splitFoldedSetCookie("a=1; Path=/; Secure, b=2; Path=/; HttpOnly")
        assertEquals(listOf("a=1; Path=/; Secure", "b=2; Path=/; HttpOnly"), parts)
    }

    @Test
    fun theCommaInsideExpiresIsNotABoundaryButTheOneAfterItIs() {
        val parts = CookieJar.splitFoldedSetCookie(
            "sesscookie=abc; Expires=Thu, 01-Oct-26 15:33:34 GMT; Path=/?(.*); Secure, __Secure-x.y=def; Path=/",
        )
        assertEquals(
            listOf(
                "sesscookie=abc; Expires=Thu, 01-Oct-26 15:33:34 GMT; Path=/?(.*); Secure",
                "__Secure-x.y=def; Path=/",
            ),
            parts,
        )
    }

    @Test
    fun aSingleCookieIsReturnedUnchanged() {
        assertEquals(
            listOf("a=1; Expires=Fri, 02 Oct 2026 07:02:58 GMT; Path=/"),
            CookieJar.splitFoldedSetCookie("a=1; Expires=Fri, 02 Oct 2026 07:02:58 GMT; Path=/"),
        )
    }

    @Test
    fun aCommaWithoutWhitespaceIsPartOfTheValue() {
        assertEquals(listOf("a=1,b=2"), CookieJar.splitFoldedSetCookie("a=1,b=2"))
    }

    @Test
    fun anyAmountOfWhitespaceAfterTheBoundaryCommaIsAccepted() {
        assertEquals(listOf("a=1", "b=2"), CookieJar.splitFoldedSetCookie("a=1,   b=2"))
        assertEquals(listOf("a=1", "b=2"), CookieJar.splitFoldedSetCookie("a=1,\tb=2"))
    }

    @Test
    fun aCommaFollowedByNonCookieTextIsNotABoundary() {
        assertEquals(listOf("a=hello, big world"), CookieJar.splitFoldedSetCookie("a=hello, big world"))
        assertEquals(listOf("a=1,"), CookieJar.splitFoldedSetCookie("a=1, "))
    }

    @Test
    fun emptyAndBlankInputsYieldNoCookies() {
        assertEquals(emptyList(), CookieJar.splitFoldedSetCookie(""))
        assertEquals(emptyList(), CookieJar.splitFoldedSetCookie("   "))
    }

    @Test
    fun everyTokenCharacterIsRecognisedInTheNameOfTheNextCookie() {
        val name = "aZ09!#\$%&'*+-.^_`|~"
        assertEquals(listOf("a=1", "$name=2"), CookieJar.splitFoldedSetCookie("a=1, $name=2"))
    }

    @Test
    fun snapshotIsACopy() {
        val jar = CookieJar()
        jar.absorb(listOf("a=1"))
        val snapshot = jar.snapshot()
        jar.absorb(listOf("a=2"))
        assertEquals("1", snapshot["a"])
        assertEquals("2", jar["a"])
    }

    @Test
    fun toStringNeverShowsValues() {
        val jar = CookieJar()
        jar.absorb(listOf("__Secure-authjs.session-token=SECRET-JWT; Path=/"))
        assertFalse("SECRET-JWT" in jar.toString())
    }
}
