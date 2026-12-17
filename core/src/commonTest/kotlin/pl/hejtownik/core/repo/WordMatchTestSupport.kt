@file:OptIn(ExperimentalTime::class)

package pl.hejtownik.core.repo

import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpStatusCode
import pl.hejtownik.core.api.ApiHarness
import pl.hejtownik.core.api.apiOver
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.words.Corpus
import kotlin.random.Random
import kotlin.time.ExperimentalTime

internal class VirtualTime(var millis: Long = 1_790_751_775_000L) {
    val pauses = ArrayList<Long>()
    val now: () -> Long = { millis }
    val pause: suspend (Long) -> Unit = { pauses += it; millis += it }
}

internal fun envelope(page: Int, pages: Int, items: List<String>) =
    """{"page":$page,"limit":50,"pages":$pages,"total":${items.size},"_embedded":{"items":[${items.joinToString(",")}]}}"""

internal fun postJson(
    slug: String,
    author: String,
    rank: String? = "Specjalista",
    text: String = "tekst",
    tags: List<String> = emptyList(),
    status: String? = "active",
    nsfw: Boolean = false,
    created: String = "2026-01-01T10:00:00+00:00",
) = """{"slug":"$slug","uuid":"u-$slug","title":"Tytul $slug","content_plain":"$text","author":${userJson(author, rank, status)},""" +
    """"tags":[${tags.joinToString(",") { """{"name":"$it"}""" }}],"nsfw":$nsfw,"created_at":"$created"}"""

internal fun userJson(name: String, rank: String? = "Specjalista", status: String? = "active") =
    """{"username":"$name"${rank?.let { ""","current_rank":"$it"""" }.orEmpty()}${status?.let { ""","status":"$it"""" }.orEmpty()}}"""

internal fun commentJson(id: String, author: String, rank: String? = "Specjalista", text: String = "tekst") =
    """{"uuid":"$id","content_plain":"$text","author":${userJson(author, rank)},"created_at":"2026-01-01T10:00:00+00:00"}"""

internal fun MockRequestHandleScope.json(body: String): HttpResponseData = respond(body, HttpStatusCode.OK, jsonHeaders)

internal fun HttpRequestData.page(): Int = url.parameters["page"]?.toInt() ?: 1

internal fun HttpRequestData.describe(): String = url.encodedPath + "?" + url.encodedQuery

internal fun sportText(seed: Int, words: Int = 80) = Corpus.text(Random(seed), Corpus.sport, words)

internal class Wired(val harness: ApiHarness, val time: VirtualTime, val limits: MemoryLimitsStore, val repo: HejtoWordMatchRepository) {
    val requests get() = harness.requests
}

internal fun wired(
    limits: MemoryLimitsStore = MemoryLimitsStore(),
    time: VirtualTime = VirtualTime(),
    handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
): Wired {
    val harness = apiOver(tokenSource = pl.hejtownik.core.testing.FakeTokenSource(token = "test-token")) { handler(it) }
    return Wired(harness, time, limits, HejtoWordMatchRepository(harness.api, limits, time.now, Random(5), time.pause))
}
