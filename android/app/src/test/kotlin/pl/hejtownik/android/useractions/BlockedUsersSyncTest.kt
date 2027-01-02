package pl.hejtownik.android.useractions

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import pl.hejtownik.android.detail.guestWhoCanLogIn
import pl.hejtownik.android.profile.FakeUserRepository
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Embedded
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.auth.Credentials
import pl.hejtownik.core.model.UserSummary
import pl.hejtownik.core.repo.UserRepository
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class BlockedUsersSyncTest {

    private val dispatcher = StandardTestDispatcher()
    private val users = FakeUserRepository()
    private val store = BlockedUsersStore()
    private val names = MutableStateFlow<String?>(null)

    private fun entry(name: String) = UserSummary(username = name)

    private fun page(vararg entries: UserSummary) =
        ApiResult.Ok(Page(page = 1, limit = 50, pages = 1, total = entries.size, embedded = Embedded(entries.toList())))


    private val scope = CoroutineScope(dispatcher + Job())

    @AfterTest
    fun tearDown() = scope.cancel()

    private fun sync() = BlockedUsersSync(store, names, users, scope).start()

    @Test
    fun aLoginLoadsTheFirstPageOfTheListIntoTheStore() = runTest(dispatcher) {
        users.blockedPages[1] = page(entry("troll"), entry("Spamer"))
        sync()
        names.value = "kasia"
        advanceUntilIdle()
        assertTrue(store.isBlocked("troll"))
        assertTrue(store.isBlocked("spamer"))
        assertEquals(listOf("blocked:1"), users.calls)
    }

    private fun pageOf(number: Int, pages: Int, vararg entries: UserSummary) =
        ApiResult.Ok(Page(page = number, limit = 50, pages = pages, total = 100, embedded = Embedded(entries.toList())))

    @Test
    fun everyPageOfTheListIsLoadedAndOnlyThenItIsFullyLoaded() = runTest(dispatcher) {
        users.blockedPages[1] = pageOf(1, 2, entry("troll"))
        users.blockedPages[2] = pageOf(2, 2, entry("spamer"))
        sync()
        names.value = "kasia"
        advanceUntilIdle()
        assertEquals(setOf("troll", "spamer"), store.names.value)
        assertEquals(listOf("blocked:1", "blocked:2"), users.calls)
        assertTrue(store.fullyLoaded.value)
    }

    @Test
    fun aFailedLaterPageLeavesTheListNotFullyLoaded() = runTest(dispatcher) {
        users.blockedPages[1] = pageOf(1, 2, entry("troll"))
        users.blockedPages[2] = ApiResult.Err(ApiError.Server(500))
        sync()
        names.value = "kasia"
        advanceUntilIdle()
        assertTrue(store.isBlocked("troll"), "what was read is kept")
        assertFalse(store.fullyLoaded.value)
    }

    @Test
    fun aFailedFirstPageAndAGuestAreNeverFullyLoaded() = runTest(dispatcher) {
        users.blockedPages[1] = ApiResult.Err(ApiError.Server(500))
        sync()
        advanceUntilIdle()
        assertFalse(store.fullyLoaded.value)
        names.value = "kasia"
        advanceUntilIdle()
        assertFalse(store.fullyLoaded.value)
    }

    @Test
    fun aLogoutMakesTheListUnknownAgain() = runTest(dispatcher) {
        users.blockedPages[1] = page(entry("troll"))
        sync()
        names.value = "kasia"
        advanceUntilIdle()
        assertTrue(store.fullyLoaded.value)
        names.value = null
        advanceUntilIdle()
        assertFalse(store.fullyLoaded.value)
    }

    @Test
    fun aGuestLoadsNothing() = runTest(dispatcher) {
        sync()
        advanceUntilIdle()
        assertTrue(users.calls.isEmpty())
        assertEquals(emptySet(), store.names.value)
    }

    @Test
    fun aFailedLoadChangesNothingAndSaysNothing() = runTest(dispatcher) {
        users.blockedPages[1] = ApiResult.Err(ApiError.Server(500))
        store.set("known", true)
        sync()
        advanceUntilIdle()
        names.value = "kasia"
        advanceUntilIdle()

        assertEquals(emptySet(), store.names.value)
    }

    @Test
    fun theViewersOwnNameIsNeverAdded() = runTest(dispatcher) {
        users.blockedPages[1] = page(entry("kasia"), entry("troll"), entry("KASIA"))
        sync()
        names.value = "kasia"
        advanceUntilIdle()
        assertEquals(setOf("troll"), store.names.value)
    }

    @Test
    fun aLogoutEmptiesTheStore() = runTest(dispatcher) {
        users.blockedPages[1] = page(entry("troll"))
        sync()
        names.value = "kasia"
        advanceUntilIdle()
        assertTrue(store.isBlocked("troll"))
        names.value = null
        advanceUntilIdle()
        assertEquals(emptySet(), store.names.value)
    }

    @Test
    fun aSwitchFromOneAccountToAnotherEmptiesTheStoreAndLoadsTheNewList() = runTest(dispatcher) {
        users.blockedPages[1] = page(entry("troll-of-a"))
        sync()
        names.value = "a"
        advanceUntilIdle()
        assertTrue(store.isBlocked("troll-of-a"))
        store.set("typed-by-a", true)
        users.blockedPages[1] = page(entry("troll-of-b"))
        names.value = "b"
        advanceUntilIdle()
        assertEquals(setOf("troll-of-b"), store.names.value, "nothing of account A survives")
        assertEquals(listOf("blocked:1", "blocked:1"), users.calls)
    }

    @Test
    fun theAnswerOfTheAccountThatLeftIsDroppedWhenItArrivesLate() = runTest(dispatcher) {
        val slow = SlowUsers(users)
        val s = BlockedUsersSync(store, names, slow, scope)
        s.start()
        names.value = "a"
        advanceUntilIdle()

        slow.pages += page(entry("troll-of-a"))
        slow.pages += page()
        names.value = "b"
        advanceUntilIdle()
        slow.release()
        advanceUntilIdle()
        assertEquals(emptySet(), store.names.value)
    }

    @Test
    fun aWriteStartedUnderAnEarlierGenerationIsDropped() {
        val generation = store.generation
        store.clear()
        store.setIfCurrent(generation, "late", true)
        assertFalse(store.isBlocked("late"))
        store.setIfCurrent(store.generation, "now", true)
        assertTrue(store.isBlocked("now"))
    }

    @Test
    fun theLoggedInNamesOfTheRealSessionFollowAccountToAccountAndLogout() = runTest(dispatcher) {
        val session = guestWhoCanLogIn(dispatcher)
        val seen = mutableListOf<String?>()
        val job = launch { session.loggedInNames().collect { seen += it } }
        advanceUntilIdle()
        session.login(Credentials(username = "kasia", password = "not-a-real-password"))
        advanceUntilIdle()
        session.login(Credentials(username = "ola", password = "not-a-real-password"))
        advanceUntilIdle()
        session.logout()
        advanceUntilIdle()
        job.cancel()
        assertEquals(listOf<String?>(null, "kasia", "ola", null), seen)
        assertNull(session.loggedInNames().first())
    }

    private class SlowUsers(private val rest: FakeUserRepository) : UserRepository by rest {
        val pages = mutableListOf<ApiResult<Page<UserSummary>>>()
        private val gate = CompletableDeferred<Unit>()
        private var calls = 0

        fun release() {
            gate.complete(Unit)
        }

        override suspend fun blockedUsers(page: Int, pageSize: Int): ApiResult<Page<UserSummary>> {
            val index = calls++

            if (index == 0) withContext(NonCancellable) { gate.await() }
            return pages.getOrNull(index) ?: ApiResult.Err(ApiError.NotFound)
        }
    }
}
