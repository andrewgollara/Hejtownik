package pl.hejtownik.android.watch

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.core.model.ModeratorLevel
import pl.hejtownik.core.watch.IgnoredAuthor
import pl.hejtownik.core.watch.WatchContent
import pl.hejtownik.core.watch.ContentKind
import pl.hejtownik.core.watch.WatchList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours

@OptIn(ExperimentalCoroutinesApi::class)
class WatchRuntimeTest {
    private val secrets = MemorySecrets()
    private val store = SecretWatchListStore(secrets)
    private val clock = FixedClock()

    private fun TestScopeRuntime(viewer: ViewerStore, scope: CoroutineScope) =
        WatchRuntime(store, viewer, clock, scope, compileContext = Dispatchers.Unconfined)

    private fun lists() = secrets.values.keys.count { it.startsWith(SecretWatchListStore.KEY_PREFIX) }

    @Test
    fun aGuestHasNothing() = runTest {
        val viewer = ViewerStore()
        val runtime = TestScopeRuntime(viewer, CoroutineScope(UnconfinedTestDispatcher(testScheduler)))
        assertEquals(WatchState.Unavailable, runtime.state.value)
        assertNull(runtime.matcher.value)
        assertEquals(WatchUpdate.Unavailable, runtime.update { it })
    }

    @Test
    fun anAccountWithoutTheRoleHasNothingAndNothingIsRead() = runTest {
        val viewer = viewerOf(level = ModeratorLevel.User)
        val runtime = TestScopeRuntime(viewer, CoroutineScope(UnconfinedTestDispatcher(testScheduler)))
        assertEquals(WatchState.Unavailable, runtime.state.value)
        assertEquals(0, secrets.reads)
    }

    @Test
    fun aModeratorStartsWithAnEmptyListAndAnUpdateIsCompiledAndKept() = runTest {
        val runtime = TestScopeRuntime(viewerOf(), CoroutineScope(UnconfinedTestDispatcher(testScheduler)))
        val ready = assertIs<WatchState.Ready>(runtime.state.value)
        assertTrue(ready.list.entries.isEmpty())
        assertEquals(WatchUpdate.Saved, runtime.update { it.copy(entries = listOf(entry("a", "alfa"))) })
        val matcher = assertNotNull(runtime.matcher.value)
        val scan = matcher.scan(WatchContent(ContentKind.Comment, null, "to jest alfa tu"), clock.now())
        assertEquals(listOf("a"), scan.hits.map { it.entryId })
        assertEquals(1, lists(), "kept on the device")
    }

    @Test
    fun theStoredListIsLoadedForTheAccountAndNotForAnother() = runTest {
        store.save("Mod_A", sampleList())
        val viewer = viewerOf("Mod_A")
        val runtime = TestScopeRuntime(viewer, CoroutineScope(UnconfinedTestDispatcher(testScheduler)))
        assertEquals(3, assertIs<WatchState.Ready>(runtime.state.value).list.entries.size)
        viewer.setAccount(moderator("Mod_B"))
        val other = assertIs<WatchState.Ready>(runtime.state.value)
        assertTrue(other.list.entries.isEmpty(), "a different account sees an empty list")
        viewer.set(null)
        assertEquals(WatchState.Unavailable, runtime.state.value)
        assertNull(runtime.matcher.value, "signed out: nothing in memory")
        viewer.setAccount(moderator("Mod_A"))
        assertEquals(3, assertIs<WatchState.Ready>(runtime.state.value).list.entries.size, "the list was not deleted by leaving")
    }

    @Test
    fun anUpdateMadeForAnotherAccountThanTheCurrentOneWritesNothing() = runTest {
        val viewer = viewerOf("Mod_A")
        val runtime = TestScopeRuntime(viewer, CoroutineScope(UnconfinedTestDispatcher(testScheduler)))
        assertEquals("mod_a", runtime.currentAccount)
        assertEquals(WatchUpdate.Unavailable, runtime.update("mod_b") { it.copy(entries = listOf(entry("a", "alfa"))) })
        assertTrue(assertIs<WatchState.Ready>(runtime.state.value).list.entries.isEmpty())
        assertEquals(0, lists(), "nothing was written")
        assertEquals(WatchUpdate.Saved, runtime.update("mod_a") { it.copy(entries = listOf(entry("a", "alfa"))) })
        assertEquals(1, lists())
    }

    @Test
    fun losingTheRoleDropsTheListFromMemoryButNotFromTheDevice() = runTest {
        store.save("Mod_A", sampleList())
        val viewer = viewerOf("Mod_A")
        val runtime = TestScopeRuntime(viewer, CoroutineScope(UnconfinedTestDispatcher(testScheduler)))
        assertNotNull(runtime.matcher.value)
        viewer.revokeModerator()
        assertEquals(WatchState.Unavailable, runtime.state.value)
        assertNull(runtime.matcher.value)
        assertEquals(1, lists())
        assertEquals(WatchUpdate.Unavailable, runtime.update { WatchList() })
        assertEquals(1, lists(), "an update with no role changes nothing")
    }

