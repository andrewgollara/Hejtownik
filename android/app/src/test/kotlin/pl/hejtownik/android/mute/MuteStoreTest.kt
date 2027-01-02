package pl.hejtownik.android.mute

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertSame

class MuteStoreTest {

    private class InMemoryPreferences : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            val next = transform(state.value)
            state.value = next
            return next
        }
    }

    private val scopes = mutableListOf<CoroutineScope>()

    @AfterTest
    fun cleanUp() = scopes.forEach { it.cancel() }

    private fun scope() = CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scopes += it }

    private val key = stringPreferencesKey("mute_entries")

    @Test
    fun addingAndRemovingChangesTheListAndTheRulesAtOnce() {
        val store = MemoryMuteList()
        assertEquals(MuteAdd.Added("kawa"), store.add("kawa"))
        assertEquals(MuteAdd.Added("#herbata"), store.add("#herbata"))
        assertEquals(MuteAdd.Duplicate, store.add("KAWA"))
        assertEquals(listOf("kawa", "#herbata"), store.entries.value)
        assertEquals(false, store.rules.value.isEmpty)
        store.remove("Kawa")
        assertEquals(listOf("#herbata"), store.entries.value)
        store.clear()
        assertEquals(emptyList(), store.entries.value)
        assertEquals(true, store.rules.value.isEmpty)
    }

    @Test
    fun theRulesAreANewObjectOnlyWhenTheListChanged() {
        val store = MemoryMuteList(listOf("kawa"))
        val before = store.rules.value
        store.add("kawa")
        store.remove("nie ma")
        assertSame(before, store.rules.value)
        store.add("herbata")
        assertNotEquals(before, store.rules.value)
    }

    @Test
    fun nothingStoredIsAnEmptyList() {
        assertEquals(emptyList(), DataStoreMuteList.open(InMemoryPreferences(), scope()).entries.value)
    }

    @Test
    fun theListIsThereAtTheNextStart() = runBlocking {
        val disk = InMemoryPreferences()
        val firstScope = scope()
        val first = DataStoreMuteList.open(disk, firstScope)
        first.add("żółw")
        first.add("#kawa")
        first.remove("żółw")
        withTimeout(5_000) { disk.data.first { it[key] == "#kawa" } }
        assertEquals(0, first.failedSaves)
        firstScope.coroutineContext[Job]!!.cancelAndJoin()

        assertEquals(listOf("#kawa"), DataStoreMuteList.open(disk, scope()).entries.value)
    }

    @Test
    fun clearingTheListClearsTheFile() = runBlocking {
        val disk = InMemoryPreferences()
        val store = DataStoreMuteList.open(disk, scope())
        store.add("kawa")
        withTimeout(5_000) { disk.data.first { it[key] == "kawa" } }
        store.clear()
        withTimeout(5_000) { disk.data.first { it[key] == "" } }
        assertEquals(emptyList(), DataStoreMuteList.open(disk, scope()).entries.value)
    }

    @Test
    fun aDamagedStoredValueIsReadAsWhatIsLeftOfIt() {
        val disk = InMemoryPreferences()
        runBlocking { disk.updateData { it.toMutablePreferences().apply { this[key] = "\u0000\n#\nkawa\nx" } } }
        assertEquals(listOf("kawa"), DataStoreMuteList.open(disk, scope()).entries.value)
    }
}
