package pl.hejtownik.android.watch

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.core.model.ModeratorLevel
import pl.hejtownik.core.watch.ContentKind
import pl.hejtownik.core.watch.MatchMode
import pl.hejtownik.core.watch.WatchCodec
import pl.hejtownik.core.watch.WatchIntent
import pl.hejtownik.core.watch.WatchList
import pl.hejtownik.core.watch.WatchSeverity
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days

@OptIn(ExperimentalCoroutinesApi::class)
class WatchEditorViewModelTest {
    private val main = UnconfinedTestDispatcher()
    private val secrets = MemorySecrets()
    private val store = SecretWatchListStore(secrets)
    private val clock = FixedClock()
    private var ids = 0

    @BeforeTest
    fun setUp() = Dispatchers.setMain(main)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(viewer: ViewerStore = viewerOf()): Pair<WatchEditorViewModel, WatchRuntime> {
        val runtime = WatchRuntime(store, viewer, clock, CoroutineScope(main), compileContext = Dispatchers.Unconfined)
        return WatchEditorViewModel(runtime, clock) { "id-${++ids}" } to runtime
    }

    private fun lists() = secrets.values.keys.count { it.startsWith(SecretWatchListStore.KEY_PREFIX) }

    private fun WatchEditorViewModel.ui() = state.value

    private fun WatchEditorViewModel.add(text: String, intent: WatchIntent = WatchIntent.Watch) {
        openNew()
        edit { it.withText(text).copy(intent = intent) }
        save()
    }

    @Test
    fun withoutTheRoleThereIsNothingToEdit() = runTest {
        val (vm, _) = viewModel(viewerOf(level = ModeratorLevel.User))
        assertEquals(WatchPhase.Unavailable, vm.ui().phase)
        vm.openNew()
        vm.save()
        assertEquals(0, lists())
    }

    @Test
    fun anEmptyListIsReadyAndEmpty() = runTest {
        val (vm, _) = viewModel()
        assertEquals(WatchPhase.Ready, vm.ui().phase)
        assertEquals(0, vm.ui().total)
        assertEquals(WatchScreen.List, vm.ui().screen)
    }

    @Test
    fun anEntryIsCheckedWhileTypedSavedAndShownInTheList() = runTest {
        val (vm, _) = viewModel()
        vm.openNew()
        assertEquals(false, vm.ui().check?.ok)
        vm.edit { it.withText("alfa").copy(intent = WatchIntent.Act, severity = WatchSeverity.Alert) }
        assertEquals(true, vm.ui().check?.ok)
        vm.save()
        assertEquals(WatchScreen.List, vm.ui().screen)
        assertEquals(WatchNotice.Kind.Saved, vm.ui().notice?.kind)
        val row = vm.ui().rows.single()
        assertEquals("alfa", row.text)
        assertEquals(WatchIntent.Act, row.intent)
        assertEquals(1, vm.ui().actCount)
        assertEquals(1, lists())
    }

    @Test
    fun anEntryTheRulesRefuseIsNotSavedAndTheFormSaysWhy() = runTest {
        val (vm, _) = viewModel()
        vm.openNew()
        vm.edit { it.withText("a") }
        vm.save()
        val page = assertIs<WatchScreen.Entry>(vm.ui().screen)
        assertTrue(page.saveTried)
        assertNotNull(vm.ui().check?.problem)
        assertEquals(0, lists())
        assertEquals(0, vm.ui().total)
    }

    @Test
    fun aDuplicateIsRefused() = runTest {
        val (vm, _) = viewModel()
        vm.add("alfa")
        vm.openNew()
        vm.edit { it.withText("alfa") }
        assertEquals(true, vm.ui().check?.duplicate)
        vm.save()
        assertEquals(1, vm.ui().total)
    }

    @Test
    fun editingReplacesTheEntryInPlace() = runTest {
        val (vm, _) = viewModel()
        vm.add("alfa")
        vm.add("beta")
        val id = vm.ui().rows.first { it.text == "alfa" }.id
        vm.openEntry(id)
        assertEquals("alfa", assertIs<WatchScreen.Entry>(vm.ui().screen).draft.text)
        vm.edit { it.withText("alfa2").withMatch(MatchMode.Prefix) }
        vm.save()
        assertEquals(2, vm.ui().total)
        assertEquals(setOf("alfa2", "beta"), vm.ui().rows.map { it.text }.toSet())
        assertEquals(id, vm.ui().rows.first { it.text == "alfa2" }.id)
    }