    @Test
    fun anUnreadableValueIsKeptUntilTheListIsClearedOnPurpose() = runTest {
        store.save("Mod_A", WatchList())
        secrets.values[secrets.values.keys.single { it.startsWith(SecretWatchListStore.KEY_PREFIX) }] = "damaged"
        val runtime = TestScopeRuntime(viewerOf("Mod_A"), CoroutineScope(UnconfinedTestDispatcher(testScheduler)))
        assertEquals(WatchState.Unreadable, runtime.state.value)
        assertEquals(WatchUpdate.Unavailable, runtime.update { it.copy(entries = listOf(entry("a", "alfa"))) })
        assertEquals(listOf("damaged"), secrets.values.filterKeys { it.startsWith(SecretWatchListStore.KEY_PREFIX) }.values.toList(), "nothing overwrites it")
        assertEquals(WatchUpdate.Saved, runtime.clear())
        assertEquals(0, lists())
        assertIs<WatchState.Ready>(runtime.state.value)
    }

    @Test
    fun aChangeThePlatformDidNotKeepStillWorksInMemoryAndSaysSo() = runTest {
        val runtime = TestScopeRuntime(viewerOf(), CoroutineScope(UnconfinedTestDispatcher(testScheduler)))
        secrets.failWrites = true
        assertEquals(WatchUpdate.NotKept, runtime.update { it.copy(entries = listOf(entry("a", "alfa"))) })
        val ready = assertIs<WatchState.Ready>(runtime.state.value)
        assertTrue(ready.saveFailed)
        assertEquals(1, ready.list.entries.size)
    }

    @Test
    fun endedIgnoresAreDroppedWhenTheListIsLoaded() = runTest {
        store.save("Mod_A", WatchList(ignoredAuthors = listOf(IgnoredAuthor("old", clock.now() - 1.hours), IgnoredAuthor("live", clock.now() + 1.hours))))
        val runtime = TestScopeRuntime(viewerOf("Mod_A"), CoroutineScope(UnconfinedTestDispatcher(testScheduler)))
        assertEquals(listOf("live"), assertIs<WatchState.Ready>(runtime.state.value).list.ignoredAuthors.map { it.username })
    }

    @Test
    fun theStateOfTheRuntimePrintsNoWord() = runTest {
        val runtime = TestScopeRuntime(viewerOf(), CoroutineScope(UnconfinedTestDispatcher(testScheduler)))
        runtime.update { it.copy(entries = listOf(entry("a", "tajnesłowo"))) }
        assertFalse("tajnesłowo" in runtime.state.value.toString())
    }

    @Test
    fun anExplicitLogoutDeletesTheListOfTheAccountAndNoOtherAndLeavesNothingInMemory() = runTest {
        store.save("Mod_B", sampleList())
        store.save("Mod_A", sampleList())
        val runtime = TestScopeRuntime(viewerOf("Mod_A"), CoroutineScope(UnconfinedTestDispatcher(testScheduler)))
        assertNotNull(runtime.matcher.value)
        runtime.deleteOnLogout()
        assertEquals(WatchStored.Missing, store.load("Mod_A"))
        assertIs<WatchStored.Loaded>(store.load("Mod_B"))
        assertEquals(WatchState.Unavailable, runtime.state.value)
        assertNull(runtime.matcher.value)
        assertEquals(WatchUpdate.Unavailable, runtime.update { it.copy(entries = listOf(entry("a", "alfa"))) }, "nothing is written back after the logout")
        assertEquals(WatchStored.Missing, store.load("Mod_A"))
    }

    @Test
    fun aLogoutAfterTheRoleWasLostStillDeletesTheList() = runTest {
        store.save("Mod_A", sampleList())
        val viewer = viewerOf("Mod_A")
        val runtime = TestScopeRuntime(viewer, CoroutineScope(UnconfinedTestDispatcher(testScheduler)))
        viewer.revokeModerator()
        assertEquals(1, lists(), "the role loss alone keeps it")
        runtime.deleteOnLogout()
        assertEquals(0, lists())
    }

    @Test
    fun aLogoutWhoseAccountNameIsNotKnownYetDeletesEveryListOfThisInstall() = runTest {
        store.save("Mod_A", sampleList())
        store.save("Mod_B", sampleList())
        val runtime = TestScopeRuntime(ViewerStore(), CoroutineScope(UnconfinedTestDispatcher(testScheduler)))
        assertEquals(WatchState.Unavailable, runtime.state.value)
        runtime.deleteOnLogout()
        assertEquals(0, lists())
        assertEquals(WatchStored.Missing, store.load("Mod_A"))
        assertEquals(WatchStored.Missing, store.load("Mod_B"))
    }

    @Test
    fun switchingTheAccountKeepsTheStoredListsOfBoth() = runTest {
        val viewer = viewerOf("Mod_A")
        val runtime = TestScopeRuntime(viewer, CoroutineScope(UnconfinedTestDispatcher(testScheduler)))
        runtime.update { it.copy(entries = listOf(entry("a", "alfa"))) }
        viewer.setAccount(moderator("Mod_B"))
        runtime.update { it.copy(entries = listOf(entry("b", "beta"))) }
        viewer.setAccount(moderator("Mod_A"))
        assertEquals(2, lists())
    }
}
