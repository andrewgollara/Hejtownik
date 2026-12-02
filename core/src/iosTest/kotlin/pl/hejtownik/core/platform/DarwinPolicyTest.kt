package pl.hejtownik.core.platform

import platform.Foundation.HTTPShouldHandleCookies
import platform.Foundation.NSHTTPCookieAcceptPolicy
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSURL
import platform.Foundation.NSURLCache
import platform.Foundation.NSURLRequestReloadIgnoringLocalCacheData
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.setHTTPShouldHandleCookies
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarwinPolicyTest {

    @Test
    fun sessionConfigurationHasNoCookiesAndNoCache() {
        val configuration = NSURLSessionConfiguration.defaultSessionConfiguration

        configuration.URLCache = NSURLCache.sharedURLCache
        configuration.HTTPShouldSetCookies = true

        configuration.applyHejtoDarwinPolicy()

        assertNull(configuration.HTTPCookieStorage)
        assertFalse(configuration.HTTPShouldSetCookies)
        assertEquals(NSHTTPCookieAcceptPolicy.NSHTTPCookieAcceptPolicyNever, configuration.HTTPCookieAcceptPolicy)
        assertNull(configuration.URLCache)
        assertEquals(NSURLRequestReloadIgnoringLocalCacheData, configuration.requestCachePolicy)
    }

    @Test
    fun requestsDoNotHandleCookies() {
        val request = NSMutableURLRequest.requestWithURL(NSURL(string = "https://api.hejto.pl/posts"))
        assertTrue(request.HTTPShouldHandleCookies(), "precondition: Foundation handles cookies by default")

        request.applyHejtoDarwinPolicy()

        assertFalse(request.HTTPShouldHandleCookies())
        assertEquals(NSURLRequestReloadIgnoringLocalCacheData, request.cachePolicy)
    }

    @Test
    fun platformEngineCanBeCreatedAndClosed() {
        createHttpClientEngine().close()
    }
}
