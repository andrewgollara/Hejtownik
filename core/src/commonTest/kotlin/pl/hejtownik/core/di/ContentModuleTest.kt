package pl.hejtownik.core.di

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.koin.core.error.NoDefinitionFoundException
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import pl.hejtownik.core.CoreLogger
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.HejtoApi
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.api.TEST_UA
import pl.hejtownik.core.api.apiOver
import pl.hejtownik.core.api.jsonHeaders
import pl.hejtownik.core.auth.InMemorySecretStore
import pl.hejtownik.core.auth.Session
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionStore
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.repo.AccountImagesRepository
import pl.hejtownik.core.repo.AccountSettingsRepository
import pl.hejtownik.core.repo.CommunityRepository
import pl.hejtownik.core.repo.ConversationRepository
import pl.hejtownik.core.repo.FeedQuery
import pl.hejtownik.core.repo.NotificationRepository
import pl.hejtownik.core.repo.PostRepository
import pl.hejtownik.core.repo.TagRepository
import pl.hejtownik.core.repo.UserRepository
import pl.hejtownik.core.testing.readFixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame

class ContentModuleTest {

    private fun app(secrets: InMemorySecretStore = InMemorySecretStore(), engine: MockEngine) = koinApplication {
        modules(coreModuleOver(TEST_UA, CoreLogger.None) { engine }, authModule(secrets, TEST_UA), contentModule())
    }

    private val replay = { MockEngine { respond(readFixture("posts_page1_limit3.json"), HttpStatusCode.OK, jsonHeaders) } }

    @Test
    fun theSixRepositoriesResolveAsSingletonsWhenCoreAndAuthAreLoaded() {
        val koin = app(engine = replay()).koin

        assertSame(koin.get<PostRepository>(), koin.get<PostRepository>())
        assertSame(koin.get<UserRepository>(), koin.get<UserRepository>())
        assertSame(koin.get<TagRepository>(), koin.get<TagRepository>())
        assertSame(koin.get<CommunityRepository>(), koin.get<CommunityRepository>())
        assertSame(koin.get<NotificationRepository>(), koin.get<NotificationRepository>())
        assertSame(koin.get<AccountSettingsRepository>(), koin.get<AccountSettingsRepository>())
        assertSame(koin.get<AccountImagesRepository>(), koin.get<AccountImagesRepository>())
        assertSame(koin.get<ConversationRepository>(), koin.get<ConversationRepository>())
        koin.get<HttpClient>().close()
        koin.close()
    }

    @Test
    fun theRepositoriesNeedOnlyAHejtoApiAndBindNothingElseOfTheirOwn() {

        val api = apiOver { respond("{}", HttpStatusCode.OK, jsonHeaders) }.api
        val koin = koinApplication {
            modules(module { single<HejtoApi> { api } }, contentModule())
        }.koin
        assertIs<PostRepository>(koin.get<PostRepository>())
        assertIs<UserRepository>(koin.get<UserRepository>())
        assertIs<TagRepository>(koin.get<TagRepository>())
        assertIs<NotificationRepository>(koin.get<NotificationRepository>())
        assertIs<AccountSettingsRepository>(koin.get<AccountSettingsRepository>())
        assertIs<AccountImagesRepository>(koin.get<AccountImagesRepository>())
        assertIs<ConversationRepository>(koin.get<ConversationRepository>())


        assertFailsWith<NoDefinitionFoundException> { koin.get<HttpClient>() }
        assertFailsWith<NoDefinitionFoundException> { koin.get<Json>() }
        koin.close()
    }

    @Test
    fun withoutAnApiTheRepositoriesCannotBeResolved() {
        val koin = koinApplication { modules(contentModule()) }.koin
        assertFailsWith<Exception> { koin.get<PostRepository>() }
        koin.close()
    }

    @Test
    fun theOrderOfTheModulesDoesNotMatter() {
        for (reversed in listOf(false, true)) {
            val modules = listOf(coreModuleOver(TEST_UA, CoreLogger.None) { replay() }, authModule(InMemorySecretStore(), TEST_UA), contentModule())
            val koin = koinApplication { modules(if (reversed) modules.reversed() else modules) }.koin
            assertIs<PostRepository>(koin.get<PostRepository>())
            assertIs<NotificationRepository>(koin.get<NotificationRepository>())
            koin.get<HttpClient>().close()
            koin.close()
        }
    }

    @Test
    fun aRepositoryFromTheContainerReadsTheFeedThroughTheCoreApiAsAGuest() = runTest {
        val engine = replay()
        val koin = app(engine = engine).koin
        koin.get<SessionManager>().restore()

        val result = koin.get<PostRepository>().feed(FeedQuery())

        assertEquals(3, assertIs<ApiResult.Ok<Page<Post>>>(result).value.items.size)
        val request = engine.requestHistory.single()
        assertEquals("api.hejto.pl", request.url.host)
        assertEquals("/posts", request.url.encodedPath)
        assertEquals(TEST_UA, request.headers[HttpHeaders.UserAgent])
        assertNull(request.headers[HttpHeaders.Authorization])
        koin.get<HttpClient>().close()
        koin.close()
    }

    @Test
    fun aRepositoryFromTheContainerSendsTheLoggedInUsersBearer() = runTest {
        val secrets = InMemorySecretStore()
        SessionStore(secrets).saveSession(Session(accessToken = "FAKE_TOKEN", expiresAtEpochMillis = 4_000_000_000_000L, username = "kasia"))
        val engine = replay()
        val koin = app(secrets, engine).koin
        koin.get<SessionManager>().restore()

        koin.get<PostRepository>().feed(FeedQuery())

        assertEquals("Bearer FAKE_TOKEN", engine.requestHistory.single().headers[HttpHeaders.Authorization])
        koin.get<HttpClient>().close()
        koin.close()
    }
}
