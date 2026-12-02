package pl.hejtownik.android.notifications

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import pl.hejtownik.android.messages.UnreadMessagesStore
import pl.hejtownik.android.profile.FakeUserRepository
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.model.Account
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class UnreadCountRefresherTest {

    private val dispatcher = StandardTestDispatcher()
    private val users = FakeUserRepository()
    private val store = UnreadNotificationsStore()
    private val viewer = ViewerStore()
    private var user: String? = "kasia"
    private val unreadMessages = UnreadMessagesStore()
    private val refresher = UnreadCountRefresher(users, store, viewer, currentUser = { user }, unreadMessages = unreadMessages)

    @Test
    fun anAnswerThatArrivesAfterTheLogoutDoesNotRefillTheNameTheBannerOrTheBadge() = runTest(dispatcher) {
        users.account = ApiResult.Ok(Account(username = "kasia", numUnreadNotifications = 5))
        users.meGate = CompletableDeferred()
        backgroundScope.launch { refresher.refresh() }
        runCurrent()
        assertEquals(listOf("me"), users.calls, "the request is in flight")

        user = null
        users.meGate!!.complete(Unit)
        advanceUntilIdle()

        assertNull(viewer.username.value)
        assertNull(viewer.account.value)
        assertEquals(0, store.count.value)
    }

    @Test
    fun anAnswerForAnotherAccountThanTheOneNowLoggedInIsDropped() = runTest(dispatcher) {
        users.account = ApiResult.Ok(Account(username = "kasia", numUnreadNotifications = 5))
        users.meGate = CompletableDeferred()
        backgroundScope.launch { refresher.refresh() }
        runCurrent()

        user = "jan"
        users.meGate!!.complete(Unit)
        advanceUntilIdle()

        assertNull(viewer.account.value)
        assertEquals(0, store.count.value)
    }

    @Test
    fun anAnswerForTheSameSessionIsApplied() = runTest(dispatcher) {
        users.account = ApiResult.Ok(Account(username = "kasia", numUnreadNotifications = 5))
        refresher.refresh()
        assertEquals("kasia", viewer.account.value?.username)
        assertEquals(5, store.count.value)
    }

    @Test
    fun oneAnswerSetsBothCountsTheNotificationsAndTheConversations() = runTest(dispatcher) {
        users.account = ApiResult.Ok(Account(username = "kasia", numUnreadNotifications = 5, numUnreadConversations = 3))
        refresher.refresh()
        assertEquals(5, store.count.value)
        assertEquals(3, unreadMessages.count.value)
        assertEquals(listOf("me"), users.calls, "one request feeds both badges")
    }

    @Test
    fun aFailedAnswerLeavesTheConversationCountAsItWas() = runTest(dispatcher) {
        unreadMessages.set(4)
        users.account = ApiResult.Err(pl.hejtownik.core.api.ApiError.Server(503))
        refresher.refresh()
        assertEquals(4, unreadMessages.count.value)
    }

    @Test
    fun anAnswerForAnotherAccountDoesNotTouchTheConversationCount() = runTest(dispatcher) {
        users.account = ApiResult.Ok(Account(username = "kasia", numUnreadConversations = 9))
        users.meGate = CompletableDeferred()
        backgroundScope.launch { refresher.refresh() }
        runCurrent()
        user = "jan"
        users.meGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(0, unreadMessages.count.value)
    }
}
