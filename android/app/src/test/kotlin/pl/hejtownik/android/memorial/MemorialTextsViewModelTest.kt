package pl.hejtownik.android.memorial

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.settings.EliteSettings
import pl.hejtownik.android.settings.InMemoryLocalSettings
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class MemorialTextsViewModelTest {

    private val store = InMemoryLocalSettings()
    private lateinit var vm: MemorialTextsViewModel

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        vm = MemorialTextsViewModel(store)
    }

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val stored get() = store.settings.value.elite.memorialTexts

    @Test
    fun itStartsOnTheDefaultsWithoutStoringAnything() {
        assertEquals(MemorialTexts.Defaults, vm.state.value.texts)
        assertTrue(vm.state.value.isDefault)
        assertNull(stored)
    }

    @Test
    fun addingStoresTheWholeListAndMarksItAsTheirs() {
        vm.add("nowy tekst")
        assertEquals(MemorialTexts.Defaults + "nowy tekst", stored)
        assertEquals(stored, vm.state.value.texts)
        assertFalse(vm.state.value.isDefault)
        assertNull(vm.state.value.refusal)
    }

    @Test
    fun editingAndDeletingChangeTheStoredList() {
        vm.edit(2, "[*][*]")
        assertEquals(listOf("wpisujecie miasta...", "takim go zapamiętała...", "[*][*]", "dobry chłopak był i mało piłam..."), stored)
        vm.delete(0)
        assertEquals(3, stored?.size)
        assertEquals("takim go zapamiętała...", stored?.first())
    }

    @Test
    fun aRefusedEditChangesNothingAndSaysWhy() {
        vm.add("  ")
        assertEquals(MemorialRefusal.Empty, vm.state.value.refusal)
        assertNull(stored)
        vm.add("[*]")
        assertEquals(MemorialRefusal.Duplicate, vm.state.value.refusal)
        assertNull(stored)
        vm.dismissRefusal()
        assertNull(vm.state.value.refusal)
    }

    @Test
    fun theFiftyFirstTextIsRefused() {
        repeat(MEMORIAL_MAX_TEXTS - MemorialTexts.Defaults.size) { vm.add("t$it") }
        assertEquals(MEMORIAL_MAX_TEXTS, stored?.size)
        assertTrue(vm.state.value.full)
        vm.add("jeden za dużo")
        assertEquals(MemorialRefusal.TooMany, vm.state.value.refusal)
        assertEquals(MEMORIAL_MAX_TEXTS, stored?.size)
    }

    @Test
    fun aSuccessfulEditClearsTheEarlierRefusal() {
        vm.add(" ")
        vm.add("ok")
        assertNull(vm.state.value.refusal)
    }

    @Test
    fun theListMayBeEmptiedAndResetGivesTheDefaultsBack() {
        repeat(4) { vm.delete(0) }
        assertEquals(emptyList(), stored)
        assertEquals(emptyList(), vm.state.value.texts)
        vm.reset()
        assertNull(stored)
        assertEquals(MemorialTexts.Defaults, vm.state.value.texts)
        assertTrue(vm.state.value.isDefault)
    }

    @Test
    fun itFollowsAChangeMadeElsewhereAndKeepsTheUnlock() {
        store.update { it.copy(elite = EliteSettings(unlocked = true, memorialTexts = listOf("x"))) }
        assertEquals(listOf("x"), vm.state.value.texts)
        vm.add("y")
        assertTrue(store.settings.value.elite.unlocked, "editing must not relock")
    }
}
