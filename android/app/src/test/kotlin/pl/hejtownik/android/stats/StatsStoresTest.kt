package pl.hejtownik.android.stats

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import pl.hejtownik.android.tinder.InMemoryPreferences
import pl.hejtownik.core.repo.LimitsStore
import pl.hejtownik.core.repo.MemoryLimitsStore
import pl.hejtownik.core.repo.RequestBudget
import pl.hejtownik.core.stats.StatsBudget
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StatsStoresTest {



    @Test
    fun theBackoffSurvivesARestart() = runTest {
        val disk = InMemoryPreferences()
        val budget = StatsBudget(blockedUntilMillis = 99L, blockedStatus = 429, strikes = 2)
        DataStoreStatsLimits(disk).save(budget)
        assertEquals(budget, DataStoreStatsLimits(disk).load())
    }

    @Test
    fun anEmptyOrDamagedFileReadsAsNoBackoffAndNothingNegative() = runTest {
        val disk = InMemoryPreferences()
        assertEquals(StatsBudget(), DataStoreStatsLimits(disk).load())
        disk.edit {
            it[longPreferencesKey("blocked_until")] = -4L
            it[intPreferencesKey("blocked_status")] = 99999
            it[intPreferencesKey("strikes")] = -3
        }
        assertEquals(StatsBudget(blockedUntilMillis = 0, blockedStatus = 0, strikes = 0), DataStoreStatsLimits(disk).load())
    }

    @Test
    fun theRequestTimesOfTheOldHourlyCapAreIgnoredAndDroppedAtTheFirstRead() = runTest {
        val disk = InMemoryPreferences()
        disk.edit {
            it[stringPreferencesKey("times")] = "5,9,12"
            it[longPreferencesKey("blocked_until")] = 77L
            it[intPreferencesKey("blocked_status")] = 503
        }
        assertEquals(StatsBudget(blockedUntilMillis = 77L, blockedStatus = 503), DataStoreStatsLimits(disk).load())
        assertNull(disk.data.first()[stringPreferencesKey("times")], "the old key is gone from the file")
    }



    @Test
    fun thePairingSurvivesARestartAndAClearEmptiesTheFile() = runTest {
        val disk = InMemoryPreferences()
        val first = DataStoreStatsPairing.open(disk)
        first.commit { StatsPairingState("kasia", StatsConsent.CURRENT_VERSION) }
        assertEquals(StatsPairingState("kasia", StatsConsent.CURRENT_VERSION), DataStoreStatsPairing.open(disk).state.value)
        first.commit { StatsPairingState() }
        assertEquals(StatsPairingState(), DataStoreStatsPairing.open(disk).state.value)
    }

    @Test
    fun aDamagedPairingFileReadsAsNotPaired() = runTest {
        val disk = InMemoryPreferences()
        disk.edit {
            it[stringPreferencesKey("account")] = "not a name!!"
            it[intPreferencesKey("consent")] = 1
        }
        assertEquals(StatsPairingState(), DataStoreStatsPairing.open(disk).state.value)
        disk.edit {
            it[stringPreferencesKey("account")] = "kasia"
            it[intPreferencesKey("consent")] = -5
        }
        assertEquals(StatsPairingState(), DataStoreStatsPairing.open(disk).state.value)
    }



    @Test
    fun noTinderCooldownMeansNoHoldOff() = runTest {
        assertNull(tinderHoldOff(MemoryLimitsStore()) { 1_000L }())
    }

    @Test
    fun aRunningTinderCooldownOrBackoffHoldsTheStatsRequestsOffUntilTheLaterOne() = runTest {
        val store: LimitsStore = MemoryLimitsStore(RequestBudget(cooldownUntilMillis = 5_000L, backoffUntilMillis = 8_000L))
        assertEquals(8_000L, tinderHoldOff(store) { 1_000L }())
        assertEquals(8_000L, tinderHoldOff(store) { 5_000L }(), "the backoff still runs when the cooldown is over")
        assertNull(tinderHoldOff(store) { 8_000L }(), "both over")
        val cooldownOnly: LimitsStore = MemoryLimitsStore(RequestBudget(cooldownUntilMillis = 5_000L))
        assertEquals(5_000L, tinderHoldOff(cooldownOnly) { 1_000L }())
    }

    @Test
    fun aBrokenDeckFileHoldsNothingOffAndDoesNotThrow() = runTest {
        val broken = object : LimitsStore {
            override suspend fun load(): RequestBudget = throw IllegalStateException("corrupt")
            override suspend fun save(budget: RequestBudget) = Unit
        }
        assertNull(tinderHoldOff(broken) { 1_000L }())
    }
}
