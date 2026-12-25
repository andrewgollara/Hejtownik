package pl.hejtownik.core.stats

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.koin.core.error.NoDefinitionFoundException
import org.koin.dsl.koinApplication
import pl.hejtownik.core.CoreLogger
import pl.hejtownik.core.api.TEST_UA
import pl.hejtownik.core.di.coreModuleOver
import pl.hejtownik.core.di.hejtoStatsModule
import pl.hejtownik.core.testing.readFixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertSame

class HejtoStatsModuleTest {

    private fun engine() = MockEngine {
        respond(readFixture("hejtostats_latest_achievements.html"), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/html"))
    }

    @Test
    fun theRepositoryRidesTheOneRoutedHttpClientOfCoreWithTheAppsUserAgent() = runTest {
        val engine = engine()
        val koin = koinApplication {
            modules(coreModuleOver("core-ua/1", CoreLogger.None) { engine }, hejtoStatsModule("stats-ua/1", limits = MemoryStatsLimitsStore()))
        }.koin
        val repository = koin.get<HejtoStatsRepository>()
        assertSame(repository, koin.get<HejtoStatsRepository>())
        assertIs<StatsResult.Ok<List<LatestAchievement>>>(repository.latestAchievements())
        assertEquals("stats-ua/1", engine.requestHistory.single().headers[HttpHeaders.UserAgent])
        koin.get<HttpClient>().close()
        koin.close()
    }

    @Test
    fun theModuleBindsNoHttpClientOfItsOwn() {
        val koin = koinApplication { modules(hejtoStatsModule(TEST_UA, limits = MemoryStatsLimitsStore())) }.koin
        assertFailsWith<NoDefinitionFoundException> { koin.get<HttpClient>() }
        koin.close()
    }

    @Test
    fun theAppCanPassItsOwnLimitsStoreAndCooldownGate() = runTest {
        val engine = engine()
        val store = MemoryStatsLimitsStore()
        val koin = koinApplication {
            modules(coreModuleOver(TEST_UA, CoreLogger.None) { engine }, hejtoStatsModule(TEST_UA, limits = store, holdOff = { Long.MAX_VALUE }))
        }.koin
        val result = koin.get<HejtoStatsRepository>().latestAchievements()
        assertIs<StatsError.HeldOff>((result as StatsResult.Err).error)
        assertEquals(emptyList(), engine.requestHistory)
        koin.get<HttpClient>().close()
        koin.close()
    }
}
