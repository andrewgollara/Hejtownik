package pl.hejtownik.core.repo

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.RefreshOutcome
import pl.hejtownik.core.api.apiOver
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.model.AccountFlag
import pl.hejtownik.core.model.AccountSettings
import pl.hejtownik.core.model.DefaultPostType
import pl.hejtownik.core.model.DefaultSort
import pl.hejtownik.core.testing.FakeTokenSource
import pl.hejtownik.core.testing.readFixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

class AccountSettingsRepositoryTest {

    private val flipped = readFixture("account_settings_every_flag_flipped.json")

    @Test
    fun settingsReadsTheAccountSettingsWithTheBearer() = runTest {
        val h = apiOver(loggedIn()) { respond(flipped, HttpStatusCode.OK, jsonHeaders) }

        val result = HejtoAccountSettingsRepository(h.api).settings()

        val settings = assertIs<ApiResult.Ok<AccountSettings>>(result).value
        assertEquals(true, settings.showNsfw)
        assertEquals(DefaultSort.Top7d, settings.defaultSort)
        val request = h.requests.single()
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("/account/settings", request.url.encodedPath)
        assertEquals(BEARER, request.headers[HttpHeaders.Authorization])
    }

    @Test
    fun settingsAnsweredWithAnEmptyArrayIsTheDefaults() = runTest {
        val h = apiOver(loggedIn()) { respond("[]", HttpStatusCode.OK, jsonHeaders) }
        assertEquals(ApiResult.Ok(AccountSettings()), (HejtoAccountSettingsRepository(h.api).settings() as ApiResult.Ok).let { ApiResult.Ok(it.value.copy(sentKeys = null)) })
    }

    @Test
    fun settingsWithAnUnknownSortStillDecodes() = runTest {
        val h = apiOver(loggedIn()) { respond("""{"default_sort":"hot-1000","theme":"sepia","default_post_type":"video","show_nsfw":true}""", HttpStatusCode.OK, jsonHeaders) }
        val settings = assertIs<ApiResult.Ok<AccountSettings>>(HejtoAccountSettingsRepository(h.api).settings()).value
        assertEquals(DefaultSort.Unknown, settings.defaultSort)
        assertEquals(true, settings.showNsfw)
    }

    @Test
    fun settingsWithoutALoginIsUnauthorizedAndSendsNothing() = runTest {
        val h = apiOver(FakeTokenSource(token = null)) { respond(flipped, HttpStatusCode.OK, jsonHeaders) }
        assertEquals(ApiResult.Err(ApiError.Unauthorized), HejtoAccountSettingsRepository(h.api).settings())
        assertEquals(0, h.requests.size)
    }

    @Test
    fun settingsWithARejectedTokenIsUnauthorizedAfterOneRefresh() = runTest {
        val h = apiOver(FakeTokenSource("T", RefreshOutcome.LoggedOut)) { respond("", HttpStatusCode.Unauthorized) }
        assertEquals(ApiResult.Err(ApiError.Unauthorized), HejtoAccountSettingsRepository(h.api).settings())
    }

    @Test
    fun settingsThatIsNotJsonIsADecodingErrorNeverAThrow() = runTest {
        val h = apiOver(loggedIn()) { respond("<html>maintenance</html>", HttpStatusCode.OK, jsonHeaders) }
        val error = assertIs<ApiResult.Err>(HejtoAccountSettingsRepository(h.api).settings()).error
        val decoding = assertIs<ApiError.Decoding>(error)
        assertEquals("/account/settings", decoding.path)
    }

    @Test
    fun serverErrorsOfTheReadAreTypedErrors() = runTest {
        val statuses = mapOf(
            HttpStatusCode.InternalServerError to ApiError.Server(500),
            HttpStatusCode.Forbidden to ApiError.Forbidden,
            HttpStatusCode.NotFound to ApiError.NotFound,
        )
        for ((status, expected) in statuses) {
            val h = apiOver(loggedIn()) { respond("", status) }
            assertEquals(ApiResult.Err(expected), HejtoAccountSettingsRepository(h.api).settings(), status.toString())
        }
    }

