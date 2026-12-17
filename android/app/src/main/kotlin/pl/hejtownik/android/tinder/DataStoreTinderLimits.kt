package pl.hejtownik.android.tinder

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import pl.hejtownik.core.repo.LimitsStore
import pl.hejtownik.core.repo.RequestBudget
import pl.hejtownik.core.repo.StopReason

class DataStoreTinderLimits(private val dataStore: DataStore<Preferences>) : LimitsStore {

    override suspend fun load(): RequestBudget {
        val prefs = try {
            dataStore.data.first()
        } catch (e: IOException) {
            return RequestBudget()
        }
        return RequestBudget(
            day = (prefs[Day] ?: 0L).coerceAtLeast(0),
            count = (prefs[Count] ?: 0).coerceAtLeast(0),
            cooldownUntilMillis = (prefs[Cooldown] ?: 0L).coerceAtLeast(0),
            strikesToday = (prefs[Strikes] ?: 0).coerceAtLeast(0),
            lastHarvestMillis = (prefs[LastHarvest] ?: 0L).coerceAtLeast(0),
            cooldownReason = prefs[Reason]?.let { name -> StopReason.entries.firstOrNull { it.name == name } },
            backoffUntilMillis = (prefs[Backoff] ?: 0L).coerceAtLeast(0),
        )
    }

    override suspend fun save(budget: RequestBudget) {
        try {
            dataStore.edit {
                it[Day] = budget.day
                it[Count] = budget.count
                it[Cooldown] = budget.cooldownUntilMillis
                it[Strikes] = budget.strikesToday
                it[LastHarvest] = budget.lastHarvestMillis
                it[Backoff] = budget.backoffUntilMillis
                val reason = budget.cooldownReason
                if (reason != null) it[Reason] = reason.name else it.remove(Reason)
            }
        } catch (e: IOException) {

        }
    }

    companion object {
        internal const val FILE = "hejtownik_tinder_limits"
        private val Day = longPreferencesKey("day")
        private val Count = intPreferencesKey("count")
        private val Cooldown = longPreferencesKey("cooldown_until")
        private val Strikes = intPreferencesKey("strikes")
        private val LastHarvest = longPreferencesKey("last_harvest")
        private val Reason = stringPreferencesKey("cooldown_reason")
        private val Backoff = longPreferencesKey("backoff_until")

        fun open(context: Context, scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)): DataStoreTinderLimits {
            val appContext = context.applicationContext
            return DataStoreTinderLimits(DataStoreTinderStore.tinderDataStore(scope) { appContext.preferencesDataStoreFile(FILE) })
        }
    }
}
