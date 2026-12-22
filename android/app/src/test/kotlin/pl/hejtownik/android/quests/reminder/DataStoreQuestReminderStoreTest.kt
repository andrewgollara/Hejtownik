package pl.hejtownik.android.quests.reminder

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class DataStoreQuestReminderStoreTest {
    private class InMemory : DataStore<Preferences> {
        val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = transform(state.value).also { state.value = it }
    }

    @Test
    fun aStateSurvivesARoundTrip() = runTest {
        val store = DataStoreQuestReminderStore(InMemory())
        val state = QuestReminderState("ola", true, "q-1", "q-2", "2026-12-21", 3, Instant.parse("2026-12-21T12:00:00Z"))
        store.save(state)
        assertEquals(state, store.load())
    }

    @Test
    fun clearForgetsEverything() = runTest {
        val store = DataStoreQuestReminderStore(InMemory())
        store.save(QuestReminderState("ola", true, "q-1", null, "2026-12-21", 3, null))
        store.clear()
        assertEquals(QuestReminderState(), store.load())
    }

    @Test
    fun damagedValuesReadAsTheQuietDefault() = runTest {
        val backing = InMemory()
        backing.edit { it[stringPreferencesKey("offer_for")] = "not an id!"; it[stringPreferencesKey("day")] = "yesterday" }
        val loaded = DataStoreQuestReminderStore(backing).load()
        assertNull(loaded.offerNotifiedFor)
        assertNull(loaded.day)
    }
}
