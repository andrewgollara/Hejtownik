package pl.hejtownik.android.mute

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class MuteSettingsViewModelTest {

    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun anEntryIsAddedAndShownAndTheNoticeStaysEmpty() {
        val viewModel = MuteSettingsViewModel(MemoryMuteList())
        assertTrue(viewModel.add(" Kawa "))
        assertEquals(listOf("Kawa"), viewModel.state.value.entries)
        assertNull(viewModel.state.value.notice)
    }

    @Test
    fun aRefusedEntryLeavesTheListAndSaysWhy() {
        val viewModel = MuteSettingsViewModel(MemoryMuteList(listOf("kawa")))
        assertFalse(viewModel.add("a"))
        assertEquals(MuteNotice.TooShort, viewModel.state.value.notice)
        assertFalse(viewModel.add("KAWA"))
        assertEquals(MuteNotice.Duplicate, viewModel.state.value.notice)
        assertFalse(viewModel.add("x".repeat(41)))
        assertEquals(MuteNotice.TooLong, viewModel.state.value.notice)
        assertFalse(viewModel.add("?!"))
        assertEquals(MuteNotice.Invalid, viewModel.state.value.notice)
        assertEquals(listOf("kawa"), viewModel.state.value.entries)
        viewModel.dismissNotice()
        assertNull(viewModel.state.value.notice)
    }

    @Test
    fun aFullListSaysSo() {
        val viewModel = MuteSettingsViewModel(MemoryMuteList(List(100) { "wpis$it" }))
        assertFalse(viewModel.add("jeszcze"))
        assertEquals(MuteNotice.ListFull, viewModel.state.value.notice)
    }

    @Test
    fun removeAndClearChangeTheStore() {
        val store = MemoryMuteList(listOf("kawa", "#herbata"))
        val viewModel = MuteSettingsViewModel(store)
        viewModel.remove("kawa")
        assertEquals(listOf("#herbata"), viewModel.state.value.entries)
        viewModel.clear()
        assertEquals(emptyList(), viewModel.state.value.entries)
        assertEquals(emptyList(), store.entries.value)
    }

    @Test
    fun theHiddenPostsAreShownAndOneCanBeUnhiddenOrAllCleared() {
        val store = MemoryMuteList(listOf("kawa"), listOf("a-1", "b-2", "c-3"))
        val viewModel = MuteSettingsViewModel(store)
        assertEquals(listOf("a-1", "b-2", "c-3"), viewModel.state.value.hidden)
        viewModel.unhide("b-2")
        assertEquals(listOf("a-1", "c-3"), viewModel.state.value.hidden)
        viewModel.clearHidden()
        assertEquals(emptyList(), viewModel.state.value.hidden)
        assertEquals(emptyList(), store.hidden.value)
        assertEquals(listOf("kawa"), viewModel.state.value.entries)
    }

    @Test
    fun clearingTheWordsLeavesTheHiddenPosts() {
        val store = MemoryMuteList(listOf("kawa"), listOf("a-1"))
        val viewModel = MuteSettingsViewModel(store)
        viewModel.clear()
        assertEquals(listOf("a-1"), viewModel.state.value.hidden)
    }
}
