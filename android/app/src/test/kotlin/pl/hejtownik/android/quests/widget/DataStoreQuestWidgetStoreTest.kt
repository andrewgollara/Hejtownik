package pl.hejtownik.android.quests.widget

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class DataStoreQuestWidgetStoreTest {
    private class InMemory : DataStore<Preferences> {
        val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences = transform(state.value).also { state.value = it }
    }

    private val written = Instant.parse("2026-12-21T12:00:00Z")
    private val snapshot = QuestWidgetSnapshot(QuestWidgetKind.Running, "ola", "Rozdaj 30 piorunów", 5, 30, endsAt = Instant.parse("2026-12-22T10:00:00Z"), writtenAt = written)

    @Test
    fun aSnapshotSurvivesARoundTrip() = runTest {
        val store = DataStoreQuestWidgetStore(InMemory())
        store.writeSnapshot(snapshot)
        assertEquals(snapshot, store.snapshot())
    }

    @Test
    fun anIdleSnapshotKeepsItsOfferTime() = runTest {
        val store = DataStoreQuestWidgetStore(InMemory())
        val idle = QuestWidgetSnapshot(QuestWidgetKind.Idle, "ola", offerAt = Instant.parse("2026-12-21T16:00:00Z"), writtenAt = written)
        store.writeSnapshot(idle)
        assertEquals(idle, store.snapshot())
        store.writeSnapshot(idle.copy(offerAt = null))
        assertNull(store.snapshot()?.offerAt)
    }

    @Test
    fun nothingStoredIsNoSnapshot() = runTest {
        assertNull(DataStoreQuestWidgetStore(InMemory()).snapshot())
    }

    @Test
    fun aFailedReadKeepsTheValuesAndMarksThem() = runTest {
        val store = DataStoreQuestWidgetStore(InMemory())
        store.writeSnapshot(snapshot)
        store.markFailed()
        assertEquals(snapshot.copy(failed = true), store.snapshot())
        store.writeSnapshot(snapshot)
        assertEquals(false, store.snapshot()?.failed)
    }

    @Test
    fun aFailureWithoutASnapshotStoresNothing() = runTest {
        val backing = InMemory()
        DataStoreQuestWidgetStore(backing).markFailed()
        assertTrue(backing.state.value.asMap().isEmpty())
    }

    @Test
    fun clearingTheSnapshotLeavesTheCounters() = runTest {
        val store = DataStoreQuestWidgetStore(InMemory())
        val counters = QuestWidgetCounters("2026-12-21", 3, Instant.parse("2026-12-21T13:00:00Z"))
        store.writeSnapshot(snapshot)
        store.writeCounters(counters)
        store.clearSnapshot()
        assertNull(store.snapshot())
        assertEquals(counters, store.counters())
    }

    @Test
    fun writingCountersLeavesTheSnapshot() = runTest {
        val store = DataStoreQuestWidgetStore(InMemory())
        store.writeSnapshot(snapshot)
        store.writeCounters(QuestWidgetCounters("2026-12-21", 1, null))
        assertEquals(snapshot, store.snapshot())
    }

    @Test
    fun damagedValuesReadAsNothingOrTheQuietDefault() = runTest {
        val backing = InMemory()
        backing.edit {
            it[stringPreferencesKey("kind")] = "Bogus"
            it[longPreferencesKey("written_at")] = 1L
            it[stringPreferencesKey("day")] = "yesterday"
        }
        val store = DataStoreQuestWidgetStore(backing)
        assertNull(store.snapshot())
        assertNull(store.counters().day)
    }

    @Test
    fun aStoredTitleIsCutAgainWhenRead() = runTest {
        val backing = InMemory()
        backing.edit {
            it[stringPreferencesKey("kind")] = "Running"
            it[stringPreferencesKey("account")] = "ola"
            it[longPreferencesKey("written_at")] = written.toEpochMilliseconds()
            it[stringPreferencesKey("title")] = "x".repeat(300)
        }
        assertEquals(60, DataStoreQuestWidgetStore(backing).snapshot()?.title?.length)
    }

    @Test
    fun aSnapshotWithoutAValidAccountReadsAsNothing() = runTest {
        for (account in listOf(null, "", "   ", "x".repeat(65))) {
            val backing = InMemory()
            DataStoreQuestWidgetStore(backing).writeSnapshot(snapshot)
            backing.edit { if (account == null) it.remove(stringPreferencesKey("account")) else it[stringPreferencesKey("account")] = account }
            assertNull(DataStoreQuestWidgetStore(backing).snapshot(), "account=$account")
        }
    }

    @Test
    fun theAccountIsKeptWithTheSnapshot() = runTest {
        val store = DataStoreQuestWidgetStore(InMemory())
        store.writeSnapshot(snapshot.copy(account = "ala"))
        assertEquals("ala", store.snapshot()?.account)
    }
}
