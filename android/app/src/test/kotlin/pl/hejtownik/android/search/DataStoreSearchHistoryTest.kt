package pl.hejtownik.android.search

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

class DataStoreSearchHistoryTest {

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

    private val key = stringPreferencesKey("recent_searches")

    @Test
    fun nothingStoredIsAnEmptyList() {
        assertEquals(emptyList(), DataStoreSearchHistory.open(InMemoryPreferences(), scope()).recent.value)
    }

    @Test
    fun aQueryShowsAtOnceAndIsThereAtTheNextStart() = runBlocking {
        val disk = InMemoryPreferences()
        val firstScope = scope()
        val first = DataStoreSearchHistory.open(disk, firstScope)
        first.remember("kot")
        first.remember("żółw")
        assertEquals(listOf("żółw", "kot"), first.recent.value, "in memory in the same breath")

        withTimeout(5_000) { disk.data.first { it[key] == "żółw\nkot" } }
        assertEquals(0, first.failedSaves)
        firstScope.coroutineContext[Job]!!.cancelAndJoin()

        assertEquals(listOf("żółw", "kot"), DataStoreSearchHistory.open(disk, scope()).recent.value)
    }

    @Test
    fun forgetAndClearAreSavedToo() = runBlocking {
        val disk = InMemoryPreferences()
        val store = DataStoreSearchHistory.open(disk, scope())
        store.remember("a")
        store.remember("b")
        store.forget("a")
        withTimeout(5_000) { disk.data.first { it[key] == "b" } }
        store.clear()
        withTimeout(5_000) { disk.data.first { it[key] == "" } }
        assertEquals(emptyList(), store.recent.value)
        assertEquals(emptyList(), DataStoreSearchHistory.open(disk, scope()).recent.value)
    }
}
