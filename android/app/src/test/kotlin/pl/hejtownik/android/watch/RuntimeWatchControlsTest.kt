package pl.hejtownik.android.watch

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import pl.hejtownik.android.commandcenter.ExceptionOutcome
import pl.hejtownik.android.commandcenter.WatchChange
import pl.hejtownik.android.commandcenter.WatchListState
import pl.hejtownik.core.watch.ContentKind
import pl.hejtownik.core.watch.WatchList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours

@OptIn(ExperimentalCoroutinesApi::class)
class RuntimeWatchControlsTest {
    private val secrets = MemorySecrets()
    private val store = SecretWatchListStore(secrets)
    private val clock = FixedClock()

    private fun rig(scope: CoroutineScope, viewer: pl.hejtownik.android.account.ViewerStore): Pair<WatchRuntime, RuntimeWatchControls> {
        val runtime = WatchRuntime(store, viewer, clock, scope, compileContext = Dispatchers.Unconfined)
        return runtime to RuntimeWatchControls(runtime, clock, scope)
    }

    @Test
    fun aMuteForTheAccountOfTheTapIsSavedAndShowsInTheList() = runTest {
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val (runtime, controls) = rig(scope, viewerOf("Mod_A"))
        val account = controls.account
        assertEquals("mod_a", account)
        assertEquals(WatchChange.Saved, controls.ignoreAuthor(account, "demo_x", null))
        val ready = assertIs<WatchListState.Ready>(controls.list.value)
        assertTrue(ready.list.isAuthorIgnored("demo_x", clock.now()))
        assertEquals("mod_a", runtime.currentAccount)
    }

    @Test
    fun aTapThatRacesAnAccountSwitchWritesNothingToTheNewAccount() = runTest {
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val viewer = viewerOf("Mod_A")
        val (_, controls) = rig(scope, viewer)
        val tappedFor = controls.account
        viewer.setAccount(moderator("Mod_B"))
        assertEquals(WatchChange.Unavailable, controls.ignoreAuthor(tappedFor, "demo_x", null))
        assertEquals(WatchChange.Unavailable, controls.ignorePost(tappedFor, "wątek", clock.now() + 1.hours))
        assertEquals(WatchChange.Unavailable, controls.snoozeEntry(tappedFor, "a", clock.now() + 1.hours))
        val other = assertIs<WatchListState.Ready>(controls.list.value)
        assertTrue(other.list.ignoredAuthors.isEmpty() && other.list.ignoredPosts.isEmpty(), "the new account's list is untouched")
        assertEquals(WatchChange.Saved, controls.ignoreAuthor(controls.account, "demo_x", null), "a tap made for the new account works")
    }

    @Test
    fun aListTheDeviceDidNotKeepIsReportedAsNotKeptWhileItStillHoldsInMemory() = runTest {
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val (_, controls) = rig(scope, viewerOf("Mod_A"))
        secrets.failWrites = true
        assertEquals(WatchChange.NotKept, controls.ignoreAuthor(controls.account, "demo_x", null))
        assertTrue(assertIs<WatchListState.Ready>(controls.list.value).list.isAuthorIgnored("demo_x", clock.now()))
    }

    @Test
    fun withoutTheRoleNothingChangesAndEveryAnswerSaysSo() = runTest {
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val viewer = viewerOf("Mod_A")
        val (_, controls) = rig(scope, viewer)
        val account = controls.account
        viewer.revokeModerator()
        assertNull(controls.account)
        assertEquals(WatchChange.Unavailable, controls.ignoreAuthor(account, "demo_x", null))
        assertEquals(ExceptionOutcome.Unavailable, controls.addException(account, "a", "x", ContentKind.Post))
        assertEquals(WatchListState.Unavailable, controls.list.value)
    }

    @Test
    fun anExceptionForAnotherAccountIsNotSavedAndAnUnkeptOneIsSaidSo() = runTest {
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val viewer = viewerOf("Mod_A")
        val (runtime, controls) = rig(scope, viewer)
        runtime.update { WatchList(entries = listOf(entry("a", "reklam", match = pl.hejtownik.core.watch.MatchMode.Contains))) }
        val tappedFor = controls.account
        secrets.failWrites = true
        assertEquals(ExceptionOutcome.NotKept, controls.addException(tappedFor, "a", "reklamacja", ContentKind.Post))
        secrets.failWrites = false
        viewer.setAccount(moderator("Mod_B"))
        assertEquals(ExceptionOutcome.Unavailable, controls.addException(tappedFor, "a", "reklamacje", ContentKind.Post))
    }
}
