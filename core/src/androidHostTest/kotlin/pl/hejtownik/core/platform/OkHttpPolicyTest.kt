package pl.hejtownik.core.platform

import okhttp3.Cache
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import java.nio.file.Files
import kotlin.io.path.deleteRecursively
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame

class OkHttpPolicyTest {

    private val recordingJar = object : CookieJar {
        override fun loadForRequest(url: HttpUrl): List<Cookie> = emptyList()
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = Unit
    }

    @Test
    fun policyOverridesCookieJarCacheAndRedirects() {
        val cacheDir = Files.createTempDirectory("hejto-okhttp-policy")
        try {
            val client = OkHttpClient.Builder()
                .cookieJar(recordingJar)
                .cache(Cache(cacheDir.toFile(), 1024L * 1024L))
                .followRedirects(true)
                .followSslRedirects(true)
                .applyHejtoOkHttpPolicy()
                .build()

            assertSame(CookieJar.NO_COOKIES, client.cookieJar)
            assertNull(client.cache)
            assertFalse(client.followRedirects)
            assertFalse(client.followSslRedirects)
        } finally {
            @OptIn(kotlin.io.path.ExperimentalPathApi::class)
            cacheDir.deleteRecursively()
        }
    }

    @Test
    fun defaultEngineIsCreatedWithThePolicyAndCanBeClosed() {
        createHttpClientEngine().close()
    }
}
