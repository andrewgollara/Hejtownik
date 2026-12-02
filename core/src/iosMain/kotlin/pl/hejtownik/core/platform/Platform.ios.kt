package pl.hejtownik.core.platform

import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.darwin.Darwin
import platform.Foundation.NSHTTPCookieAcceptPolicy
import platform.Foundation.NSMutableURLRequest
import platform.Foundation.NSURLRequestReloadIgnoringLocalCacheData
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.setHTTPShouldHandleCookies

actual fun platformName(): String = "iOS"

actual fun createHttpClientEngine(): HttpClientEngine = Darwin.create {
    configureSession { applyHejtoDarwinPolicy() }
    configureRequest { applyHejtoDarwinPolicy() }
}

internal fun NSURLSessionConfiguration.applyHejtoDarwinPolicy() {
    HTTPCookieStorage = null
    HTTPShouldSetCookies = false
    HTTPCookieAcceptPolicy = NSHTTPCookieAcceptPolicy.NSHTTPCookieAcceptPolicyNever
    URLCache = null
    requestCachePolicy = NSURLRequestReloadIgnoringLocalCacheData
}

internal fun NSMutableURLRequest.applyHejtoDarwinPolicy() {
    setHTTPShouldHandleCookies(false)
    setCachePolicy(NSURLRequestReloadIgnoringLocalCacheData)
}
