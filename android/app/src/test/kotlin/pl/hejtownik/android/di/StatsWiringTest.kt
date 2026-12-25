package pl.hejtownik.android.di

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.Koin
import org.koin.dsl.koinApplication
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.route.FakeRoutePolicy
import pl.hejtownik.android.stats.DataStoreStatsLimits
import pl.hejtownik.android.stats.DataStoreStatsPairing
import pl.hejtownik.android.stats.HejtoStatsGate
import pl.hejtownik.android.stats.StatsPairingStore
import pl.hejtownik.core.auth.SecretStore
import pl.hejtownik.core.repo.LimitsStore
import pl.hejtownik.core.repo.RequestBudget
import pl.hejtownik.core.route.RouteBlock
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RouteState
import pl.hejtownik.core.stats.HejtoStatsClient
import pl.hejtownik.core.stats.HejtoStatsRepository
import pl.hejtownik.core.stats.StatsError
import pl.hejtownik.core.stats.StatsLimitsStore
import pl.hejtownik.core.stats.StatsResult
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class StatsWiringTest {

    private class FakeSecretStore : SecretStore {
        override suspend fun read(key: String): String? = null
        override suspend fun write(key: String, value: String) = Unit
        override suspend fun remove(key: String) = Unit
    }

    private fun startKoin(): Koin = koinApplication {
        androidContext(ApplicationProvider.getApplicationContext<Application>())
        modules(
            hejtownikModules(
                secretStore = FakeSecretStore(),
                route = FakeRoutePolicy(mode = RouteMode.Tor, state = RouteState.Blocked(RouteBlock.Starting(null))),
                userAgent = "Hejtownik/test (JVM)",
            ),
        )
    }.koin

    @Test
    fun theGraphHasTheRealClientTheFilesAndAnOffGate() {
        val koin = startKoin()
        try {
            assertIs<HejtoStatsClient>(koin.get<HejtoStatsRepository>())
            assertSame(koin.get<HejtoStatsRepository>(), koin.get<HejtoStatsRepository>())
            assertIs<DataStoreStatsLimits>(koin.get<StatsLimitsStore>())
            assertIs<DataStoreStatsPairing>(koin.get<StatsPairingStore>())
            assertFalse(koin.get<HejtoStatsGate>().enabled.value, "off by default")
        } finally {
            koin.close()
        }
    }

    @Test
    fun aRunningTinderCooldownHoldsTheStatsRequestsOff() {
        val koin = startKoin()
        try {
            runBlocking {
                koin.get<LimitsStore>().save(RequestBudget(cooldownUntilMillis = System.currentTimeMillis() + 3_600_000L))
                val answer = koin.get<HejtoStatsRepository>().user("kasia")
                assertIs<StatsError.HeldOff>(assertIs<StatsResult.Err>(answer).error)
            }
        } finally {
            koin.close()
        }
    }
}
