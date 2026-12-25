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
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import pl.hejtownik.android.nav.cleanUsernameOrNull

class DataStoreStatsPairing private constructor(
    private val dataStore: DataStore<Preferences>,
    initial: StatsPairingState,
) : StatsPairingStore {

    private val flow = MutableStateFlow(initial)
    override val state: StateFlow<StatsPairingState> = flow.asStateFlow()

    override suspend fun commit(transform: (StatsPairingState) -> StatsPairingState) {
        flow.update(transform)
        val now = flow.value
        try {
            dataStore.edit { prefs ->
                prefs.clear()
                if (now != StatsPairingState()) {
                    now.account?.let { prefs[Account] = it }
                    prefs[Consent] = now.consentVersion
                }
            }
        } catch (e: IOException) {

        }
    }

    companion object {
        internal const val FILE = "hejtownik_stats"
        private val Account = stringPreferencesKey("account")
        private val Consent = intPreferencesKey("consent")

        fun open(context: Context, scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)): DataStoreStatsPairing {
            val appContext = context.applicationContext
            return open(PreferenceDataStoreFactory.create(corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }, scope = scope) { appContext.preferencesDataStoreFile(FILE) })
        }

        fun open(dataStore: DataStore<Preferences>): DataStoreStatsPairing {
            val initial = try {
                runBlocking { dataStore.data.first().read() }
            } catch (e: IOException) {
                StatsPairingState()
            }
            return DataStoreStatsPairing(dataStore, initial)
        }

        private fun Preferences.read(): StatsPairingState {
            val name = this[Account]?.let { raw -> cleanUsernameOrNull(raw)?.takeIf { it == raw } } ?: return StatsPairingState()
            val consent = this[Consent] ?: return StatsPairingState()
            return if (consent > 0) StatsPairingState(name, consent) else StatsPairingState()
        }
    }
}
