package pl.hejtownik.android.ui

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import pl.hejtownik.android.R
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.feed.toFeedError
import pl.hejtownik.android.interact.FailureReason
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.interact.WriteKind
import pl.hejtownik.android.newpost.PublishError
import pl.hejtownik.android.route.viaProxy
import pl.hejtownik.android.ui.feed.messageRes
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.HejtoApi
import pl.hejtownik.core.api.NoTokenSource
import pl.hejtownik.core.api.createHejtoHttpClient
import pl.hejtownik.core.route.RouteMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class RouteRefusedTextsTest {

    private val names: Map<Int, String> = R.string::class.java.fields.associate { it.getInt(null) to it.name }

    private val strings = StringSource { id, args ->
        val name = names.getValue(id)
        if (args.isEmpty()) name else "$name(${args.joinToString(", ")})"
    }

    private suspend fun errorOf(status: HttpStatusCode, body: String, contentType: String): ApiError {
        val engine = MockEngine { respond(body, status, headersOf(HttpHeaders.ContentType, contentType)) }
        val api = HejtoApi(createHejtoHttpClient(engine), NoTokenSource, "Hejtownik/test")
        return assertIs<ApiResult.Err>(api.get("/posts", deserializer = JsonObject.serializer(), detectChallenge = true)).error
    }

    @Test
    fun onlyTorAndTheProxyCountAsAProxiedRoute() {
        assertEquals(listOf(RouteMode.Tor, RouteMode.Proxy), RouteMode.entries.filter { it.viaProxy })
    }

    @Test
    fun aJson403KeepsTheAccountWordsWithoutAProxyAndSaysTheServerRefusedWithOne() = runTest {
        val kind = errorOf(HttpStatusCode.Forbidden, """{"message":"Brak dostępu"}""", "application/json").toFeedError()
        assertEquals(FeedError.Forbidden, kind)
        assertEquals("feed_error_forbidden", names.getValue(kind.messageRes(viaProxy = false)))
        assertEquals("route_refused_feed", names.getValue(kind.messageRes(viaProxy = true)))
    }

    @Test
    fun aBotCheckPageIsAChallengeWhichBehindAProxyIsAlsoARefusal() = runTest {
        val kind = errorOf(HttpStatusCode.Forbidden, "<html>Just a moment</html>", "text/html").toFeedError()
        assertEquals(FeedError.Challenge, kind)
        assertEquals("feed_error_server", names.getValue(kind.messageRes(viaProxy = false)))
        assertEquals("route_refused_feed", names.getValue(kind.messageRes(viaProxy = true)))
    }

    @Test
    fun otherFailuresAreNotRewordedByTheRoute() {
        for (kind in FeedError.entries.filter { it != FeedError.Forbidden && it != FeedError.Challenge }) {
            assertEquals(kind.messageRes(viaProxy = false), kind.messageRes(viaProxy = true), "$kind")
        }
    }

    @Test
    fun aRefusedPublishSaysTheConnectionWasRefusedOnlyBehindAProxy() {
        val failed = PublishError.Failed(FailureReason.Forbidden)
        assertEquals("compose_error_forbidden", failed.render(strings))
        assertEquals("route_refused_publish", failed.render(strings, viaProxy = true))
        assertEquals("route_refused_publish", failed.render(strings, editing = true, viaProxy = true))
        assertEquals("compose_error_server", PublishError.Failed(FailureReason.Server).render(strings, viaProxy = true))
    }

    @Test
    fun aRefusedWriteSnackbarNamesTheRouteOnlyBehindAProxy() {
        val refused = SnackbarText.WriteFailed(WriteKind.Like, FailureReason.Forbidden, "a")
        assertEquals("snackbar_failed_with_reason(snackbar_failed_like, snackbar_reason_forbidden)", refused.render(strings))
        assertEquals("snackbar_failed_with_reason(snackbar_failed_like, route_refused_reason)", refused.render(strings, viaProxy = true))
    }

    @Test
    fun aKnownFollowBlockKeepsItsOwnWordsBehindAProxy() {
        val follow = SnackbarText.WriteFailed(WriteKind.FollowUser, FailureReason.Forbidden, "a")
        assertEquals("snackbar_failed_with_reason(snackbar_failed_follow_user, snackbar_reason_user_forbidden)", follow.render(strings, viaProxy = true))
    }

    @Test
    fun theWordsAreInTheResources() {
        val text = java.io.File(checkNotNull(System.getProperty("user.dir")), "src/main/res/values/strings_route_refused.xml").readText()
        for (name in listOf("route_refused_feed", "route_refused_publish", "route_refused_reason", "route_refused_action")) assertTrue("name=\"$name\"" in text, name)
        assertTrue("Tora" in text && "proxy" in text)
    }
}
