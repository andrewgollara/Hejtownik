package pl.hejtownik.android.login

import pl.hejtownik.android.stripKotlinComments
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WebViewLoginGuardTest {
    private val appDir = File(checkNotNull(System.getProperty("user.dir"))).also { check(File(it, "build.gradle.kts").exists()) }
    private val driver = stripKotlinComments(File(appDir, "src/main/kotlin/pl/hejtownik/android/login/AndroidWebLoginDriver.kt").readText())

    @Test
    fun theDriverIsLockedDown() {
        assertFalse("addJavascriptInterface" in File(appDir, "src/main/kotlin/pl/hejtownik/android/login/AndroidWebLoginDriver.kt").readText(), "no JavaScript bridge, not even named")
        for (setting in listOf("allowFileAccess = false", "allowContentAccess = false", "mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW", "setGeolocationEnabled(false)", "setAcceptThirdPartyCookies(view, false)", "saveFormData = false")) {
            assertTrue(setting in driver, "AndroidWebLoginDriver must set: $setting")
        }
        assertFalse(Regex("""allowFileAccess\s*=\s*true|allowContentAccess\s*=\s*true|MIXED_CONTENT_ALWAYS_ALLOW|onReceivedSslError""").containsMatchIn(driver), "a TLS error is never clicked through")
        assertTrue("WebLoginScripts.isAllowedNavigation" in driver && "shouldOverrideUrlLoading" in driver, "every navigation goes through the host allowlist")
        assertFalse(Regex("""\bIntent\b|\bstartActivity\b|\bLog\.""").containsMatchIn(driver), "the login WebView never leaves the app and never logs")
    }

    @Test
    fun theDriverLoadsOnlyTheAllowlistedLoginUrl() {
        val loads = Regex("""\bloadUrl\((.*)\)""").findAll(driver).map { it.groupValues[1].trim() }.toList()
        assertEquals(listOf("loginUrl, PrivacySignals.headers"), loads, "the one load carries the privacy signals")
        assertTrue(Regex("""if \(!WebLoginScripts\.isAllowedNavigation\(loginUrl\)\)""").containsMatchIn(driver), "the URL is checked before it is loaded")
    }

    @Test
    fun everySubresourceOfThePageAndOfItsServiceWorkersGoesThroughTheRequestPolicy() {

        val gate = Regex("""shouldInterceptRequest\(request: WebResourceRequest\): WebResourceResponse\? =\s*if \(LoginRequestPolicy\.isAllowed\(request\.url\.toString\(\)\)\) null else blockedResponse\(\)""")
        assertEquals(1, gate.findAll(driver).count(), "the service worker client asks the policy")
        val page = Regex("""shouldInterceptRequest\(view: WebView, request: WebResourceRequest\): WebResourceResponse\? =\s*if \(LoginRequestPolicy\.isAllowed\(request\.url\.toString\(\)\)\) null else blockedResponse\(\)""")
        assertEquals(1, page.findAll(driver).count(), "the page's client asks the policy")
        assertEquals(3, Regex("""shouldInterceptRequest""").findAll(driver).count(), "the two policy gates plus the pass-through that clear() hands back")
        assertEquals(1, Regex("""shouldInterceptRequest\(request: WebResourceRequest\): WebResourceResponse\? = null""").findAll(driver).count(), "the only other interceptor lets everything through, in clear()")
        assertTrue("setServiceWorkerClient" in driver, "service workers are covered")
        assertTrue("WebResourceResponse(\"text/plain\", \"UTF-8\", 403," in driver, "a refused request gets an empty 403")
    }

    @Test
    fun theDriverRunsOnlyTheTwoPinnedScriptsAndWipesTheStateAfterwards() {
        val scripts = Regex("""evaluate\(view, ([^\n]*)\)\s*$""", RegexOption.MULTILINE).findAll(driver).map { it.groupValues[1] }.toList()
        assertTrue(scripts.isNotEmpty() && scripts.all { it.startsWith("WebLoginScripts.") }, "only the pinned scripts run: $scripts")
        val clear = driver.substringAfter("override suspend fun clear()").substringBefore("private fun destroyView()")
        for (call in listOf("destroyView()", "removeAllCookies", "flush()", "deleteAllData")) assertTrue(call in clear, "clear() must call $call")
        val destroy = driver.substringAfter("private fun destroyView()").substringBefore("private fun hasSessionCookie")
        for (call in listOf("stopLoading()", "clearCache(true)", "clearHistory()", "destroy()")) assertTrue(call in destroy, "destroyView() must call $call")
    }

    @Test
    fun thePasswordIsNeverLoggedStoredOrPrinted() {
        assertFalse(Regex("""\bLog\.|println|Timber|logger""").containsMatchIn(driver))
    }

    @Test
    fun onlyHttpsHejtoPlIsAllowed() {
        assertTrue(WebLoginScripts.isAllowedNavigation("https://www.hejto.pl/logowanie"))
        assertTrue(WebLoginScripts.isAllowedNavigation("https://www.hejto.pl:443/"))
        for (bad in listOf("http://www.hejto.pl/", "https://hejto.pl/", "https://www.hejto.pl.evil.example/", "https://evil.example/www.hejto.pl", "https://user@www.hejto.pl/", "https://www.hejto.pl:8443/", "javascript:alert(1)", "file:///etc/passwd", "", null, "not a url")) {
            assertFalse(WebLoginScripts.isAllowedNavigation(bad), "must be blocked: $bad")
        }
    }

    @Test
    fun onlyApprovedCookieNamesSurviveTheParser() {
        val header = "__Secure-authjs.session-token.0=AAA; sesscookie=1.2|3; tracker=SECRET; __Secure-authjs.session-token.1=BB==; =x; noequals"
        val kept = WebLoginScripts.acceptedCookies(header) { it.startsWith("__Secure-authjs.session-token") || it == "sesscookie" }
        assertEquals(mapOf("__Secure-authjs.session-token.0" to "AAA", "sesscookie" to "1.2|3", "__Secure-authjs.session-token.1" to "BB=="), kept)
        assertTrue(WebLoginScripts.acceptedCookies(null) { true }.isEmpty())
        assertTrue(WebLoginScripts.acceptedCookies("  ") { true }.isEmpty())
    }

    @Test
    fun aPasswordCannotBreakOutOfTheScript() {
        val nasty = "\"; alert(1); //\\ </script>\n' `\${x}&"
        val literal = WebLoginScripts.jsString(nasty)
        assertTrue(literal.startsWith("\"") && literal.endsWith("\""))
        val inner = literal.substring(1, literal.length - 1)
        assertFalse(Regex("""(?<!\\)"""").containsMatchIn(inner.replace("\\\\", "")), "every quote is escaped: $literal")
        assertFalse("<" in literal || ">" in literal || "\n" in literal || " " in literal, literal)
        val script = WebLoginScripts.fillAndSubmit("kasia", nasty)
        assertTrue(script.contains(literal))
        assertFalse(nasty in script)
    }
}