    @Test
    fun theSwitchDisablesAndEnablesAndADeleteRemoves() = runTest {
        val (vm, runtime) = viewModel()
        vm.add("alfa")
        val id = vm.ui().rows.single().id
        vm.toggleEnabled(id)
        assertFalse(vm.ui().rows.single().enabled)
        assertTrue(assertIs<WatchState.Ready>(runtime.state.value).matcher.isEmpty, "a disabled entry matches nothing")
        vm.toggleEnabled(id)
        assertTrue(vm.ui().rows.single().enabled)
        vm.delete(id)
        assertEquals(0, vm.ui().total)
        assertEquals(WatchNotice.Kind.Deleted, vm.ui().notice?.kind)
    }

    @Test
    fun theSnoozeIsSetFromNowAndAnEntryThatIsSnoozedShowsIt() = runTest {
        val (vm, _) = viewModel()
        vm.openNew()
        vm.edit { it.withText("alfa") }
        vm.snooze(1.days)
        assertEquals(clock.now() + 1.days, assertIs<WatchScreen.Entry>(vm.ui().screen).draft.snoozeUntil)
        vm.save()
        assertEquals(clock.now() + 1.days, vm.ui().rows.single().snoozedUntil)
        vm.openEntry(vm.ui().rows.single().id)
        vm.snooze(null)
        vm.save()
        assertNull(vm.ui().rows.single().snoozedUntil)
    }

    @Test
    fun theFormTestsTheDraftAloneOnASample() = runTest {
        val (vm, _) = viewModel()
        vm.openNew()
        vm.edit { it.withText("alfa") }
        vm.setSample("coś z alfa w środku")
        assertEquals(1, vm.ui().sampleResult?.hits?.size)
        vm.setSampleKind(ContentKind.Post)
        vm.setSample("nic")
        assertEquals(0, vm.ui().sampleResult?.hits?.size)
    }

    @Test
    fun theTesterScansTheWholeListOnThisDevice() = runTest {
        val (vm, _) = viewModel()
        vm.add("alfa", WatchIntent.Act)
        vm.add("beta")
        vm.openTester()
        vm.setTesterText("alfa i beta razem")
        assertEquals(2, vm.ui().testerResult?.hits?.size)
        vm.setTesterText("")
        assertEquals(0, vm.ui().testerResult?.hits?.size)
    }

    @Test
    fun theFilterShowsOnlyOneIntent() = runTest {
        val (vm, _) = viewModel()
        vm.add("alfa", WatchIntent.Act)
        vm.add("beta", WatchIntent.Watch)
        vm.setFilter(WatchFilter.Watch)
        assertEquals(listOf("beta"), vm.ui().rows.map { it.text })
        assertEquals(2, vm.ui().total)
        vm.setFilter(WatchFilter.Act)
        assertEquals(listOf("alfa"), vm.ui().rows.map { it.text })
    }

    @Test
    fun theStarterSetIsAddedOnlyOnConfirmAndOnlyOnce() = runTest {
        val (vm, _) = viewModel()
        vm.openStarter()
        assertEquals(0, vm.ui().total, "opening the preview adds nothing")
        val preview = assertNotNull(vm.ui().starter)
        vm.confirmStarter()
        assertEquals(preview.added, vm.ui().total)
        assertEquals(WatchNotice.Kind.StarterAdded, vm.ui().notice?.kind)
        vm.openStarter()
        assertEquals(0, vm.ui().starter?.added)
        vm.confirmStarter()
        assertEquals(preview.added, vm.ui().total)
    }

    @Test
    fun anImportIsPreviewedThenMergedOrReplaced() = runTest {
        val (vm, _) = viewModel()
        vm.add("alfa")
        val text = WatchCodec.encode(listOf(entry("x", "alfa", match = MatchMode.Inflected), entry("y", "beta"), entry("z", "gamma")))
        vm.openImport()
        assertNull(vm.ui().import)
        vm.setImportText(text)
        val ready = assertIs<ImportOutcome.Ready>(vm.ui().import)
        assertEquals(2, ready.preview.added)
        assertEquals(1, vm.ui().total, "the preview changed nothing")
        vm.confirmImport(replace = false)
        assertEquals(3, vm.ui().total)
        assertEquals(WatchNotice.Kind.Imported, vm.ui().notice?.kind)

        vm.openImport()
        vm.setImportText(WatchCodec.encode(listOf(entry("q", "omega"))))
        vm.confirmImport(replace = true)
        assertEquals(listOf("omega"), vm.ui().rows.map { it.text })
        assertEquals(WatchNotice.Kind.Replaced, vm.ui().notice?.kind)
    }

