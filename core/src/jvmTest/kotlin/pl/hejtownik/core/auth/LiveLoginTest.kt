@file:OptIn(ExperimentalTime::class)

package pl.hejtownik.core.auth

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

class LiveLoginTest {

    @Test
    fun logsInAndReadsNotifications() {
        val enabled = System.getenv("HEJTO_LIVE_LOGIN") == "1"
        val user = System.getenv("HEJTO_USER")
        val pass = System.getenv("HEJTO_PASS")
        val inCi = System.getenv("CI").equals("true", ignoreCase = true)
        val run = enabled && !user.isNullOrBlank() && !pass.isNullOrBlank() && !inCi
        if (!run) {
            println("LiveLoginTest skipped (needs HEJTO_LIVE_LOGIN=1, HEJTO_USER, HEJTO_PASS; never in CI)")
            assumeTrue("live login test is opt-in", false)
        }

        runBlocking {
            val userAgent = "Hejtownik/0.1 (JVM live test)"
            val client = HttpClient(OkHttp) { followRedirects = false }
            try {
                val session = when (val result = HejtoWebLogin(client, userAgent = userAgent).login(Credentials(user, pass))) {
                    is LoginResult.Ok -> result.session

                    is LoginResult.Err -> fail("login failed: ${result.error::class.simpleName}")
                }
                assertTrue(session.expiresAt > Clock.System.now(), "the issued token is already expired")
                assertTrue(session.accessToken.length > 20, "the issued token looks too short")
                println("LiveLoginTest: logged in as ${session.username}")

                val response = client.get("https://api.hejto.pl/account/notifications") {
                    header(HttpHeaders.Authorization, "Bearer ${session.accessToken}")
                    header(HttpHeaders.UserAgent, userAgent)
                    header(HttpHeaders.Accept, "application/json")
                    header(HttpHeaders.AcceptLanguage, "pl-PL")
                }
                println("LiveLoginTest: GET /account/notifications -> ${response.status.value}")
                assertEquals(HttpStatusCode.OK, response.status)
            } finally {
                client.close()
            }
        }
    }
}
