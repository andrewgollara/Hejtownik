package pl.hejtownik.android.mute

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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import pl.hejtownik.android.settings.settingsDataStore

class DataStoreMuteList private constructor(
    private val dataStore: DataStore<Preferences>,
    scope: CoroutineScope,
    initial: List<String>,
    initialHidden: List<String>,
) : MemoryMuteList(initial, initialHidden) {

    @Volatile
    internal var failedSaves: Int = 0
        private set

    private val unsaved = Channel<Pair<List<String>, List<String>>>(Channel.CONFLATED)

    init {
        scope.launch {
            for ((entries, hidden) in unsaved) {
                try {
                    dataStore.edit {
                        it[Key] = MuteEntries.encode(entries)
                        it[HiddenKey] = HiddenPosts.encode(hidden)
                    }
                } catch (e: IOException) {
                    failedSaves++
                }
            }
        }
    }

    override fun changed(entries: List<String>, hidden: List<String>) {
        unsaved.trySend(entries to hidden)
    }

    companion object {
        const val FILE = "hejtownik_mute"
        private val Key = stringPreferencesKey("mute_entries")
        private val HiddenKey = stringPreferencesKey("hidden_posts")

        fun open(context: Context, scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)): DataStoreMuteList {
            val appContext = context.applicationContext
            return open(settingsDataStore(scope) { appContext.preferencesDataStoreFile(FILE) }, scope)
        }

        fun open(dataStore: DataStore<Preferences>, scope: CoroutineScope): DataStoreMuteList {
            val stored = try {
                runBlocking { dataStore.data.first() }
            } catch (e: IOException) {
                null
            }
            return DataStoreMuteList(dataStore, scope, MuteEntries.decode(stored?.get(Key)), HiddenPosts.decode(stored?.get(HiddenKey)))
        }
    }
}