    @Test
    fun aReplaceKeepsTheIgnoreLists() = runTest {
        store.save("Mod_A", sampleList())
        val (vm, _) = viewModel()
        assertEquals(2, vm.ui().ignoredAuthors.size)
        vm.openImport()
        vm.setImportText(WatchCodec.encode(listOf(entry("q", "omega"))))
        vm.confirmImport(replace = true)
        assertEquals(2, vm.ui().ignoredAuthors.size)
        assertEquals(1, vm.ui().ignoredPosts.size)
    }

    @Test
    fun hostileTextAndBadFilesChangeNothing() = runTest {
        val (vm, _) = viewModel()
        vm.add("alfa")
        vm.openImport()
        for (text in listOf("{", "[1]", "x".repeat(200_000), "{\"format\":\"hejtownik-watch\",\"version\":1,\"entries\":{}}")) {
            vm.setImportText(text)
            assertIs<ImportOutcome.Refused>(vm.ui().import, text.take(20))
            vm.confirmImport(replace = true)
            assertEquals(1, vm.ui().total)
        }
        vm.importFile(WatchFile.TooBig)
        assertEquals(ImportRefusal.TooLarge, assertIs<ImportOutcome.Refused>(vm.ui().import).reason)
        vm.importFile(WatchFile.Unreadable)
        assertEquals(ImportRefusal.Unreadable, assertIs<ImportOutcome.Refused>(vm.ui().import).reason)
        vm.importFile(WatchFile.Text(WatchCodec.encode(listOf(entry("q", "omega")))))
        assertIs<ImportOutcome.Ready>(vm.ui().import)
        assertEquals(1, vm.ui().total)
    }

    @Test
    fun exportIsTheCodecsTextOrNullForAnEmptyList() = runTest {
        val (vm, _) = viewModel()
        assertNull(vm.exportText())
        vm.add("alfa")
        val text = assertNotNull(vm.exportText())
        assertTrue("\"hejtownik-watch\"" in text && "alfa" in text)
    }

    @Test
    fun peopleAreMutedByNameForALengthOrForGoodAndLifted() = runTest {
        val (vm, _) = viewModel()
        assertFalse(vm.ignoreAuthor("   ", 1.days))
        assertFalse(vm.ignoreAuthor("dwa słowa", 1.days))
        assertFalse(vm.ignoreAuthor("x".repeat(100), 1.days))
        assertTrue(vm.ignoreAuthor("@Jan_K", 1.days))
        assertTrue(vm.ignoreAuthor("stały", null))
        assertEquals(listOf("Jan_K", "stały"), vm.ui().ignoredAuthors.map { it.name })
        assertEquals(clock.now() + 1.days, vm.ui().ignoredAuthors.first().until)
        assertNull(vm.ui().ignoredAuthors.last().until)
        assertTrue(vm.ignoreAuthor("jan_k", 7.days), "the same person again replaces the old mute")
        assertEquals(2, vm.ui().ignoredAuthors.size)
        vm.removeIgnoredAuthor("stały")
        assertEquals(1, vm.ui().ignoredAuthors.size)
    }

    @Test
    fun aMuteThatHasEndedIsNotListed() = runTest {
        val (vm, _) = viewModel()
        vm.ignoreAuthor("jan_k", 1.days)
        clock.at = clock.at + 2.days
        vm.dismissNotice()
        assertTrue(vm.ui().ignoredAuthors.isEmpty())
    }

    @Test
    fun postsAreListedAndLifted() = runTest {
        store.save("Mod_A", sampleList())
        val (vm, _) = viewModel()
        assertEquals(listOf("wątek-1"), vm.ui().ignoredPosts.map { it.name })
        vm.removeIgnoredPost("wątek-1")
        assertTrue(vm.ui().ignoredPosts.isEmpty())
    }

    @Test
    fun backGoesToTheListFirstAndLeavesOnlyFromThere() = runTest {
        val (vm, _) = viewModel()
        assertFalse(vm.back())
        vm.openTester()
        assertTrue(vm.back())
        assertEquals(WatchScreen.List, vm.ui().screen)
        assertFalse(vm.back())
    }

