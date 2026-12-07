package pl.hejtownik.android.login

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LoginRequestPolicyTest {

    @Test
    fun theLoginPageItsScriptsItsApiAndItsCdnAreAllowed() {
        for (url in listOf(
            "https://www.hejto.pl/logowanie",
            "https://www.hejto.pl/_next/static/chunks/main.js",
            "https://www.hejto.pl/api/auth/csrf",
            "https://hejto.pl/",
            "https://api.hejto.pl/posts",
            "https://cdn.hejto.pl/uploads/a.png",
            "https://WWW.HEJTO.PL./x",
            "https://challenges.cloudflare.com/turnstile/v0/api.js",
            "data:image/png;base64,AAAA",
            "blob:https://www.hejto.pl/1234",
            "about:blank",
        )) assertTrue(LoginRequestPolicy.isAllowed(url), "must be allowed: $url")
    }

    @Test
    fun everyTrackerTheSiteLoadsIsBlocked() {
        for (url in listOf(
            "https://www.googletagmanager.com/gtm.js?id=GTM-TQZQZ9J",
            "https://www.google-analytics.com/g/collect",
            "https://stats.g.doubleclick.net/j/collect",
            "https://googleads.g.doubleclick.net/pagead/viewthroughconversion/1/",
            "https://connect.facebook.net/en_US/fbevents.js",
            "https://www.facebook.com/tr/?id=1",
            "https://snap.licdn.com/li.lms-analytics/insight.min.js",
            "https://px.ads.linkedin.com/collect",
            "https://cdn.spolecznosci.net/x.js",
            "https://cmp.tri-table.com/cmp.js",
        )) assertFalse(LoginRequestPolicy.isAllowed(url), "must be blocked: $url")
    }

    @Test
    fun lookAlikesAndPlainHttpAreBlocked() {
        for (url in listOf(
            "http://www.hejto.pl/",
            "https://hejto.pl.evil.example/",
            "https://evilhejto.pl/",
            "https://www.hejto.pl@evil.example/",
            "https://user@www.hejto.pl/",
            "https://www.hejto.pl:8443/",
            "https://evil.example/?u=www.hejto.pl",
            "https://notcloudflare.com/challenges.cloudflare.com",
            "wss://www.hejto.pl/",
            "javascript:alert(1)",
            "file:///etc/passwd",
            "", null, "not a url",
        )) assertFalse(LoginRequestPolicy.isAllowed(url), "must be blocked: $url")
    }

    @Test
    fun theOneSwitchLetsEverythingThroughWhenOff() {
        assertTrue(LoginRequestPolicy.isAllowed("https://www.googletagmanager.com/gtm.js", blocking = false))
        assertTrue(LoginRequestPolicy.BLOCK_THIRD_PARTY, "shipped on; flip the constant only after a live check shows a problem")
    }
}
