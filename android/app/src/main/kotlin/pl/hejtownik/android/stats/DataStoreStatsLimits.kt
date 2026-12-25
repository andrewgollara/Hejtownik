package pl.hejtownik.android.stats

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import pl.hejtownik.core.stats.StatsBudget
import pl.hejtownik.core.stats.StatsLimitsStore

class DataStoreStatsLimits(private val dataStore: DataStore<Preferences>) : StatsLimitsStore {

    override suspend fun load(): StatsBudget {

        val prefs = dataStore.data.first()
        if (OldTimes in prefs) dropOldTimes()
        return StatsBudget(
            blockedUntilMillis = (prefs[BlockedUntil] ?: 0L).coerceAtLeast(0),
            blockedStatus = (prefs[BlockedStatus] ?: 0).takeIf { it in 100..599 } ?: 0,
            strikes = (prefs[Strikes] ?: 0).coerceIn(0, MAX_STRIKES),
        )
    }

    private suspend fun dropOldTimes() {
        try {
            dataStore.edit { it.remove(OldTimes) }
        } catch (e: IOException) {

        }
    }

    override suspend fun save(budget: StatsBudget) {
        try {
            dataStore.edit {
                it.remove(OldTimes)
                it[BlockedUntil] = budget.blockedUntilMillis
                it[BlockedStatus] = budget.blockedStatus
                it[Strikes] = budget.strikes
            }
        } catch (e: IOException) {

        }
    }

    companion object {
        internal const val FILE = "hejtownik_stats_limits"

        private const val MAX_STRIKES = 20

        private val OldTimes = stringPreferencesKey("times")
        private val BlockedUntil = longPreferencesKey("blocked_until")
        private val BlockedStatus = intPreferencesKey("blocked_status")
        private val Strikes = intPreferencesKey("strikes")

        fun open(context: Context, scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)): DataStoreStatsLimits {
            val appContext = context.applicationContext
            return DataStoreStatsLimits(
                PreferenceDataStoreFactory.create(corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }, scope = scope) { appContext.preferencesDataStoreFile(FILE) },
            )
        }
    }
}