    @Test
    fun clearingDeletesTheStoredListAndStartsEmpty() = runTest {
        val (vm, _) = viewModel()
        vm.add("alfa")
        vm.clearAll()
        assertEquals(0, vm.ui().total)
        assertEquals(0, lists())
        assertEquals(WatchNotice.Kind.Cleared, vm.ui().notice?.kind)
    }

    @Test
    fun anUnreadableStoredListIsSaidSoAndOnlyClearedOnPurpose() = runTest {
        store.save("Mod_A", WatchList())
        secrets.values[secrets.values.keys.single { it.startsWith(SecretWatchListStore.KEY_PREFIX) }] = "damaged"
        val (vm, _) = viewModel()
        assertEquals(WatchPhase.Unreadable, vm.ui().phase)
        vm.clearAll()
        assertEquals(WatchPhase.Ready, vm.ui().phase)
    }

    @Test
    fun aListThePhoneDidNotKeepIsSaidSo() = runTest {
        val (vm, _) = viewModel()
        secrets.failWrites = true
        vm.add("alfa")
        assertEquals(WatchNotice.Kind.NotKept, vm.ui().notice?.kind)
        assertTrue(vm.ui().saveFailed)
        assertEquals(1, vm.ui().total)
    }

    @Test
    fun noStateOfTheEditorPrintsAWordOrHoldsASavedStateHandle() = runTest {
        val (vm, _) = viewModel()
        vm.add("tajnesłowo")
        vm.openEntry(vm.ui().rows.single().id)
        vm.setSample("tajnesłowo w tekście")
        val shown = listOf(vm.ui().toString(), vm.ui().screen.toString(), vm.ui().rows.toString(), vm.ui().sampleResult.toString(), vm.ui().check.toString())
        for (text in shown) assertFalse("tajnesłowo" in text, text)
        assertTrue(WatchEditorViewModel::class.java.declaredConstructors.none { c -> c.parameterTypes.any { it.simpleName.contains("SavedState") } })
    }

    @Test
    fun anExportOverTheLimitSharesNothingAndSaysSoWithoutAnException() = runTest {
        val (vm, runtime) = viewModel()
        val entries = (1..300).map { n ->
            entry("id-$n", "slowo$n").copy(exceptions = (1..20).map { "wyjatek${n}x$it".padEnd(40, 'z') }, note = "n".repeat(200))
        }
        assertEquals(WatchUpdate.Saved, runtime.update { it.copy(entries = entries) })
        assertFalse(vm.beginExport())
        assertNull(vm.exportText())
        assertEquals(WatchNotice.Kind.ExportTooLarge, vm.ui().notice?.kind)
        assertTrue(vm.ui().notice!!.a > 64, "the notice names the size in KB")
    }

    @Test
    fun theExportAsksThePhaseAgainAtTheMomentOfSharing() = runTest {
        val viewer = viewerOf()
        val (vm, _) = viewModel(viewer)
        vm.add("alfa")
        assertTrue(vm.beginExport())
        viewer.revokeModerator()
        assertNull(vm.exportText(), "the role is gone: nothing is shared")
        assertFalse(vm.beginExport())
    }

    @Test
    fun whenTheEditorLeavesReadyTheOpenFormsAndTextsAreGone() = runTest {
        val viewer = viewerOf()
        val (vm, _) = viewModel(viewer)
        vm.add("alfa")
        val id = vm.ui().rows.single().id
        vm.openEntry(id)
        vm.edit { it.withText("tajnehaslo") }
        vm.setSample("próbka tajnehaslo")
        assertIs<WatchScreen.Entry>(vm.ui().screen)
        viewer.revokeModerator()
        assertEquals(WatchPhase.Unavailable, vm.ui().phase)
        assertEquals(WatchScreen.List, vm.ui().screen)
        viewer.set(null)
        viewer.setAccount(moderator())
        assertEquals(WatchPhase.Ready, vm.ui().phase)
        assertEquals(WatchScreen.List, vm.ui().screen, "the draft does not come back with the role")
        vm.openImport()
        vm.setImportText("{ tajne }")
        viewer.set(null)
        viewer.setAccount(moderator("Mod_B"))
        assertEquals(WatchScreen.List, vm.ui().screen)
    }
}
