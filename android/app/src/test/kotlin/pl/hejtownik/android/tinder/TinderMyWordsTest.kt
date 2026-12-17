package pl.hejtownik.android.tinder

import android.app.Application
import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.ui.tinder.TinderMyWordsContent
import pl.hejtownik.core.repo.CachedViewer
import pl.hejtownik.core.words.StemCount
import pl.hejtownik.core.words.WordProfile
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class TinderMyWordsTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    private val dispatcher = StandardTestDispatcher()
    private val stems = (1..15).associate { "stem$it" to StemCount(it, "słowo$it") }

    private suspend fun cache() = MemoryWordCacheStore().also { it.saveViewer(CachedViewer(WordProfile(stems, 300, 8), 0, false, emptyList(), emptyList())) }

    @Test
    fun theTwelveMostUsedWordsAreShownMostUsedFirst() = runTest(dispatcher) {
        Dispatchers.setMain(dispatcher)
        try {
            val vm = TinderMyWordsViewModel(cache(), MemoryTinderStore(), now = { 1_000 })
            advanceUntilIdle()
            assertEquals(12, vm.state.value.words.size)
            assertEquals("słowo15", vm.state.value.words.first().text)
            assertTrue(vm.state.value.loaded)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun excludingAWordKeepsItInTheStoreAndRemovesItFromTheCountedWords() = runTest(dispatcher) {
        Dispatchers.setMain(dispatcher)
        try {
            val words = cache()
            val store = MemoryTinderStore(onState)
            val vm = TinderMyWordsViewModel(words, store, now = { 1_000 })
            advanceUntilIdle()
            vm.exclude("stem15")
            advanceUntilIdle()
            assertEquals(listOf("stem15"), store.state.value.excludedWords)
            assertFalse("stem15" in words.load(1_000).viewer!!.profile.stems)
            assertFalse(vm.state.value.words.any { it.stem == "stem15" })
            assertEquals(12, vm.state.value.words.size, "the next most used word takes its place")
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun noCountedWordsYetSaysSo() = runTest(dispatcher) {
        Dispatchers.setMain(dispatcher)
        try {
            val vm = TinderMyWordsViewModel(MemoryWordCacheStore(), MemoryTinderStore(), now = { 1_000 })
            advanceUntilIdle()
            assertTrue(vm.state.value.loaded && vm.state.value.words.isEmpty())
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun theScreenListsTheWordsWithAnExcludeButtonForEach() {
        val excluded = mutableListOf<String>()
        val state = TinderMyWordsState(listOf(MyWord("kot", "kot"), MyWord("pies", "pies")), loaded = true)
        compose.setContent { HejtownikTheme(dynamicColor = false) { Surface { TinderMyWordsContent(state, onExclude = { excluded += it }, onBack = {}) } } }
        compose.onNodeWithText("Moje słowa").assertExists()
        compose.onAllNodesWithText("Wyklucz to słowo").assertCountEquals(2)
        compose.onNode(hasContentDescription("Wyklucz słowo pies")).performClick()
        assertEquals(listOf("pies"), excluded)
    }
}
