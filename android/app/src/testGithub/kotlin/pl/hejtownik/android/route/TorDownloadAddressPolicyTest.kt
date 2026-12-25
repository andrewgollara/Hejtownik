package pl.hejtownik.android.route

import kotlin.test.Test
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TorDownloadAddressPolicyTest {
    private val policy = TorDownloadAddressPolicy()

    @Test
    fun theGithubHostsOverHttpsAreAllowed() {
        for (url in listOf(
            "https://github.com/owner/repo/releases/download/v1/hejtownik-tor-1-x86_64.so",
            "https://objects.githubusercontent.com/github-production-release-asset/1?X-Amz=1&b=2",
            "https://release-assets.githubusercontent.com/a/b",
            "HTTPS://GitHub.com/x",
        )) assertTrue(policy.allows(url), url)
    }

    @Test
    fun everythingElseIsRefused() {
        for (url in listOf(
            "http://github.com/x",
            "https://githubusercontent.com/x",
            "https://evilgithubusercontent.com/x",
            "https://github.com.evil.example/x",
            "https://evil.example/github.com",
            "https://github.com@evil.example/x",
            "https://user:pw@github.com/x",
            "https://user@objects.githubusercontent.com/x",
            "https://github.com:8443/x",
            "https://github.com:443/x",
            "https://127.0.0.1/x",
            "https://[::1]/x",
            "https://192.168.1.1/x",
            "https://github.com./x",
            "https://.githubusercontent.com/x",
            "https://github.com\\@evil.example/x",
            "ftp://github.com/x",
            "file:///data/x",
            "//github.com/x",
            "/relative/path",
            "",
            "not a url",
        )) assertFalse(policy.allows(url), url)
    }

    @Test
    fun aDebugAuthorityAllowsExactlyThatHostAndPortOverHttpsAndNothingElse() {
        val debug = TorDownloadAddressPolicy(debugAuthority = "127.0.0.1:8443")
        assertTrue(debug.allows("https://127.0.0.1:8443/mods/hejtownik-tor-1-x86_64.so"))
        assertFalse(debug.allows("http://127.0.0.1:8443/mods/x"), "still https only")
        assertFalse(debug.allows("https://127.0.0.1:9999/x"))
        assertFalse(debug.allows("https://127.0.0.2:8443/x"))
        assertFalse(debug.allows("https://evil@127.0.0.1:8443/x"), "still no userinfo")
        assertTrue(debug.allows("https://github.com/x"), "the real hosts stay allowed")
        assertEquals(false, policy.allows("https://127.0.0.1:8443/x"), "no debug authority in the default policy (the release build)")
    }

    @Test
    fun theUnroutedTransportRefusesAForeignAddressItself() {
        val transport = OkHttpTorModuleTransport(policy)
        for (url in listOf("http://github.com/x", "https://evil.example/x", "https://github.com@evil.example/x", "https://127.0.0.1/x", "not a url")) {
            assertFailsWith<IOException>(url) { transport.get(url) }
        }
    }
}