    @Test
    fun aFlagChangeSendsAPatchWithThatOneKeyAndNothingElse() = runTest {
        for (flag in AccountFlag.entries) {
            for (value in listOf(true, false)) {
                val h = apiOver(loggedIn()) { noContent() }

                val result = HejtoAccountSettingsRepository(h.api).update(AccountSettingsChange.flag(flag, value))

                assertEquals(ApiResult.Ok(Unit), result, "${flag.name}=$value")
                val request = h.requests.single()
                assertEquals(HttpMethod.Patch, request.method, flag.name)
                assertEquals("/account/settings", request.url.encodedPath)
                assertEquals(BEARER, request.headers[HttpHeaders.Authorization])
                assertEquals(JsonObject(mapOf(flag.wire to JsonPrimitive(value))), request.bodyJson(), "${flag.name}=$value sends exactly its own key")
            }
        }
    }

    @Test
    fun aSortChangeSendsOnlyDefaultSortWithTheWireNameOfThePatchSchema() = runTest {
        for (sort in DefaultSort.entries - DefaultSort.Unknown) {
            val h = apiOver(loggedIn()) { noContent() }
            HejtoAccountSettingsRepository(h.api).update(AccountSettingsChange.defaultSort(sort))
            assertEquals(JsonObject(mapOf("default_sort" to JsonPrimitive(sort.wire))), h.requests.single().bodyJson(), sort.name)
        }
    }

    @Test
    fun aPostTypeChangeSendsOnlyDefaultPostType() = runTest {
        for (type in DefaultPostType.entries - DefaultPostType.Unknown) {
            val h = apiOver(loggedIn()) { noContent() }
            HejtoAccountSettingsRepository(h.api).update(AccountSettingsChange.defaultPostType(type))
            assertEquals(JsonObject(mapOf("default_post_type" to JsonPrimitive(type.wire))), h.requests.single().bodyJson(), type.name)
        }
    }

    @Test
    fun theUnknownPlaceholdersCanNeverBeSent() {
        assertFailsWith<IllegalArgumentException> { AccountSettingsChange.defaultSort(DefaultSort.Unknown) }
        assertFailsWith<IllegalArgumentException> { AccountSettingsChange.defaultPostType(DefaultPostType.Unknown) }
    }

    @Test
    fun anUpdateWithoutALoginIsUnauthorizedAndSendsNothing() = runTest {
        val h = apiOver(FakeTokenSource(token = null)) { noContent() }
        val result = HejtoAccountSettingsRepository(h.api).update(AccountSettingsChange.flag(AccountFlag.ShowNsfw, true))
        assertEquals(ApiResult.Err(ApiError.Unauthorized), result)
        assertEquals(0, h.requests.size)
    }

    @Test
    fun theFailuresOfAnUpdateAreTypedErrors() = runTest {
        val statuses = mapOf(
            HttpStatusCode.TooManyRequests to ApiError.RateLimited(null),
            HttpStatusCode.Forbidden to ApiError.Forbidden,
            HttpStatusCode.BadGateway to ApiError.Server(502),
        )
        for ((status, expected) in statuses) {

            val h = apiOver(loggedIn()) {
                respond("", status, headersOf(HttpHeaders.RetryAfter, "3600"))
            }
            val error = assertIs<ApiResult.Err>(HejtoAccountSettingsRepository(h.api).update(AccountSettingsChange.flag(AccountFlag.BlurNsfw, false))).error
            assertEquals(expected::class, error::class, status.toString())
        }
    }

    @Test
    fun anUpdateTheServerRefusesAsInvalidIsAValidationError() = runTest {
        val h = apiOver(loggedIn()) { respond("""{"detail":"nope"}""", HttpStatusCode.UnprocessableEntity, jsonHeaders) }
        val error = assertIs<ApiResult.Err>(HejtoAccountSettingsRepository(h.api).update(AccountSettingsChange.defaultSort(DefaultSort.Random))).error
        assertIs<ApiError.Validation>(error)
    }
}
