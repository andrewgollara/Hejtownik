package pl.hejtownik.core.auth

import io.ktor.client.HttpClient
import pl.hejtownik.core.api.privacySignals
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.forms.prepareForm
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.HttpStatement
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.contentLength
import io.ktor.http.isSuccess
import io.ktor.utils.io.readBuffer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.readByteArray
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import pl.hejtownik.core.CoreLogger
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class HejtoWebLogin(
    private val client: HttpClient,
    private val userAgent: String,
    baseUrl: String = "https://www.hejto.pl",
    private val json: Json = Json { ignoreUnknownKeys = true },
    private val logger: CoreLogger = CoreLogger.None,
    private val timeout: Duration = 60.seconds,
) : LoginStrategy {

    init {
        require(baseUrl.startsWith(HTTPS) && baseUrl.trimEnd('/').length > HTTPS.length) {
            "baseUrl must be an https:// URL with a host"
        }
        require(timeout.isPositive()) { "timeout must be positive" }
    }

    private val baseUrl: String = baseUrl.trimEnd('/')

    override suspend fun login(credentials: Credentials): LoginResult {
        return try {


            withContext(Dispatchers.Default) {
                withTimeoutOrNull(timeout) { attempt(credentials) }
            } ?: run {
                logger.log("login: timed out")
                LoginResult.Err(LoginError.Network(LoginTransportException("login timed out")))
            }
        } catch (e: CancellationException) {

            currentCoroutineContext().ensureActive()
            networkFailure(e)
        } catch (e: Exception) {
            networkFailure(e)
        }
    }

    private fun networkFailure(e: Exception): LoginResult {
        val name = e::class.simpleName ?: "Exception"
        logger.log("login: transport failure $name")
        return LoginResult.Err(LoginError.Network(LoginTransportException(name)))
    }

    private suspend fun attempt(credentials: Credentials): LoginResult {


        val http = client.config {
            followRedirects = false
            expectSuccess = false
        }
        try {
            return exchange(http, credentials, CookieJar())
        } finally {
            http.close()
        }
    }

    private suspend fun exchange(http: HttpClient, credentials: Credentials, jar: CookieJar): LoginResult {

        val csrfResponse = http.prepareGet("$baseUrl/api/auth/csrf") { polite(jar) }.snapshot(readBody = true)
        jar.absorb(csrfResponse.setCookies())
        logger.log("login: csrf step ${csrfResponse.status.value}, cookies=${jar.names()}")
        failureFor(csrfResponse, "csrf")?.let { return LoginResult.Err(it) }
        if (csrfResponse.bodyTooLarge) return LoginResult.Err(LoginError.FlowChanged("csrf step response too large"))
        val csrfToken = parseCsrfToken(csrfResponse.body.orEmpty())
            ?: return LoginResult.Err(LoginError.FlowChanged("csrf step returned no csrfToken"))


        val callback = http.prepareForm(
            url = "$baseUrl/api/auth/callback/credentials",
            formParameters = Parameters.build {
                append("csrfToken", csrfToken)
                append("username", credentials.username)
                append("password", credentials.password)
                append("json", "true")
            },
        ) { polite(jar) }.snapshot(readBody = false)
        jar.absorb(callback.setCookies())
        logger.log("login: callback step ${callback.status.value}, cookies=${jar.names()}")
        failureFor(callback, "callback")?.let { return LoginResult.Err(it) }


        if (!CookieJar().apply { absorb(callback.setCookies()) }.hasSessionToken()) {
            val location = callback.headers[HttpHeaders.Location].orEmpty()
            val errorCode = ERROR_PARAMETER.find(location)?.groupValues?.get(1)
            return LoginResult.Err(
                when (errorCode) {
                    null -> LoginError.FlowChanged("callback returned ${callback.status.value} without a session cookie")
                    "CredentialsSignin" -> LoginError.InvalidCredentials
                    else -> LoginError.FlowChanged("callback redirected with error=$errorCode")
                },
            )
        }

        return fetchSession(http, jar, credentials.username)
    }

    private suspend fun fetchSession(http: HttpClient, jar: CookieJar, loginUsername: String): LoginResult {
        val sessionResponse = http.prepareGet("$baseUrl/api/auth/session") { polite(jar) }.snapshot(readBody = true)
        jar.absorb(sessionResponse.setCookies())
        logger.log("login: session step ${sessionResponse.status.value}")
        failureFor(sessionResponse, "session")?.let { return LoginResult.Err(it) }
        if (sessionResponse.bodyTooLarge) return LoginResult.Err(LoginError.FlowChanged("session step response too large"))
        return buildSession(sessionResponse.body.orEmpty(), loginUsername, jar)
    }

    suspend fun sessionFromCookies(cookies: Map<String, String>, loginUsername: String): LoginResult {
        val jar = CookieJar()
        jar.absorb(cookies.filterKeys { isSessionCookieName(it) }.map { (name, value) -> "$name=$value" })
        if (!jar.names().any { SESSION_COOKIE.matches(it) }) return LoginResult.Err(LoginError.FlowChanged("no session cookie to exchange"))
        return try {
            withContext(Dispatchers.Default) {
                withTimeoutOrNull(timeout) {
                    val http = client.config {
                        followRedirects = false
                        expectSuccess = false
                    }
                    try {
                        fetchSession(http, jar, loginUsername)
                    } finally {
                        http.close()
                    }
                }
            } ?: LoginResult.Err(LoginError.Network(LoginTransportException("login timed out")))
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            networkFailure(e)
        } catch (e: Exception) {
            networkFailure(e)
        }
    }

    override suspend fun renewFromCookies(session: Session): LoginResult {
        val jar = CookieJar()
        jar.absorb(session.cookies.filterKeys { isSessionCookieName(it) }.map { (name, value) -> "$name=$value" })
        if (!jar.names().any { SESSION_COOKIE.matches(it) }) return LoginResult.Err(LoginError.FlowChanged("no session cookie to renew from"))
        return try {
            withContext(Dispatchers.Default) {
                withTimeoutOrNull(timeout) {
                    val http = client.config {
                        followRedirects = false
                        expectSuccess = false
                    }
                    try {
                        refreshThenSession(http, jar, session.username)
                    } finally {
                        http.close()
                    }
                }
            } ?: run {
                logger.log("renewal: timed out")
                LoginResult.Err(LoginError.Network(LoginTransportException("renewal timed out")))
            }
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            networkFailure(e)
        } catch (e: Exception) {
            networkFailure(e)
        }
    }

    private suspend fun refreshThenSession(http: HttpClient, jar: CookieJar, username: String): LoginResult {
        val refresh = http.prepareGet("$baseUrl/api/auth/refresh-token?next=_silent") { polite(jar) }.snapshot(readBody = false)
        val answered = CookieJar().apply { absorb(refresh.setCookies()) }
        val rotated = answered.names().any { SESSION_COOKIE.matches(it) }

        if (rotated) jar.removeWhere { SESSION_COOKIE.matches(it) }
        jar.absorb(refresh.setCookies())
        logger.log("renewal: refresh step ${refresh.status.value}, cookies=${jar.names()}")
        failureFor(refresh, "refresh")?.let { return LoginResult.Err(it) }

        val redirectWithSession = refresh.status.value in 300..399 && rotated
        if (!refresh.status.isSuccess() && !redirectWithSession) {
            return LoginResult.Err(LoginError.FlowChanged("refresh step returned ${refresh.status.value}"))
        }
        return fetchSession(http, jar, username)
    }

    private fun HttpRequestBuilder.polite(jar: CookieJar) {
        header(HttpHeaders.UserAgent, userAgent)
        header(HttpHeaders.Accept, "application/json")
        header(HttpHeaders.AcceptLanguage, "pl-PL")
        privacySignals()
        jar.cookieHeader()?.let { header(HttpHeaders.Cookie, it) }
    }

    private class StepResponse(
        val status: HttpStatusCode,
        val headers: Headers,
        val body: String?,
        val bodyTooLarge: Boolean,
    ) {
        fun setCookies(): List<String> = headers.getAll(HttpHeaders.SetCookie).orEmpty()
    }

    private suspend fun HttpStatement.snapshot(readBody: Boolean): StepResponse = execute { response ->
        var body: String? = null
        var tooLarge = false
        if (readBody && response.status == HttpStatusCode.OK) {
            val declared = response.contentLength()
            if (declared != null && declared > MAX_BODY_BYTES) {
                tooLarge = true
            } else {
                val bytes = response.bodyAsChannel().readBuffer(MAX_BODY_BYTES + 1L).readByteArray()
                if (bytes.size > MAX_BODY_BYTES) tooLarge = true else body = bytes.decodeToString()
            }
        }
        StepResponse(response.status, response.headers, body, tooLarge)
    }

    private fun failureFor(response: StepResponse, step: String): LoginError? {
        val isHtml = response.headers[HttpHeaders.ContentType]?.trimStart()?.startsWith("text/html", ignoreCase = true) == true
        val challenged = response.headers["cf-mitigated"].equals("challenge", ignoreCase = true) ||
            response.status == HttpStatusCode.Forbidden ||
            (isHtml && response.status == HttpStatusCode.ServiceUnavailable)
        return when {
            challenged -> LoginError.BotProtection
            response.status == HttpStatusCode.ProxyAuthenticationRequired -> LoginError.Network(LoginTransportException("HTTP 407"))
            response.status == HttpStatusCode.TooManyRequests -> LoginError.RateLimited(retryAfter(response.headers))

            response.status.value >= 500 || response.status == HttpStatusCode.RequestTimeout ->
                LoginError.Network(LoginTransportException("HTTP ${response.status.value}"))
            step != "callback" && step != "refresh" && response.status != HttpStatusCode.OK ->
                LoginError.FlowChanged("$step step returned ${response.status.value}")
            else -> null
        }
    }

    private fun retryAfter(headers: Headers): Duration? =
        headers[HttpHeaders.RetryAfter]?.trim()?.toLongOrNull()?.takeIf { it >= 0 }?.coerceAtMost(MAX_RETRY_AFTER_SECONDS)?.seconds

    private fun CookieJar.hasSessionToken(): Boolean = names().any { SESSION_COOKIE.matches(it) }

    private fun parseCsrfToken(body: String): String? =
        parseObject(body)?.string("csrfToken")?.takeIf { it.isNotBlank() }

    private fun buildSession(body: String, loginUsername: String, jar: CookieJar): LoginResult {
        val unusable = LoginResult.Err(LoginError.FlowChanged("session step returned no usable accessToken/accessTokenExpiry"))
        val root = parseObject(body) ?: return unusable
        val accessToken = root.string("accessToken")?.takeIf { it.isNotBlank() } ?: return unusable
        val rawExpiry = (root["accessTokenExpiry"] as? JsonPrimitive)?.longOrNull ?: return unusable
        val expiresAtMillis = plausibleExpiryMillis(rawExpiry)
            ?: return LoginResult.Err(LoginError.FlowChanged("session step returned implausible accessTokenExpiry"))
        val user = root["user"] as? JsonObject
        val username = root.string("username")
            ?: user?.string("username")
            ?: user?.string("name")
            ?: loginUsername
        return LoginResult.Ok(
            Session(
                accessToken = accessToken,

                refreshToken = null,
                expiresAtEpochMillis = expiresAtMillis,
                username = username,
                cookies = jar.snapshot().filterKeys { it == LOAD_BALANCER_COOKIE || SESSION_COOKIE.matches(it) },
            ),
        )
    }

    private fun plausibleExpiryMillis(raw: Long): Long? = when (raw) {
        in MIN_EXPIRY_MILLIS..MAX_EXPIRY_MILLIS -> raw
        in MIN_EXPIRY_MILLIS / 1000..MAX_EXPIRY_MILLIS / 1000 -> raw * 1000
        else -> null
    }

    private fun parseObject(body: String): JsonObject? = try {
        json.parseToJsonElement(body) as? JsonObject
    } catch (e: SerializationException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    companion object {
        fun isSessionCookieName(name: String): Boolean = name == LOAD_BALANCER_COOKIE || SESSION_COOKIE.matches(name)

        private const val HTTPS = "https://"
        private const val MAX_BODY_BYTES = 1_048_576
        private const val MAX_RETRY_AFTER_SECONDS = 3_600L
        private const val LOAD_BALANCER_COOKIE = "sesscookie"
        private const val MIN_EXPIRY_MILLIS = 1_000_000_000_000L
        private const val MAX_EXPIRY_MILLIS = 4_100_000_000_000L
        private val ERROR_PARAMETER = Regex("""[?&]error=([A-Za-z0-9_]{1,64})""")
        private val SESSION_COOKIE = Regex("""^(__Secure-|__Host-)?authjs\.session-token(\.\d+)?$""")
    }
}

internal class LoginTransportException(message: String) : RuntimeException(message)
