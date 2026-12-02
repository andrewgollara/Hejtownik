package pl.hejtownik.core.repo

import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import kotlinx.serialization.json.JsonElement
import pl.hejtownik.core.api.ApiHarness
import pl.hejtownik.core.api.HejtoJson
import pl.hejtownik.core.api.NoTokenSource
import pl.hejtownik.core.api.TokenSource
import pl.hejtownik.core.api.apiOver
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.testing.FakeTokenSource
import pl.hejtownik.core.testing.readFixture

internal fun loggedIn(): TokenSource = FakeTokenSource(token = "TEST_TOKEN")

internal const val BEARER = "Bearer TEST_TOKEN"

internal fun HttpRequestData.bodyText(): String = (body as TextContent).text

internal fun HttpRequestData.bodyJson(): JsonElement = HejtoJson.default.parseToJsonElement(bodyText())

internal fun MockRequestHandleScope.fixture(name: String, status: HttpStatusCode = HttpStatusCode.OK): HttpResponseData =
    respond(readFixture(name), status, jsonHeaders)

internal fun MockRequestHandleScope.created(): HttpResponseData = respond("", HttpStatusCode.Created)

internal fun MockRequestHandleScope.noContent(): HttpResponseData = respond("", HttpStatusCode.NoContent)

internal fun harnessReplaying(fixtureName: String, tokens: TokenSource = NoTokenSource): ApiHarness =
    apiOver(tokens) { fixture(fixtureName) }
