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
import kotlin.test.assertSame

class HiddenPostsStoreTest {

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

    private val key = stringPreferencesKey("hidden_posts")
    private val entriesKey = stringPreferencesKey("mute_entries")

    @Test
    fun hidingAddsTheSlugAtOnceAndTwiceIsOnce() {
        val store = MemoryMuteList()
        store.hide("pierwszy-wpis")
        store.hide("drugi-wpis")
        store.hide("pierwszy-wpis")
        assertEquals(listOf("pierwszy-wpis", "drugi-wpis"), store.hidden.value)
    }

    @Test
    fun unhidingTakesOneSlugOffAndAnUnknownOneChangesNothing() {
        val store = MemoryMuteList(initialHidden = listOf("a-1", "b-2"))
        val before = store.hidden.value
        store.unhide("nie-ma")
        assertSame(before, store.hidden.value)
        store.unhide("a-1")
        assertEquals(listOf("b-2"), store.hidden.value)
    }

    @Test
    fun clearingTheHiddenPostsLeavesTheMutedWords() {
        val store = MemoryMuteList(listOf("kawa"), listOf("a-1", "b-2"))
        store.clearHidden()
        assertEquals(emptyList(), store.hidden.value)
        assertEquals(listOf("kawa"), store.entries.value)
    }

    @Test
    fun clearingTheMutedWordsLeavesTheHiddenPosts() {
        val store = MemoryMuteList(listOf("kawa"), listOf("a-1"))
        store.clear()
        assertEquals(emptyList(), store.entries.value)
        assertEquals(listOf("a-1"), store.hidden.value)
    }

    @Test
    fun theListHoldsFiveHundredSlugsAndTheOldestIsDroppedFirst() {
        val store = MemoryMuteList()
        repeat(HiddenPosts.MAX_SLUGS) { store.hide("wpis-$it") }
        assertEquals(500, store.hidden.value.size)
        store.hide("nowy")
        assertEquals(500, store.hidden.value.size)
        assertEquals("wpis-1", store.hidden.value.first())
        assertEquals("nowy", store.hidden.value.last())
    }

    @Test
    fun aBlankOrSpacedSlugIsNotKept() {
        val store = MemoryMuteList()
        store.hide("")
        store.hide("  ")
        store.hide("ze spacja")
        assertEquals(emptyList(), store.hidden.value)
    }

    @Test
    fun aStoredListIsReadBackCleanedAndCapped() {
        val stored = (listOf("a-1", "", "a-1", "ze spacja", "x".repeat(300)) + List(600) { "wpis-$it" }).joinToString("\n")
        val decoded = HiddenPosts.decode(stored)
        assertEquals(500, decoded.size)
        assertEquals("wpis-100", decoded.first())
        assertEquals("wpis-599", decoded.last())
        assertEquals(emptyList(), HiddenPosts.decode(null))
    }

    @Test
    fun theHiddenPostsAreThereAtTheNextStartInTheSameFile() = runBlocking {
        val disk = InMemoryPreferences()
        val firstScope = scope()
        val first = DataStoreMuteList.open(disk, firstScope)
        first.add("kawa")
        first.hide("a-1")
        first.hide("b-2")
        first.unhide("a-1")
        withTimeout(5_000) { disk.data.first { it[key] == "b-2" && it[entriesKey] == "kawa" } }
        assertEquals(0, first.failedSaves)
        firstScope.coroutineContext[Job]!!.cancelAndJoin()

        val second = DataStoreMuteList.open(disk, scope())
        assertEquals(listOf("b-2"), second.hidden.value)
        assertEquals(listOf("kawa"), second.entries.value)
    }

    @Test
    fun clearingTheHiddenPostsClearsTheirKeyOnly() = runBlocking {
        val disk = InMemoryPreferences()
        val store = DataStoreMuteList.open(disk, scope())
        store.add("kawa")
        store.hide("a-1")
        withTimeout(5_000) { disk.data.first { it[key] == "a-1" } }
        store.clearHidden()
        withTimeout(5_000) { disk.data.first { it[key] == "" } }
        assertEquals(listOf("kawa"), DataStoreMuteList.open(disk, scope()).entries.value)
        assertEquals(emptyList(), DataStoreMuteList.open(disk, scope()).hidden.value)
    }
}
