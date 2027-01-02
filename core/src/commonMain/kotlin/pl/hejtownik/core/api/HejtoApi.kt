@file:OptIn(ExperimentalTime::class)

package pl.hejtownik.core.api

import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import io.ktor.client.request.prepareRequest
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.contentLength
import io.ktor.http.contentType
import io.ktor.http.encodedPath
import io.ktor.http.isSuccess
import io.ktor.utils.io.readBuffer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.io.readByteArray
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.serializer
import pl.hejtownik.core.CoreLogger
import pl.hejtownik.core.auth.LoginError
import pl.hejtownik.core.model.PrivateContentSerializer
import pl.hejtownik.core.model.sanitizedDecodingError
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.TimeSource

enum class AuthMode {
    None,

    IfAvailable,

    Required,
}

data class ApiReply(
    val status: Int,
    val location: String?,
    val link: String?,
    val body: String?,
    val bodyTooLarge: Boolean = false,
) {
    override fun toString(): String = "ApiReply(status=$status, bodyLength=${body?.length})"
}

object NoTokenSource : TokenSource {
    override suspend fun accessToken(): String? = null
    override suspend fun refreshAfterUnauthorized(rejectedToken: String): RefreshOutcome = RefreshOutcome.LoggedOut
}

class HejtoApi(
    private val client: HttpClient,
    private val tokenSource: TokenSource,
    private val userAgent: String,
    private val json: Json = HejtoJson.default,
    baseUrl: String = "https://api.hejto.pl",
    private val clock: Clock = Clock.System,
    private val maxRateLimitRetries: Int = 2,
    private val maxRateLimitWait: Duration = 30.seconds,
    private val rateLimitBaseDelay: Duration = 1.seconds,
    private val logger: CoreLogger = CoreLogger.None,
) {

    private val origin: Url = parseOrigin(baseUrl)
    private val originHost: String = origin.host.lowercase()

    init {
        require(maxRateLimitRetries >= 0) { "maxRateLimitRetries must not be negative" }
        require(!rateLimitBaseDelay.isNegative()) { "rateLimitBaseDelay must not be negative" }
    }

    suspend fun <T> get(
        path: String,
        query: List<Pair<String, String>> = emptyList(),
        deserializer: DeserializationStrategy<T>,
        authMode: AuthMode = AuthMode.IfAvailable,
        refreshOn401: Boolean = true,
        detectChallenge: Boolean = false,
        rateLimitRetries: Int? = null,
    ): ApiResult<T> = call(HttpMethod.Get, path, query, null, authMode, deserializer, refreshOn401, detectChallenge, rateLimitRetries)

    suspend fun <T> getPage(
        path: String,
        query: List<Pair<String, String>> = emptyList(),
        itemDeserializer: KSerializer<T>,
        authMode: AuthMode = AuthMode.IfAvailable,
        refreshOn401: Boolean = true,
        detectChallenge: Boolean = false,
        rateLimitRetries: Int? = null,
    ): ApiResult<Page<T>> = get(path, query, Page.serializer(itemDeserializer), authMode, refreshOn401, detectChallenge, rateLimitRetries)

    suspend fun <T> call(
        method: HttpMethod,
        path: String,
        query: List<Pair<String, String>> = emptyList(),
        jsonBody: JsonElement? = null,
        authMode: AuthMode = AuthMode.Required,
        deserializer: DeserializationStrategy<T>,
        refreshOn401: Boolean = true,
        detectChallenge: Boolean = false,
        rateLimitRetries: Int? = null,
    ): ApiResult<T> = when (val exchange = execute(method, path, query, jsonBody, authMode, readSuccessBody = true, refreshOn401 = refreshOn401, detectChallenge = detectChallenge, retryCap = rateLimitRetries)) {
        is ApiResult.Err -> exchange
        is ApiResult.Ok -> decode(path, exchange.value, deserializer)
    }

    suspend fun callForReply(
        method: HttpMethod,
        path: String,
        query: List<Pair<String, String>> = emptyList(),
        jsonBody: JsonElement? = null,
        authMode: AuthMode = AuthMode.Required,
        refreshOn401: Boolean = true,
    ): ApiResult<ApiReply> = when (val exchange = execute(method, path, query, jsonBody, authMode, readSuccessBody = true, refreshOn401 = refreshOn401)) {
        is ApiResult.Err -> exchange
        is ApiResult.Ok -> {
            val reply = exchange.value
            ApiResult.Ok(
                ApiReply(
                    status = reply.status.value,
                    location = reply.headers[HttpHeaders.Location]?.takeIf { it.length <= MAX_HEADER_CHARS },
                    link = reply.headers[HttpHeaders.Link]?.takeIf { it.length <= MAX_HEADER_CHARS },
                    body = reply.body,
                    bodyTooLarge = reply.bodyTooLarge,
                ),
            )
        }
    }

    suspend fun callNoContent(
        method: HttpMethod,
        path: String,
        query: List<Pair<String, String>> = emptyList(),
        jsonBody: JsonElement? = null,
        authMode: AuthMode = AuthMode.Required,
        refreshOn401: Boolean = true,
        explainRefusals: Boolean = false,
    ): ApiResult<Unit> = when (val exchange = execute(method, path, query, jsonBody, authMode, readSuccessBody = false, refreshOn401 = refreshOn401, explainRefusals = explainRefusals)) {
        is ApiResult.Err -> exchange
        is ApiResult.Ok -> ApiResult.Ok(Unit)
    }

    suspend fun <T> upload(
        path: String,
        query: List<Pair<String, String>> = emptyList(),
        part: UploadPart,
        authMode: AuthMode = AuthMode.Required,
        deserializer: DeserializationStrategy<T>,
    ): ApiResult<T> = when (val exchange = execute(HttpMethod.Post, path, query, null, authMode, readSuccessBody = true, upload = part)) {
        is ApiResult.Err -> exchange
        is ApiResult.Ok -> decode(path, exchange.value, deserializer)
    }

    private fun <T> decode(path: String, reply: Reply, deserializer: DeserializationStrategy<T>): ApiResult<T> {
        val shownPath = redactedPath(path)
        if (reply.bodyTooLarge) return ApiResult.Err(ApiError.Decoding(shownPath, "response body too large (over $MAX_BODY_BYTES bytes)"))
        if (nestsTooDeep(reply.body.orEmpty())) {
            return ApiResult.Err(ApiError.Decoding(shownPath, "response nested deeper than $MAX_JSON_DEPTH levels"))
        }
        return try {
            ApiResult.Ok(json.decodeFromString(deserializer, reply.body.orEmpty()))
        } catch (e: SerializationException) {
            ApiResult.Err(ApiError.Decoding(shownPath, describe(e, deserializer)))
        } catch (e: IllegalArgumentException) {
            ApiResult.Err(ApiError.Decoding(shownPath, describe(e, deserializer)))
        }
    }

    private fun describe(e: Exception, deserializer: DeserializationStrategy<*>): String =
        if (deserializer is PrivateContentSerializer) sanitizedDecodingError(e).message.orEmpty() else diagnostic(e)

    private fun diagnostic(e: Exception): String =
        e.message?.substringBefore("JSON input:")?.trim()?.take(MAX_DETAIL)?.takeIf { it.isNotEmpty() }
            ?: e::class.simpleName
            ?: "decoding failed"

    private suspend fun execute(
        method: HttpMethod,
        path: String,
        query: List<Pair<String, String>>,
        jsonBody: JsonElement?,
        authMode: AuthMode,
        readSuccessBody: Boolean,
        upload: UploadPart? = null,
        refreshOn401: Boolean = true,
        detectChallenge: Boolean = false,
        explainRefusals: Boolean = false,
        retryCap: Int? = null,
    ): ApiResult<Reply> {
        val retriesAllowed = minOf(maxRateLimitRetries, retryCap?.coerceAtLeast(0) ?: maxRateLimitRetries)
        val target = requestUrl(path, query)
        if (target == null) {
            logger.log("api: ${method.value} request rejected (unsafe path)")
            return ApiResult.Err(ApiError.Validation("request path rejected"))
        }
        val logPath = redactedPath(target.encodedPath)
        val mayCarryToken = authMode != AuthMode.None && target.host.lowercase() == API_HOST
        var token: String? = if (mayCarryToken) usableToken(tokenSource.accessToken(), method, logPath) else null
        if (authMode == AuthMode.Required && token == null) return ApiResult.Err(ApiError.Unauthorized)
        var refreshed = false
        var rateLimitRetries = 0

        while (true) {
            val started = TimeSource.Monotonic.markNow()
            val reply = try {
                roundTrip(method, target, jsonBody, token, readSuccessBody, upload, explainRefusals)
            } catch (e: CancellationException) {

                currentCoroutineContext().ensureActive()
                return networkFailure(method, logPath, e)
            } catch (e: Exception) {
                return networkFailure(method, logPath, e)
            }
            val status = reply.status
            logger.log("api: ${method.value} $logPath -> ${status.value} (${started.elapsedNow().inWholeMilliseconds} ms)")

            if (status == HttpStatusCode.Unauthorized && token != null) {
                if (!refreshOn401) {

                    logger.log("api: ${method.value} $logPath 401; refresh not allowed for this call")
                    return ApiResult.Err(ApiError.Unauthorized)
                }
                if (refreshed) {

                    tokenSource.refreshAfterUnauthorized(token)
                    logger.log("api: ${method.value} $logPath 401 after re-auth; giving up")
                    return ApiResult.Err(ApiError.Unauthorized)
                }
                refreshed = true
                logger.log("api: ${method.value} $logPath 401; refreshing token")
                val outcome = tokenSource.refreshAfterUnauthorized(token)
                val replacement = (outcome as? RefreshOutcome.Refreshed)?.let { usableToken(it.accessToken, method, logPath) }
                if (replacement != null) {
                    token = replacement
                    continue
                }
                if (authMode == AuthMode.IfAvailable) {


                    logger.log("api: ${method.value} $logPath 401; no replacement token, retrying anonymously")
                    token = null
                    continue
                }
                return ApiResult.Err(if (outcome is RefreshOutcome.Failed) outcome.error.toApiError() else ApiError.Unauthorized)
            }

            val retryAfter = RetryAfter.parse(reply.headers[HttpHeaders.RetryAfter], clock.now())
            if (status == HttpStatusCode.TooManyRequests) {
                val wait = retryAfter ?: (rateLimitBaseDelay * (1 shl rateLimitRetries))

                if (explainRefusals || rateLimitRetries >= retriesAllowed || wait > maxRateLimitWait) {
                    logger.log("api: ${method.value} $logPath 429; not retrying (retries=$rateLimitRetries, wait=$wait)")
                    return ApiResult.Err(ApiError.RateLimited(retryAfter), explanationOf(status, reply.body?.let { ErrorBodyParser.parse(it, json) }, explainRefusals))
                }
                rateLimitRetries++
                logger.log("api: ${method.value} $logPath 429; waiting $wait (retry $rateLimitRetries)")
                delay(wait)
                continue
            }

            if (detectChallenge && isChallenge(status, reply.body)) {
                logger.log("api: ${method.value} $logPath -> not JSON; treated as a challenge")
                return ApiResult.Err(ApiError.Challenge)
            }
            if (!status.isSuccess()) {
                val body = reply.body?.let { ErrorBodyParser.parse(it, json) }
                return ApiResult.Err(apiErrorFor(status.value, body, retryAfter), explanationOf(status, body, explainRefusals))
            }
            return ApiResult.Ok(reply)
        }
    }

    private fun LoginError.toApiError(): ApiError = when (this) {
        is LoginError.Network -> ApiError.Network(cause)
        is LoginError.RateLimited -> ApiError.RateLimited(retryAfter)
        LoginError.BotProtection -> ApiError.Challenge
        LoginError.InvalidCredentials, is LoginError.FlowChanged -> ApiError.LoginFailed(this)
    }

    private fun explanationOf(status: HttpStatusCode, body: ErrorBody?, explainRefusals: Boolean): String? =
        if (status == HttpStatusCode.Forbidden || (explainRefusals && status in EXPLAINED_STATUSES) || status.value in 500..599) (body?.detail ?: body?.title) else null

    private fun isChallenge(status: HttpStatusCode, body: String?): Boolean {
        if (!(status.isSuccess() || status == HttpStatusCode.Forbidden || status.value in 500..599)) return false
        val first = body?.firstOrNull { !it.isWhitespace() } ?: return false
        if (first == '{' || first == '[') return false

        if (status.value in 500..599) return BOT_CHECK_MARKERS.any { body.contains(it, ignoreCase = true) }
        return true
    }

    private fun nestsTooDeep(body: String): Boolean {
        var depth = 0
        var inString = false
        var escaped = false
        for (c in body) {
            if (inString) {
                if (escaped) escaped = false else if (c == '\\') escaped = true else if (c == '"') inString = false
                continue
            }
            when (c) {
                '"' -> inString = true
                '[', '{' -> if (++depth > MAX_JSON_DEPTH) return true
                ']', '}' -> if (depth > 0) depth--
            }
        }
        return false
    }

    private fun usableToken(token: String?, method: HttpMethod, logPath: String): String? {
        if (token == null) return null
        if (token.any { it.code < 0x20 || it.code == 0x7F }) {
            logger.log("api: ${method.value} $logPath token unusable")
            return null
        }
        return token
    }

    private fun networkFailure(method: HttpMethod, logPath: String, e: Exception): ApiResult.Err {
        logger.log("api: ${method.value} $logPath failed: ${e::class.simpleName}")
        return ApiResult.Err(ApiError.Network(e))
    }

    private suspend fun roundTrip(
        method: HttpMethod,
        target: Url,
        jsonBody: JsonElement?,
        token: String?,
        readSuccessBody: Boolean,
        upload: UploadPart?,
        explainRefusals: Boolean,
    ): Reply = client.prepareRequest {
        this.method = method
        url(target)
        header(HttpHeaders.UserAgent, userAgent)
        header(HttpHeaders.Accept, "application/json")
        header(HttpHeaders.AcceptLanguage, "pl-PL")
        privacySignals()
        if (token != null) header(HttpHeaders.Authorization, "Bearer $token")
        if (jsonBody != null) {
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(JsonElement.serializer(), jsonBody))
        }
        if (upload != null) {

            setBody(upload.toContent())
            timeout {
                requestTimeoutMillis = UPLOAD_TIMEOUT_MS
                socketTimeoutMillis = UPLOAD_TIMEOUT_MS
            }
        }
    }.execute { response -> readReply(response, readSuccessBody, explainRefusals) }

    private suspend fun readReply(response: HttpResponse, readSuccessBody: Boolean, explainRefusals: Boolean): Reply {
        val status = response.status
        val wanted = if (status.isSuccess()) {
            readSuccessBody
        } else {

            apiErrorFor(status.value, null, null) is ApiError.Validation || status == HttpStatusCode.Forbidden || (explainRefusals && status in EXPLAINED_STATUSES) || status.value in 500..599
        }
        var body: String? = null
        var tooLarge = false
        if (wanted) {
            val declared = response.contentLength()
            if (declared != null && declared > MAX_BODY_BYTES) {
                tooLarge = true
            } else {
                val bytes = response.bodyAsChannel().readBuffer(MAX_BODY_BYTES + 1L).readByteArray()
                if (bytes.size > MAX_BODY_BYTES) tooLarge = true else body = bytes.decodeToString()
            }
        }
        return Reply(status, response.headers, body, tooLarge)
    }

    private class Reply(
        val status: HttpStatusCode,
        val headers: Headers,
        val body: String?,
        val bodyTooLarge: Boolean,
    )

    private fun requestUrl(path: String, query: List<Pair<String, String>>): Url? {
        if (!isSafePath(path)) return null
        val url = URLBuilder(origin).apply {
            encodedPath = path
            for ((name, value) in query) parameters.append(name, value)
        }.build()
        val pinned = url.protocol == URLProtocol.HTTPS &&
            url.host.lowercase() == originHost &&
            url.port == HTTPS_PORT &&
            url.user == null && url.password == null &&
            url.encodedFragment.isEmpty()
        return url.takeIf { pinned }
    }

    private companion object {
        const val API_HOST = "api.hejto.pl"
        val BOT_CHECK_MARKERS = listOf("just a moment", "cloudflare", "challenge", "captcha", "attention required", "cf-ray")
        const val HTTPS_PORT = 443
        const val MAX_BODY_BYTES = 1_048_576
        const val MAX_DETAIL = 200

        const val MAX_JSON_DEPTH = 128

        val EXPLAINED_STATUSES = setOf(HttpStatusCode.Conflict, HttpStatusCode.TooManyRequests)
        const val MAX_HEADER_CHARS = 2_048

        const val UPLOAD_TIMEOUT_MS = 120_000L
        const val MAX_PATH_CHARS = 2_048
        const val PATH_PUNCTUATION = "-._~!\$&'()*+,;=:@/"

        fun redactedPath(path: String): String {
            val segments = path.split('/')
            val inConversation = segments.getOrNull(1) == "conversations"
            return segments.mapIndexed { i, segment ->
                when {
                    i == 0 || segment.isEmpty() -> segment
                    segments[i - 1] == "users" && i == 2 -> "{name}"
                    segments[i - 1] == "conversations" && i == 2 -> "{id}"
                    inConversation && segments[i - 1] == "messages" && i == 4 -> "{id}"
                    else -> segment
                }
            }.joinToString("/")
        }

        fun parseOrigin(raw: String): Url {
            val rule = "baseUrl must be a plain https://host URL (no credentials, port, path, query or fragment)"
            val trimmed = raw.trim()
            require(trimmed.startsWith("https://", ignoreCase = true)) { rule }


            val authority = trimmed.substring("https://".length).trimEnd('/')
            require(authority.isNotEmpty() && authority.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '.' || it == '-' }) { rule }
            val url = try {
                Url(trimmed)
            } catch (e: Exception) {

                throw IllegalArgumentException(rule)
            }
            require(
                url.protocol == URLProtocol.HTTPS &&
                    url.host.equals(authority, ignoreCase = true) &&
                    url.user == null && url.password == null &&
                    url.port == HTTPS_PORT &&
                    (url.encodedPath.isEmpty() || url.encodedPath == "/") &&
                    url.encodedQuery.isEmpty() &&
                    url.encodedFragment.isEmpty(),
            ) { rule }
            return url
        }

        fun isSafePath(path: String): Boolean {
            if (path.length > MAX_PATH_CHARS || !path.startsWith('/') || path.startsWith("//")) return false
            var i = 0
            while (i < path.length) {
                val c = path[i]
                if (c == '%') {
                    if (i + 2 > path.lastIndex || !path[i + 1].isHexDigit() || !path[i + 2].isHexDigit()) return false
                    i += 3
                    continue
                }
                if (c !in 'a'..'z' && c !in 'A'..'Z' && c !in '0'..'9' && c !in PATH_PUNCTUATION) return false
                i++
            }
            return path.split('/').none { segment ->
                val decoded = segment.replace("%2e", ".", ignoreCase = true)
                decoded == "." || decoded == ".."
            }
        }

        fun Char.isHexDigit(): Boolean = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'
    }
}

suspend inline fun <reified T> HejtoApi.getAs(
    path: String,
    query: List<Pair<String, String>> = emptyList(),
    authMode: AuthMode = AuthMode.IfAvailable,
): ApiResult<T> = get(path, query, serializer<T>(), authMode)

suspend inline fun <reified T> HejtoApi.callAs(
    method: HttpMethod,
    path: String,
    query: List<Pair<String, String>> = emptyList(),
    jsonBody: JsonElement? = null,
    authMode: AuthMode = AuthMode.Required,
): ApiResult<T> = call(method, path, query, jsonBody, authMode, serializer<T>())
