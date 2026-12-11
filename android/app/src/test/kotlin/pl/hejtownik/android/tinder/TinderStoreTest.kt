package pl.hejtownik.android.tinder

import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TinderStoreTest {

    private val scopes = mutableListOf<CoroutineScope>()
    private val disk = InMemoryPreferences()

    @AfterTest
    fun cleanUp() = scopes.forEach { it.cancel() }

    private fun open(): DataStoreTinderStore {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scopes += it }
        return DataStoreTinderStore.open(disk, scope)
    }

    @Test
    fun anEmptyDiskGivesAnEmptyState() {
        assertEquals(TinderState(), open().state.value)
    }

    @Test
    fun theSwipesComeBackInTheirOrderAfterARestart() = runBlocking {
        val store = open()
        store.commit { it.forAccount("kasia").withSwipe("anna", SwipeDecision.Match).withSwipe("bartek", SwipeDecision.Pass).withSwipe("celina", SwipeDecision.Match) }
        val again = open().state.value
        assertEquals("kasia", again.account)
        assertEquals(listOf(Swipe("anna", SwipeDecision.Match), Swipe("bartek", SwipeDecision.Pass), Swipe("celina", SwipeDecision.Match)), again.swipes)
    }

    @Test
    fun aChangeIsWrittenInTheBackgroundToo() = runBlocking {
        val store = open()
        store.update { it.forAccount("kasia").withSwipe("anna", SwipeDecision.Pass) }
        val deadline = System.currentTimeMillis() + 5_000
        while (open().state.value.swipes.isEmpty() && System.currentTimeMillis() < deadline) Thread.sleep(20)
        assertEquals(listOf("anna"), open().state.value.passes)
    }

    @Test
    fun clearingLeavesNothingOnTheDiskAndNothingInMemory() = runBlocking {
        val store = open()
        store.commit { it.forAccount("kasia").withSwipe("anna", SwipeDecision.Match) }
        store.clear()
        assertEquals(TinderState(), store.state.value)
        assertTrue(disk.data.first().asMap().isEmpty(), "no key is left in the file")
        assertEquals(TinderState(), open().state.value)
    }

    @Test
    fun theFileHoldsTheAccountAndTheSwipesOnly() = runBlocking {
        open().commit { it.forAccount("kasia").withSwipe("anna", SwipeDecision.Match) }
        val keys = disk.data.first().asMap().keys.map { it.name }.toSet()
        assertEquals(setOf("account", "swipes"), keys)
    }

    @Test
    fun damagedOrOddEntriesAreDroppedNotTrusted() = runBlocking {
        disk.updateData { prefs ->
            prefs.toMutablePreferences().also {
                it[stringPreferencesKey("account")] = "kasia"
                it[stringPreferencesKey("swipes")] = listOf("m anna", "x bartek", "p ", "p zła nazwa", "garbage", "p celina", "m anna", "m a/b").joinToString("\n")
            }
        }
        val state = open().state.value
        assertEquals(listOf("celina" to SwipeDecision.Pass, "anna" to SwipeDecision.Match), state.swipes.map { it.username to it.decision })
    }

    @Test
    fun aHugeFileIsCutToTheBound() = runBlocking {
        val lines = (0 until TinderState.MAX_SWIPES + 40).joinToString("\n") { "p u$it" }
        disk.updateData { it.toMutablePreferences().also { p -> p[stringPreferencesKey("swipes")] = lines } }
        val swipes = open().state.value.swipes
        assertEquals(TinderState.MAX_SWIPES, swipes.size)
        assertEquals("u40", swipes.first().username)
    }

    @Test
    fun theMemoryStoreBehavesLikeTheDiskOne() = runBlocking {
        val memory = MemoryTinderStore()
        memory.commit { it.forAccount("kasia").withSwipe("anna", SwipeDecision.Match) }
        assertEquals(listOf("anna"), memory.state.value.matches)
        memory.clear()
        assertEquals(TinderState(), memory.state.value)
    }
}
