package pl.hejtownik.core.auth

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first













private val Context.hejtownikSecrets: DataStore<Preferences> by preferencesDataStore(
    name = "hejtownik_secrets",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)





private val Context.hejtownikHistory: DataStore<Preferences> by preferencesDataStore(
    name = "hejtownik_history",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

internal class DataStoreStorage private constructor(private val dataStore: DataStore<Preferences>) : KeyValueStorage {
    constructor(context: Context) : this(context.applicationContext.hejtownikSecrets)

    internal companion object {
        fun history(context: Context): DataStoreStorage = DataStoreStorage(context.applicationContext.hejtownikHistory)
    }

    override suspend fun get(key: String): String? = dataStore.data.first()[stringPreferencesKey(key)]

    override suspend fun put(key: String, value: String) {
        dataStore.edit { it[stringPreferencesKey(key)] = value }
    }

    override suspend fun remove(key: String) {
        dataStore.edit { it.remove(stringPreferencesKey(key)) }
    }
}
