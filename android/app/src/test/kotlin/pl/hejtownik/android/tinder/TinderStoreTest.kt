package pl.hejtownik.android.tinder

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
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

    private fun open(now: Long = 1_000L): DataStoreTinderStore {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scopes += it }
        return DataStoreTinderStore.open(disk, scope) { now }
    }

    private val on = TinderState("kasia", enabled = true, consentVersion = TinderConsent.CURRENT_VERSION)

    @Test
    fun anEmptyDiskGivesAnEmptyStateAndWritesNothing() = runBlocking {
        assertEquals(TinderState(), open().state.value)
        assertTrue(disk.data.first().asMap().isEmpty())
    }

    @Test
    fun everythingComesBackAfterARestart() = runBlocking {
        val store = open()
        store.commit {
            on.withSwipe("anna", SwipeDecision.Match).withMatch(MatchRecord("anna", "https://cdn.hejto.pl/a.png", "Gwiazdor", listOf("rower", "kawa"), 500))
                .withSwipe("bartek", SwipeDecision.Pass).withExcludedWord("kot")
        }
        val again = open().state.value
        assertEquals("kasia", again.account)
        assertTrue(again.active)
        assertEquals(listOf(Swipe("anna", SwipeDecision.Match), Swipe("bartek", SwipeDecision.Pass)), again.swipes)
        assertEquals(MatchRecord("anna", "https://cdn.hejto.pl/a.png", "Gwiazdor", listOf("rower", "kawa"), 500), again.matches.single())
        assertEquals(listOf("kot"), again.excludedWords)
    }

    @Test
    fun aFileOfTheOlderSchemaReadsAsEmptyAndIsReplacedInOneEdit() = runBlocking {
        val v1Account = stringPreferencesKey("account")
        val v1Swipes = stringPreferencesKey("swipes")
        disk.edit {
            it[v1Account] = "kasia"
            it[v1Swipes] = "m anna\np bartek"
        }
        val store = open()
        assertEquals(TinderState(), store.state.value, "an older file never switches the deck on and never leaks a decision")
        val rewritten = disk.data.first()
        assertTrue(rewritten.asMap().isEmpty(), "the old swipes and the old name are gone from the file")
        assertEquals(TinderState(), open().state.value)
    }

    @Test
    fun aSwitchWithoutTheCurrentConsentInTheFileIsOff() = runBlocking {
        open().commit { TinderState("kasia", enabled = true, consentVersion = 0) }
        assertTrue(!open().state.value.active)
    }

    @Test
    fun matchesPastNinetyDaysAreGoneAtOpening() = runBlocking {
        val day = 24L * 60 * 60 * 1000
        open(now = 0).commit { on.withSwipe("old", SwipeDecision.Match).withMatch(MatchRecord("old", null, null, emptyList(), 0)) }
        assertEquals(emptyList(), open(now = 91 * day).state.value.matches)
    }

    @Test
    fun aDamagedLineIsDroppedAndAForeignPictureLinkIsNotKept() = runBlocking {
        disk.edit {
            it[intPreferencesKey("v")] = 2
            it[stringPreferencesKey("account")] = "kasia"
            it[stringPreferencesKey("swipes")] = "m anna\nzzz\np ../etc\nx bartek\np Celina"
            it[stringPreferencesKey("matches")] = "anna\thttps://evil.example/a.png\tGwiazdor\trower\t5\nbroken\nbartek\t\tr\tkot\tnot-a-number"
        }
        val state = open().state.value
        assertEquals(listOf("anna", "Celina").map { it.lowercase() }, state.swipes.map { it.username.lowercase() })
        assertEquals(listOf("anna"), state.matches.map { it.username })
        assertEquals(null, state.matches.single().avatarUrl)
    }

    @Test
    fun clearEmptiesTheMemoryAndTheFile() = runBlocking {
        val store = open()
        store.commit { on.withSwipe("anna", SwipeDecision.Pass) }
        store.clear()
        assertEquals(TinderState(), store.state.value)
        assertTrue(disk.data.first().asMap().isEmpty())
    }

    @Test
    fun theLastChangeWinsWhenManyAreMadeQuickly() = runBlocking {
        val store = open()
        repeat(20) { n -> store.update { it.copy(account = "kasia").withSwipe("u$n", SwipeDecision.Pass) } }
        store.commit { it }
        assertEquals(20, open().state.value.swipes.size)
    }
}
