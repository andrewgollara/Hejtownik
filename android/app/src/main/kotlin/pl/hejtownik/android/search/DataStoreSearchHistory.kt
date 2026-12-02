package pl.hejtownik.android.search

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import pl.hejtownik.android.settings.settingsDataStore

class DataStoreSearchHistory private constructor(
    private val dataStore: DataStore<Preferences>,
    scope: CoroutineScope,
    initial: List<String>,
) : SearchHistoryStore {

    private val state = MutableStateFlow(initial)
    override val recent: StateFlow<List<String>> = state.asStateFlow()

    @Volatile
    internal var failedSaves: Int = 0
        private set

    private val unsaved = Channel<List<String>>(Channel.CONFLATED)

    init {
        scope.launch {
            for (list in unsaved) {
                try {
                    dataStore.edit { it[Key] = RecentSearches.encode(list) }
                } catch (e: IOException) {
                    failedSaves++
                }
            }
        }
    }

    override fun remember(query: String) = change { RecentSearches.remember(it, query) }

    override fun forget(query: String) = change { RecentSearches.forget(it, query) }

    override fun clear() = change { emptyList() }

    private fun change(transform: (List<String>) -> List<String>) {
        unsaved.trySend(state.updateAndGet(transform))
    }

    companion object {
        private val Key = stringPreferencesKey("recent_searches")

        fun open(context: Context, scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)): DataStoreSearchHistory {
            val appContext = context.applicationContext
            return open(settingsDataStore(scope) { appContext.preferencesDataStoreFile("hejtownik_search_history") }, scope)
        }

        fun open(dataStore: DataStore<Preferences>, scope: CoroutineScope): DataStoreSearchHistory {
            val initial = try {
                RecentSearches.decode(runBlocking { dataStore.data.first()[Key] })
            } catch (e: IOException) {
                emptyList()
            }
            return DataStoreSearchHistory(dataStore, scope, initial)
        }
    }
}
