package pl.hejtownik.android.taglists

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.feed.FakeTagRepository
import pl.hejtownik.android.interact.FailureReason
import pl.hejtownik.android.interact.Relation
import pl.hejtownik.android.interact.RelationSubject
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.interact.WriteKind
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertIs

@OptIn(ExperimentalCoroutinesApi::class)
class TagListsViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val tags = FakeTagRepository()
    private val messages = SnackbarController()
    private var logins = 0

    private fun TagListsViewModel.rows(kind: TagListKind): List<String>? {
        val list = if (kind == TagListKind.Followed) state.value.followed else state.value.blocked
        return (list as? TagListState.Content)?.rows?.map { it.name }
    }

    @Test
    fun theFollowedListLoadsAtOnceAndTheBlockedOneWhenItIsFirstOpened() = runTest(dispatcher) {
        tags.followedPages[1] = tags.tagPage("kotlin", "android")
        tags.blockedPages[1] = tags.tagPage("polityka")
        val viewModel = TagListsViewModel(tags, loggedInSession(dispatcher), messages)
        advanceUntilIdle()
        assertEquals(listOf("kotlin", "android"), viewModel.rows(TagListKind.Followed))
        assertEquals(listOf("followed:1"), tags.detailCalls)
        viewModel.select(TagListKind.Blocked)
        viewModel.select(TagListKind.Followed)
        viewModel.select(TagListKind.Blocked)
        advanceUntilIdle()
        assertEquals(listOf("polityka"), viewModel.rows(TagListKind.Blocked))
        assertEquals(listOf("followed:1", "blocked:1"), tags.detailCalls, "each list is asked for once")
    }

    @Test
    fun aGuestSeesANoteAndNothingIsAsked() = runTest(dispatcher) {
        val viewModel = TagListsViewModel(tags, guestSession(dispatcher), messages)
        viewModel.select(TagListKind.Blocked)
        advanceUntilIdle()
        assertEquals(TagListState.LoggedOut, viewModel.state.value.followed)
        assertEquals(TagListState.LoggedOut, viewModel.state.value.blocked)
        assertEquals(emptyList(), tags.detailCalls)
    }

    @Test
    fun aFailureIsShownAndRetryAsksAgain() = runTest(dispatcher) {
        tags.followedPages[1] = ApiResult.Err(ApiError.Server(500))
        val viewModel = TagListsViewModel(tags, loggedInSession(dispatcher), messages)
        advanceUntilIdle()
        assertIs<TagListState.Failed>(viewModel.state.value.followed)
        tags.followedPages[1] = tags.tagPage("kotlin")
        viewModel.retry()
        advanceUntilIdle()
        assertEquals(listOf("kotlin"), viewModel.rows(TagListKind.Followed))
    }

    @Test
    fun theNextPageIsAppendedWithoutRepeatsAndAnEmptyPageEndsTheList() = runTest(dispatcher) {
        tags.followedPages[1] = tags.tagPage("a", "b", hasNext = true)
        tags.followedPages[2] = tags.tagPage("b", "c", number = 2, hasNext = true)
        tags.followedPages[3] = tags.tagPage(number = 3, hasNext = true)
        val viewModel = TagListsViewModel(tags, loggedInSession(dispatcher), messages)
        advanceUntilIdle()
        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals(listOf("a", "b", "c"), viewModel.rows(TagListKind.Followed))
        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals(false, (viewModel.state.value.followed as TagListState.Content).hasMore)
    }

    @Test
    fun takingAFollowBackRemovesTheRowOnceAndSaysSo() = runTest(dispatcher) {
        tags.followedPages[1] = tags.tagPage("kotlin", "android")
        val viewModel = TagListsViewModel(tags, loggedInSession(dispatcher), messages)
        advanceUntilIdle()
        viewModel.remove("kotlin") { logins++ }
        viewModel.remove("kotlin") { logins++ }
        advanceUntilIdle()
        assertEquals(listOf("followed:1", "unfollow:kotlin"), tags.detailCalls, "the second tap on a row under way sent nothing")
        assertEquals(listOf("android"), viewModel.rows(TagListKind.Followed))
        assertEquals(SnackbarText.RelationChanged(RelationSubject.Tag, Relation.Follow, added = false, name = "kotlin"), messages.current.value?.text)
    }

    @Test
    fun takingABlockBackUsesTheBlockEndpointAndAFailureKeepsTheRow() = runTest(dispatcher) {
        tags.blockedPages[1] = tags.tagPage("polityka", "wojna")
        val viewModel = TagListsViewModel(tags, loggedInSession(dispatcher), messages)
        viewModel.select(TagListKind.Blocked)
        advanceUntilIdle()
        tags.writeResult = ApiResult.Err(ApiError.Forbidden)
        viewModel.remove("polityka") { logins++ }
        advanceUntilIdle()
        assertEquals("unblock:polityka", tags.detailCalls.last())
        assertEquals(listOf("polityka", "wojna"), viewModel.rows(TagListKind.Blocked))
        assertEquals(false, (viewModel.state.value.blocked as TagListState.Content).rows.first().busy)
        assertEquals(SnackbarText.WriteFailed(WriteKind.UnblockTag, FailureReason.Forbidden, "polityka"), messages.current.value?.text)
        assertEquals(0, logins, "a 403 never reaches the login")
    }

    @Test
    fun aRefusedSessionOpensTheLoginAndKeepsTheRow() = runTest(dispatcher) {
        tags.followedPages[1] = tags.tagPage("kotlin")
        val viewModel = TagListsViewModel(tags, loggedInSession(dispatcher), messages)
        advanceUntilIdle()
        tags.writeResult = ApiResult.Err(ApiError.Unauthorized)
        viewModel.remove("kotlin") { logins++ }
        advanceUntilIdle()
        assertEquals(1, logins)
        assertEquals(listOf("kotlin"), viewModel.rows(TagListKind.Followed))
        assertNull(messages.current.value)
    }
}
