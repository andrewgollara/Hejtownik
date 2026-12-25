package pl.hejtownik.android.detail

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.notifications.NotificationsViewModel
import pl.hejtownik.android.notifications.TestNotificationStrings
import pl.hejtownik.android.notifications.testNotification
import pl.hejtownik.core.repo.NotificationScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.interact.InteractionHarness
import pl.hejtownik.android.notifications.FakeNotificationRepository
import pl.hejtownik.android.notifications.UnreadCountRefresher
import pl.hejtownik.android.notifications.UnreadNotificationsStore
import pl.hejtownik.android.profile.FakeUserRepository
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.editor.KnownPeople
import pl.hejtownik.android.useractions.BlockedUsersStore
import pl.hejtownik.core.model.Account
import pl.hejtownik.android.interact.SnackbarActionLabel
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.feed.TestFeedStrings
import pl.hejtownik.android.feed.TestNow
import pl.hejtownik.android.feed.postImage
import pl.hejtownik.android.feed.testPost
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.model.Comment
import pl.hejtownik.core.model.threadSize
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.repo.CommentOrder
import pl.hejtownik.designsystem.component.CommentUi
import java.io.IOException
import java.time.ZoneId
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class PostDetailViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }



    private val slug = "ala-ma-kota"

    private var now: Instant = TestNow
    private val clock = object : Clock {
        override fun now(): Instant = now
    }

    private val accountReads = FakeUserRepository()
    private val unreadStore = UnreadNotificationsStore().apply { set(5) }
    private val unreadCount = UnreadCountRefresher(accountReads, unreadStore, ViewerStore())

    private fun viewModel(
        repo: FakeDetailRepository,
        session: SessionManager,
        handle: SavedStateHandle = SavedStateHandle(),
        harness: InteractionHarness = InteractionHarness(dispatcher, repo, session),
        notifications: FakeNotificationRepository = FakeNotificationRepository(),
        fromNotification: Boolean = false,
        blocked: BlockedUsersStore = BlockedUsersStore(),
        knownPeople: KnownPeople = KnownPeople(),
    ) = PostDetailViewModel(
        unreadCount = unreadCount,
        applicationScope = CoroutineScope(dispatcher + SupervisorJob()),
        slug = slug,
        fromNotification = fromNotification,
        posts = repo,
        notifications = notifications,
        sessionManager = session,
        interactions = harness.interactions,
        strings = TestFeedStrings,
        savedState = handle,
        clock = clock,
        zone = { ZoneId.of("Europe/Warsaw") },
        blocked = blocked,
        knownPeople = knownPeople,
    )

    private fun post(base: Post = testPost(slug = slug, title = "Ala ma kota", content = "Treść **posta**")): Post = base

    private fun repoWith(post: Post = post(), configure: FakeDetailRepository.() -> Unit = {}) =
        FakeDetailRepository().apply {
            this.post = ApiResult.Ok(post)
            configure()
        }

    private val PostDetailViewModel.current get() = state.value

    private fun PostDetailViewModel.commentIds() = current.comments.items.map { it.id }

    private fun List<CommentUi>.everyId(): List<String> = flatMap { listOf(it.id) + it.replies.everyId() }

    private fun commentsOf(vararg ids: String) = ids.map { testComment(it) }.toTypedArray()



    @Test
    fun startsLoadingThenShowsThePostAndItsComments() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1", "c2")) }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        viewModel.state.test {
            val initial = awaitItem()
            assertEquals(PostLoadState.Loading, initial.loadState)
            assertNull(initial.post)
            assertEquals(CommentsFetch.Loading, initial.comments.fetch)
            var latest = initial
            while (latest.loadState != PostLoadState.Content || latest.comments.fetch != CommentsFetch.Loaded) latest = awaitItem()
            assertEquals("Ala ma kota", latest.post?.title)
            assertEquals(listOf("c1", "c2"), latest.comments.items.map { it.id })
            assertEquals(CommentsSection.Content, latest.commentsSection)
            assertFalse(latest.refreshing)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun theSlugIsPartOfTheState() = runTest(dispatcher) {
        assertEquals(slug, viewModel(repoWith(), guestSession(dispatcher)).current.slug)
    }

    @Test
    fun theFirstPageOfCommentsAndThePostAreRequestedTogetherNotOneAfterTheOther() = runTest(dispatcher) {
        val repo = repoWith {
            postGate = CompletableDeferred()
            commentsGate = CompletableDeferred()
        }
        viewModel(repo, guestSession(dispatcher))
        runCurrent()

        assertEquals(listOf(slug), repo.postCalls)
        assertEquals(listOf(CommentsCall(slug, page = 1, order = CommentOrder.Oldest, pageSize = 100)), repo.commentCalls)
    }

    @Test
    fun theCommentsMayArriveBeforeThePostAndTheOtherWayRound() = runTest(dispatcher) {
        val repo = repoWith {
            serve(CommentOrder.Oldest, 1, *commentsOf("c1"))
            postGate = CompletableDeferred()
        }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        runCurrent()
        assertEquals(PostLoadState.Loading, viewModel.current.loadState, "the post is still on its way")
        assertEquals(listOf("c1"), viewModel.commentIds(), "its comments are already here")
        repo.postGate!!.complete(Unit)
        runCurrent()
        assertEquals(PostLoadState.Content, viewModel.current.loadState)
    }

    @Test
    fun thePostIsMappedForTheScreenWithTheViewersFlags() = runTest(dispatcher) {
        val viewModel = viewModel(repoWith(post(base = testPost(slug = slug, numLikes = 7, isLiked = true, numComments = 3))), guestSession(dispatcher))
        advanceUntilIdle()
        val ui = viewModel.current.post
        assertEquals(7, ui?.likeCount)
        assertEquals(true, ui?.liked)
        assertEquals(3, ui?.commentCount)
    }



    @Test
    fun aMissingPostIsNotFoundNotAnError() = runTest(dispatcher) {
        val repo = FakeDetailRepository().apply { post = ApiResult.Err(ApiError.NotFound) }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        assertEquals(PostLoadState.NotFound, viewModel.current.loadState)
        assertNull(viewModel.current.post)
    }

    @Test
    fun aFailedPostIsAnErrorOfTheRightKind() = runTest(dispatcher) {
        val cases = mapOf(
            ApiError.Network(IOException("offline")) to FeedError.Network,
            ApiError.RateLimited(retryAfter = null) to FeedError.RateLimited,
            ApiError.Server(503) to FeedError.Server,
            ApiError.Decoding("/posts/x", "bad") to FeedError.Decoding,
            ApiError.Unauthorized to FeedError.Unauthorized,
            ApiError.Forbidden to FeedError.Forbidden,
        )
        for ((error, kind) in cases) {
            val repo = FakeDetailRepository().apply { post = ApiResult.Err(error) }
            val viewModel = viewModel(repo, guestSession(dispatcher))
            advanceUntilIdle()
            assertEquals(PostLoadState.Error(kind), viewModel.current.loadState, "for $error")
        }
    }

    @Test
    fun retryAfterAFailedPostLoadsEverythingAgain() = runTest(dispatcher) {
        val repo = FakeDetailRepository().apply {
            post = ApiResult.Err(ApiError.Network(IOException("offline")))
            serve(CommentOrder.Oldest, 1, *commentsOf("c1"))
        }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        assertEquals(PostLoadState.Error(FeedError.Network), viewModel.current.loadState)

        repo.post = ApiResult.Ok(post())
        viewModel.state.test {
            awaitItem()
            viewModel.retry()
            assertEquals(PostLoadState.Loading, awaitItem().loadState, "the skeleton comes back")
            var latest = awaitItem()
            while (latest.loadState != PostLoadState.Content) latest = awaitItem()
            assertEquals("Ala ma kota", latest.post?.title)
            cancelAndIgnoreRemainingEvents()
        }
        advanceUntilIdle()
        assertEquals(2, repo.postCalls.size)
        assertEquals(listOf("c1"), viewModel.commentIds())
    }

    @Test
    fun theTwoRequestsFailIndependently() = runTest(dispatcher) {
        val repo = repoWith { commentsFailure = ApiError.Server(500) }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()

        assertEquals(PostLoadState.Content, viewModel.current.loadState)
        assertEquals(CommentsFetch.Failed(FeedError.Server), viewModel.current.comments.fetch)
        assertEquals(CommentsSection.Error(FeedError.Server), viewModel.current.commentsSection)

        repo.commentsFailure = null
        repo.serve(CommentOrder.Oldest, 1, *commentsOf("c1"))
        viewModel.retry()
        advanceUntilIdle()
        assertEquals(CommentsSection.Content, viewModel.current.commentsSection)
        assertEquals(1, repo.postCalls.size, "retrying the comments does not reload the post")
    }



    @Test
    fun noCommentsIsTheEmptyState() = runTest(dispatcher) {
        val viewModel = viewModel(repoWith(), guestSession(dispatcher))
        advanceUntilIdle()
        assertEquals(CommentsSection.Empty, viewModel.current.commentsSection)
        assertTrue(viewModel.current.comments.endReached)
    }

    @Test
    fun aPostWithCommentsSwitchedOffSaysSoInsteadOfNoCommentsYet() = runTest(dispatcher) {
        val viewModel = viewModel(repoWith(post(base = testPost(slug = slug, commentsEnabled = false))), guestSession(dispatcher))
        advanceUntilIdle()
        assertEquals(CommentsSection.Disabled, viewModel.current.commentsSection)
        assertEquals(false, viewModel.current.post?.commentsEnabled)
    }

    @Test
    fun commentsThatExistStayVisibleEvenWhenNewOnesAreSwitchedOff() = runTest(dispatcher) {
        val repo = repoWith(post(base = testPost(slug = slug, commentsEnabled = false))) { serve(CommentOrder.Oldest, 1, *commentsOf("c1")) }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        assertEquals(CommentsSection.Content, viewModel.current.commentsSection)
    }

    @Test
    fun aCommentsFailureOnAPostWithCommentsSwitchedOffIsNoError() = runTest(dispatcher) {
        val repo = repoWith(post(base = testPost(slug = slug, commentsEnabled = false))) { commentsFailure = ApiError.NotFound }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        assertEquals(CommentsSection.Disabled, viewModel.current.commentsSection)
    }

    @Test
    fun repliesComeBackNestedAndAreMappedIntoTheTree() = runTest(dispatcher) {
        val repo = repoWith {
            serve(CommentOrder.Oldest, 1, testComment("a", testComment("a1", testComment("a1a")), testComment("a2")), testComment("b"))
        }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        val items = viewModel.current.comments.items
        assertEquals(listOf("a", "b"), items.map { it.id })
        assertEquals(listOf("a", "a1", "a1a", "a2", "b"), items.everyId())
        assertEquals(3, items.first().replyCount)
    }



    @Test
    fun theAuthorsOnScreenAreRememberedForSuggestionsButNeverABlockedOne() = runTest(dispatcher) {
        val blocked = BlockedUsersStore().also { it.set("Troll", true) }
        val known = KnownPeople()
        val repo = repoWith {
            serve(
                CommentOrder.Oldest, 1,
                testComment("t1", testComment("r1", author = "ola"), author = "troll"),
                testComment("k1", author = "kasia"),
            )
        }
        viewModel(repo, guestSession(dispatcher), blocked = blocked, knownPeople = known)
        advanceUntilIdle()
        assertTrue(known.matching("ola", 10).isNotEmpty())
        assertTrue(known.matching("kasia", 10).isNotEmpty())
        assertTrue(known.matching("tro", 10).isEmpty(), "a blocked author is never noted")
    }

    @Test
    fun aBlockedPostAuthorIsNotRemembered() = runTest(dispatcher) {
        val blocked = BlockedUsersStore()
        val base = post()
        blocked.set(base.author.username, true)
        val known = KnownPeople()
        viewModel(repoWith(base), guestSession(dispatcher), blocked = blocked, knownPeople = known)
        advanceUntilIdle()
        assertTrue(known.matching(base.author.username.take(3), 10).isEmpty())
    }



    @Test
    fun aBlockedAuthorsCommentIsHiddenOnTheFirstPageAndItsReplyIsKept() = runTest(dispatcher) {
        val blocked = BlockedUsersStore().also { it.set("Troll", true) }
        val repo = repoWith {
            serve(
                CommentOrder.Oldest, 1,
                testComment("t1", testComment("r1", author = "ola"), author = "troll"),
                testComment("k1", author = "kasia"),
            )
        }
        val viewModel = viewModel(repo, guestSession(dispatcher), blocked = blocked)
        advanceUntilIdle()

        assertEquals(listOf("r1", "k1"), viewModel.commentIds())
    }

    @Test
    fun aBlockedAuthorsCommentOnALaterPageIsHiddenToo() = runTest(dispatcher) {
        val blocked = BlockedUsersStore().also { it.set("troll", true) }
        val repo = repoWith {
            totalPages = 3
            serve(CommentOrder.Oldest, 1, testComment("a", author = "kasia"))
            serve(CommentOrder.Oldest, 2, testComment("t2", testComment("r2", author = "ola"), author = "TROLL"), testComment("b", author = "kasia"))
        }
        val viewModel = viewModel(repo, guestSession(dispatcher), blocked = blocked)
        advanceUntilIdle()
        viewModel.loadMoreComments()
        advanceUntilIdle()
        assertEquals(listOf("a", "r2", "b"), viewModel.commentIds())
    }

    @Test
    fun nobodyIsHiddenWhenNobodyIsBlocked() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, testComment("t1", author = "troll")) }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        assertEquals(listOf("t1"), viewModel.commentIds())
    }



    @Test
    fun loadMoreAppendsTheNextPage() = runTest(dispatcher) {
        val repo = repoWith {
            totalPages = 3
            serve(CommentOrder.Oldest, 1, *commentsOf("a", "b"))
            serve(CommentOrder.Oldest, 2, *commentsOf("c", "d"))
        }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        assertFalse(viewModel.current.comments.endReached)

        repo.commentsGate = CompletableDeferred()
        viewModel.loadMoreComments()
        runCurrent()
        assertTrue(viewModel.current.comments.appending)
        assertEquals(listOf("a", "b"), viewModel.commentIds(), "the page is not in yet")
        repo.commentsGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("a", "b", "c", "d"), viewModel.commentIds())
        assertFalse(viewModel.current.comments.appending)
        assertEquals(listOf(1, 2), repo.commentCalls.map { it.page })
    }

    @Test
    fun anEmptyPageEndsTheListEvenWhenTheServerStillPromisesMore() = runTest(dispatcher) {

        val repo = repoWith {
            totalPages = 9
            serve(CommentOrder.Oldest, 1, *commentsOf("a"))
        }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        assertFalse(viewModel.current.comments.endReached)

        viewModel.loadMoreComments()
        advanceUntilIdle()
        assertTrue(viewModel.current.comments.endReached)
        assertEquals(listOf("a"), viewModel.commentIds())

        viewModel.loadMoreComments()
        advanceUntilIdle()
        assertEquals(2, repo.commentCalls.size, "once the list has ended nothing more is asked")
    }

    @Test
    fun theLastPageTheServerNamesEndsTheList() = runTest(dispatcher) {
        val repo = repoWith {
            totalPages = 2
            serve(CommentOrder.Oldest, 1, *commentsOf("a"))
            serve(CommentOrder.Oldest, 2, *commentsOf("b"))
        }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        viewModel.loadMoreComments()
        advanceUntilIdle()
        assertTrue(viewModel.current.comments.endReached)
        viewModel.loadMoreComments()
        advanceUntilIdle()
        assertEquals(2, repo.commentCalls.size)
    }

    @Test
    fun aFirstPageThatIsTheOnlyOneNeverAsksForMore() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("a")) }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        assertTrue(viewModel.current.comments.endReached)
        viewModel.loadMoreComments()
        advanceUntilIdle()
        assertEquals(1, repo.commentCalls.size)
    }

    @Test
    fun commentsAlreadyShownAreDroppedWhenALaterPageRepeatsThem() = runTest(dispatcher) {
        val repo = repoWith {
            totalPages = 5
            serve(CommentOrder.Oldest, 1, *commentsOf("a", "b"))
            serve(CommentOrder.Oldest, 2, *commentsOf("b", "c"))
        }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        viewModel.loadMoreComments()
        advanceUntilIdle()
        assertEquals(listOf("a", "b", "c"), viewModel.commentIds())
    }

    @Test
    fun aRepeatedReplyIsDroppedToo() = runTest(dispatcher) {
        val repo = repoWith {
            totalPages = 5
            serve(CommentOrder.Oldest, 1, testComment("a", testComment("a1")))
            serve(CommentOrder.Oldest, 2, testComment("c", testComment("a1")))
        }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        viewModel.loadMoreComments()
        advanceUntilIdle()
        assertEquals(listOf("a", "a1", "c"), viewModel.current.comments.items.everyId())
    }

    @Test
    fun loadMoreIsSafeToCallOnEveryScrollEvent() = runTest(dispatcher) {
        val repo = repoWith {
            totalPages = 3
            serve(CommentOrder.Oldest, 1, *commentsOf("a"))
            serve(CommentOrder.Oldest, 2, *commentsOf("b"))
        }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        repo.commentsGate = CompletableDeferred()
        viewModel.loadMoreComments()
        viewModel.loadMoreComments()
        viewModel.loadMoreComments()
        runCurrent()
        assertEquals(2, repo.commentCalls.size, "one page request in flight, however often it is asked")
        repo.commentsGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), viewModel.commentIds())
    }

    @Test
    fun nothingIsAppendedBeforeTheFirstPageIsIn() = runTest(dispatcher) {
        val repo = repoWith { commentsGate = CompletableDeferred() }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        runCurrent()
        viewModel.loadMoreComments()
        runCurrent()
        assertEquals(1, repo.commentCalls.size)
    }

    @Test
    fun aFailedNextPageKeepsTheCommentsAndWaitsForRetry() = runTest(dispatcher) {
        val repo = repoWith {
            totalPages = 3
            serve(CommentOrder.Oldest, 1, *commentsOf("a"))
            serve(CommentOrder.Oldest, 2, *commentsOf("b"))
        }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        repo.commentsFailure = ApiError.Server(500)
        viewModel.loadMoreComments()
        advanceUntilIdle()
        assertEquals(FeedError.Server, viewModel.current.comments.appendError)
        assertEquals(listOf("a"), viewModel.commentIds())
        assertEquals(CommentsSection.Content, viewModel.current.commentsSection)

        viewModel.loadMoreComments()
        advanceUntilIdle()
        assertEquals(2, repo.commentCalls.size, "it keeps quiet until the person asks again")

        repo.commentsFailure = null
        viewModel.retry()
        advanceUntilIdle()
        assertNull(viewModel.current.comments.appendError)
        assertEquals(listOf("a", "b"), viewModel.commentIds())
    }



    @Test
    fun theDefaultOrderIsOldestFirst() = runTest(dispatcher) {
        assertEquals(CommentOrder.Oldest, viewModel(repoWith(), guestSession(dispatcher)).current.order)
    }

    @Test
    fun changingTheOrderStartsOverFromTheFirstPage() = runTest(dispatcher) {
        val repo = repoWith {
            totalPages = 3
            serve(CommentOrder.Oldest, 1, *commentsOf("o1", "o2"))
            serve(CommentOrder.Oldest, 2, *commentsOf("o3"))
            serve(CommentOrder.Newest, 1, *commentsOf("n1", "n2"))
        }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        viewModel.loadMoreComments()
        advanceUntilIdle()
        assertEquals(listOf("o1", "o2", "o3"), viewModel.commentIds())

        viewModel.setOrder(CommentOrder.Newest)
        assertEquals(CommentOrder.Newest, viewModel.current.order)
        assertTrue(viewModel.current.comments.items.isEmpty(), "the old order's comments are gone at once")
        assertEquals(CommentsSection.Loading, viewModel.current.commentsSection)
        advanceUntilIdle()
        assertEquals(listOf("n1", "n2"), viewModel.commentIds())
        assertEquals(CommentsCall(slug, 1, CommentOrder.Newest, 100), repo.commentCalls.last())
        assertEquals(1, repo.postCalls.size, "the post itself is not asked for again")
    }

    @Test
    fun theSameCommentsMayAppearAgainUnderANewOrder() = runTest(dispatcher) {
        val repo = repoWith {
            serve(CommentOrder.Oldest, 1, *commentsOf("a", "b"))
            serve(CommentOrder.MostLiked, 1, *commentsOf("b", "a"))
        }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        viewModel.setOrder(CommentOrder.MostLiked)
        advanceUntilIdle()
        assertEquals(listOf("b", "a"), viewModel.commentIds(), "the de-duplication starts afresh with the new order")
    }

    @Test
    fun theAnswerToTheOldOrderIsDroppedEvenIfItsRequestCouldNotBeCancelled() = runTest(dispatcher) {
        val repo = repoWith {
            ignoreCancellation = true
            commentsGate = CompletableDeferred()
            serve(CommentOrder.Oldest, 1, *commentsOf("old"))
            serve(CommentOrder.Newest, 1, *commentsOf("new"))
        }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        runCurrent()
        val oldGate = repo.commentsGate!!
        repo.commentsGate = CompletableDeferred()
        viewModel.setOrder(CommentOrder.Newest)
        runCurrent()
        repo.commentsGate!!.complete(Unit)
        runCurrent()
        assertEquals(listOf("new"), viewModel.commentIds())
        oldGate.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("new"), viewModel.commentIds(), "a late answer never lands in a list it no longer belongs to")
    }

    @Test
    fun theOrderIsSavedAndRestoredWithTheScreen() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val repo = repoWith {
            serve(CommentOrder.Oldest, 1, *commentsOf("o1"))
            serve(CommentOrder.MostLiked, 1, *commentsOf("m1"))
        }
        val first = viewModel(repo, guestSession(dispatcher), handle)
        advanceUntilIdle()
        first.setOrder(CommentOrder.MostLiked)
        advanceUntilIdle()


        val restored = viewModel(repo, guestSession(dispatcher), handle)
        assertEquals(CommentOrder.MostLiked, restored.current.order)
        advanceUntilIdle()
        assertEquals(listOf("m1"), restored.commentIds())
        assertEquals(CommentOrder.MostLiked, repo.commentCalls.last().order)
    }

    @Test
    fun settingTheCurrentOrderAgainDoesNothing() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("a")) }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        viewModel.setOrder(CommentOrder.Oldest)
        advanceUntilIdle()
        assertEquals(1, repo.commentCalls.size)
    }



    @Test
    fun refreshKeepsWhatIsOnScreenUntilTheNewAnswerComesAndThenReplacesIt() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("a")) }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()

        repo.post = ApiResult.Ok(post(base = testPost(slug = slug, title = "Nowy tytuł", content = "Nowa treść")))
        repo.serve(CommentOrder.Oldest, 1, *commentsOf("a", "z"))
        repo.postGate = CompletableDeferred()
        viewModel.refresh()
        runCurrent()
        assertTrue(viewModel.current.refreshing)
        assertEquals("Ala ma kota", viewModel.current.post?.title, "the old post stays under the indicator")
        assertEquals(PostLoadState.Content, viewModel.current.loadState)

        repo.postGate!!.complete(Unit)
        advanceUntilIdle()
        assertFalse(viewModel.current.refreshing)
        assertEquals("Nowy tytuł", viewModel.current.post?.title)
        assertEquals(listOf("a", "z"), viewModel.commentIds())
    }

    @Test
    fun aFailedRefreshLeavesTheScreenAloneAndSaysSo() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("a")) }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        repo.post = ApiResult.Err(ApiError.Network(IOException("offline")))
        viewModel.refresh()
        advanceUntilIdle()
        assertFalse(viewModel.current.refreshing)
        assertEquals(PostLoadState.Content, viewModel.current.loadState)
        assertEquals("Ala ma kota", viewModel.current.post?.title)
        assertEquals(FeedError.Network, viewModel.current.refreshError)

        repo.post = ApiResult.Ok(post())
        viewModel.retry()
        advanceUntilIdle()
        assertNull(viewModel.current.refreshError)
    }

    @Test
    fun aRefreshThatFindsThePostGoneShowsNotFound() = runTest(dispatcher) {
        val repo = repoWith()
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        repo.post = ApiResult.Err(ApiError.NotFound)
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(PostLoadState.NotFound, viewModel.current.loadState)
        assertFalse(viewModel.current.refreshing)
    }

    @Test
    fun refreshWhileLoadingIsIgnored() = runTest(dispatcher) {
        val repo = repoWith { postGate = CompletableDeferred() }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        runCurrent()
        viewModel.refresh()
        runCurrent()
        assertEquals(1, repo.postCalls.size)
    }

    @Test
    fun theAnswerToARefreshIsDroppedWhenAnOrderChangeOvertookItEvenIfItsRequestCouldNotBeCancelled() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("a")) }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()


        repo.ignoreCancellation = true
        repo.post = ApiResult.Ok(post(base = testPost(slug = slug, title = "Po odświeżeniu")))
        repo.serve(CommentOrder.Oldest, 1, *commentsOf("stale"))
        repo.serve(CommentOrder.Newest, 1, *commentsOf("fresh"))
        val slow = CompletableDeferred<Unit>()
        repo.postGate = slow
        repo.commentsGate = slow
        viewModel.refresh()
        runCurrent()
        repo.postGate = null
        repo.commentsGate = null
        viewModel.setOrder(CommentOrder.Newest)
        advanceUntilIdle()
        assertEquals(listOf("fresh"), viewModel.commentIds())
        assertTrue(viewModel.current.refreshing, "the post half of the refresh is still out")

        slow.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("fresh"), viewModel.commentIds(), "the refresh's comments never replace the new order's")
        assertEquals("Po odświeżeniu", viewModel.current.post?.title, "the post answer was not superseded and is shown")
        assertFalse(viewModel.current.refreshing)
    }

    @Test
    fun aSecondRefreshWhileOneIsOutIsIgnored() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("a")) }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        repo.postGate = CompletableDeferred()
        viewModel.refresh()
        runCurrent()
        viewModel.refresh()
        runCurrent()
        assertEquals(2, repo.postCalls.size, "the first load and one refresh")
    }

    @Test
    fun pullingOnTheErrorScreenReloadsLikeRetry() = runTest(dispatcher) {
        val repo = FakeDetailRepository().apply { post = ApiResult.Err(ApiError.Server(500)) }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        assertEquals(PostLoadState.Error(FeedError.Server), viewModel.current.loadState)
        repo.post = ApiResult.Ok(post())
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(PostLoadState.Content, viewModel.current.loadState)
        assertFalse(viewModel.current.refreshing)
    }



    @Test
    fun threadsAreOpenUntilTheyAreCollapsed() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, testComment("a", testComment("a1"))) }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        assertEquals(emptySet(), viewModel.current.collapsed)
        viewModel.toggleCollapsed("a")
        assertEquals(setOf("a"), viewModel.current.collapsed)
        viewModel.toggleCollapsed("a")
        assertEquals(emptySet(), viewModel.current.collapsed)
    }

    @Test
    fun collapsedThreadsAreSavedAndComeBackWithTheScreen() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val repo = repoWith { serve(CommentOrder.Oldest, 1, testComment("a", testComment("a1")), testComment("b")) }
        val first = viewModel(repo, guestSession(dispatcher), handle)
        advanceUntilIdle()
        first.toggleCollapsed("a")
        first.toggleCollapsed("b")

        val restored = viewModel(repo, guestSession(dispatcher), handle)
        assertEquals(setOf("a", "b"), restored.current.collapsed)
    }

    @Test
    fun collapsedThreadsSurviveARefreshAndAnOrderChange() = runTest(dispatcher) {
        val repo = repoWith {
            serve(CommentOrder.Oldest, 1, testComment("a", testComment("a1")))
            serve(CommentOrder.Newest, 1, testComment("a", testComment("a1")))
        }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        viewModel.toggleCollapsed("a")
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.setOrder(CommentOrder.Newest)
        advanceUntilIdle()
        assertEquals(setOf("a"), viewModel.current.collapsed)
    }

    @Test
    fun garbageInTheSavedStateIsIgnored() = runTest(dispatcher) {
        val handle = SavedStateHandle().apply {
            set("detail_order", "NoSuchOrder")
            set("detail_collapsed", arrayListOf("a", 42, null))
            set("detail_revealed", "yes")
        }
        val viewModel = viewModel(repoWith(), guestSession(dispatcher), handle)
        assertEquals(CommentOrder.Oldest, viewModel.current.order)
        assertEquals(setOf("a"), viewModel.current.collapsed)
    }



    @Test
    fun aGuestWhoLikesThePostIsSentToTheLoginAndNothingIsSent() = runTest(dispatcher) {
        val repo = repoWith()
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        var asked = 0
        viewModel.toggleLike(wantsLiked = true, onRequireLogin = { asked++ })
        advanceUntilIdle()
        assertEquals(1, asked)
        assertEquals(emptyList(), repo.writeCalls)
        assertEquals(false, viewModel.current.post?.liked)
    }

    @Test
    fun aGuestWhoLikesACommentIsSentToTheLoginAndNothingIsSent() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("a")) }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        var asked = 0
        viewModel.toggleCommentLike("a", wantsLiked = true, onRequireLogin = { asked++ })
        advanceUntilIdle()
        assertEquals(1, asked)
        assertEquals(emptyList(), repo.writeCalls)
        assertFalse(viewModel.current.comments.items.single().liked)
    }

    @Test
    fun aLoggedInLikeIsShownAtOnceAndSent() = runTest(dispatcher) {
        val repo = repoWith(post(base = testPost(slug = slug, numLikes = 3))) { writeGate = CompletableDeferred() }
        val viewModel = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        viewModel.toggleLike(wantsLiked = true, onRequireLogin = { error("a logged-in user is never sent to the login") })
        assertEquals(true, viewModel.current.post?.liked, "optimistic")
        assertEquals(4, viewModel.current.post?.likeCount)
        runCurrent()
        assertEquals(listOf("like:$slug"), repo.writeCalls)
        repo.writeGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(true, viewModel.current.post?.liked)
        assertEquals(4, viewModel.current.post?.likeCount)
    }

    @Test
    fun aRefusedPostLikeIsPutBack() = runTest(dispatcher) {
        val repo = repoWith(post(base = testPost(slug = slug, numLikes = 3))) { writeResult = ApiResult.Err(ApiError.Server(500)) }
        val viewModel = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        viewModel.toggleLike(wantsLiked = true, onRequireLogin = {})
        advanceUntilIdle()
        assertEquals(false, viewModel.current.post?.liked)
        assertEquals(3, viewModel.current.post?.likeCount)
    }

    @Test
    fun unlikingASendsADelete() = runTest(dispatcher) {
        val repo = repoWith(post(base = testPost(slug = slug, numLikes = 3, isLiked = true)))
        val viewModel = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        viewModel.toggleLike(wantsLiked = false, onRequireLogin = {})
        advanceUntilIdle()
        assertEquals(listOf("unlike:$slug"), repo.writeCalls)
        assertEquals(false, viewModel.current.post?.liked)
        assertEquals(2, viewModel.current.post?.likeCount)
    }

    @Test
    fun theServerAlreadyHoldingTheWantedLikeIsNotAFailure() = runTest(dispatcher) {
        val liked = repoWith(post(base = testPost(slug = slug, numLikes = 3))) { writeResult = ApiResult.Err(ApiError.Conflict) }
        val viewModel = viewModel(liked, loggedInSession(dispatcher))
        advanceUntilIdle()
        viewModel.toggleLike(wantsLiked = true, onRequireLogin = {})
        advanceUntilIdle()
        assertEquals(true, viewModel.current.post?.liked, "Conflict on like: it was liked already")

        val unliked = repoWith(post(base = testPost(slug = slug, numLikes = 3, isLiked = true))) { writeResult = ApiResult.Err(ApiError.NotFound) }
        val other = viewModel(unliked, loggedInSession(dispatcher))
        advanceUntilIdle()
        other.toggleLike(wantsLiked = false, onRequireLogin = {})
        advanceUntilIdle()
        assertEquals(false, other.current.post?.liked, "NotFound on unlike: it was not liked")
    }

    @Test
    fun aSecondTapWhileTheFirstIsInFlightIsIgnored() = runTest(dispatcher) {
        val repo = repoWith { writeGate = CompletableDeferred() }
        val viewModel = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        viewModel.toggleLike(wantsLiked = true, onRequireLogin = {})
        viewModel.toggleLike(wantsLiked = false, onRequireLogin = {})
        runCurrent()
        assertEquals(listOf("like:$slug"), repo.writeCalls)
    }

    @Test
    fun aLoggedInCommentLikeIsOptimisticDeepInTheTreeAndRolledBackOnRefusal() = runTest(dispatcher) {
        val repo = repoWith {
            serve(CommentOrder.Oldest, 1, testComment("a", testComment("a1", testComment("a1a", numLikes = 4))))
            writeResult = ApiResult.Err(ApiError.Server(500))
            writeGate = CompletableDeferred()
        }
        val viewModel = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()

        fun deepest(): CommentUi = viewModel.current.comments.items.single().replies.single().replies.single()
        viewModel.toggleCommentLike("a1a", wantsLiked = true, onRequireLogin = {})
        assertTrue(deepest().liked)
        assertEquals(5, deepest().likeCount)
        runCurrent()
        assertEquals(listOf("likeComment:$slug:a1a"), repo.writeCalls)

        repo.writeGate!!.complete(Unit)
        advanceUntilIdle()
        assertFalse(deepest().liked, "the server said no: the heart is put back")
        assertEquals(4, deepest().likeCount)
    }

    @Test
    fun unlikingACommentSendsADeleteForThatComment() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, testComment("a", numLikes = 2, isLiked = true), testComment("b")) }
        val viewModel = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        viewModel.toggleCommentLike("a", wantsLiked = false, onRequireLogin = {})
        advanceUntilIdle()
        assertEquals(listOf("unlikeComment:$slug:a"), repo.writeCalls)
        val a = viewModel.current.comments.items.first { it.id == "a" }
        assertFalse(a.liked)
        assertEquals(1, a.likeCount)
        assertFalse(viewModel.current.comments.items.first { it.id == "b" }.liked, "the other comment is untouched")
    }

    @Test
    fun likingACommentThatIsNotThereDoesNothing() = runTest(dispatcher) {
        val repo = repoWith()
        val viewModel = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        viewModel.toggleCommentLike("ghost", wantsLiked = true, onRequireLogin = {})
        advanceUntilIdle()
        assertEquals(emptyList(), repo.writeCalls)
    }

    @Test
    fun aCommentWithLikesSwitchedOffCannotBeLiked() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, testComment("a", likesEnabled = false)) }
        val viewModel = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        viewModel.toggleCommentLike("a", wantsLiked = true, onRequireLogin = {})
        advanceUntilIdle()
        assertEquals(emptyList(), repo.writeCalls)
    }

    @Test
    fun aRefreshBringsTheServersLikeStateBack() = runTest(dispatcher) {
        val repo = repoWith(post(base = testPost(slug = slug, numLikes = 3))) { writeResult = ApiResult.Ok(Unit) }
        val viewModel = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        viewModel.toggleLike(wantsLiked = true, onRequireLogin = {})
        advanceUntilIdle()
        repo.post = ApiResult.Ok(post(base = testPost(slug = slug, numLikes = 9, isLiked = true)))
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(9, viewModel.current.post?.likeCount)
    }



    @Test
    fun aMaskedPostOpensBehindTheGateAndRevealingIsRemembered() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val masked = post(base = testPost(slug = slug, nsfw = true, content = "Treść 18+", images = listOf(postImage("a"))))
        val repo = repoWith(masked)
        val viewModel = viewModel(repo, guestSession(dispatcher), handle)
        advanceUntilIdle()
        assertEquals("Treści 18+", viewModel.current.post?.maskReason)
        assertEquals("", viewModel.current.post?.contentMarkdown)
        assertEquals(emptyList(), viewModel.current.post?.images)

        viewModel.reveal()
        assertNull(viewModel.current.post?.maskReason)
        assertEquals("Treść 18+", viewModel.current.post?.contentMarkdown)
        assertEquals(1, viewModel.current.post?.images?.size)


        val restored = viewModel(repo, guestSession(dispatcher), handle)
        advanceUntilIdle()
        assertNull(restored.current.post?.maskReason)
        assertEquals("Treść 18+", restored.current.post?.contentMarkdown)
    }

    @Test
    fun revealingAnOrdinaryPostChangesNothing() = runTest(dispatcher) {
        val viewModel = viewModel(repoWith(), guestSession(dispatcher))
        advanceUntilIdle()
        val before = viewModel.current.post
        viewModel.reveal()
        assertEquals(before, viewModel.current.post)
    }

    @Test
    fun aRevealedPostStaysRevealedAfterARefreshAndKeepsALikeMadeMeanwhile() = runTest(dispatcher) {
        val masked = post(base = testPost(slug = slug, nsfw = true, content = "Treść", numLikes = 1))
        val repo = repoWith(masked)
        val viewModel = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        viewModel.reveal()
        viewModel.toggleLike(wantsLiked = true, onRequireLogin = {})
        advanceUntilIdle()
        assertEquals(2, viewModel.current.post?.likeCount)
        viewModel.refresh()
        advanceUntilIdle()
        assertNull(viewModel.current.post?.maskReason)
    }



    @Test
    fun loggingInRefreshesThePostInPlaceAndKeepsEverythingThePersonSet() = runTest(dispatcher) {
        val repo = repoWith {
            serve(CommentOrder.Newest, 1, testComment("a", testComment("a1")), testComment("b"))
        }
        val manager = guestWhoCanLogIn(dispatcher)
        val viewModel = viewModel(repo, manager)
        advanceUntilIdle()
        viewModel.setOrder(CommentOrder.Newest)
        advanceUntilIdle()
        viewModel.toggleCollapsed("a")
        assertFalse(viewModel.current.post?.liked ?: true)


        repo.post = ApiResult.Ok(post(base = testPost(slug = slug, title = "Ala ma kota", content = "Treść **posta**", isLiked = true)))
        repo.postGate = CompletableDeferred()
        repo.commentsGate = CompletableDeferred()
        manager.login(FakeCredentials)
        runCurrent()
        assertTrue(viewModel.current.refreshing, "a refresh started by the session change")
        assertEquals(PostLoadState.Content, viewModel.current.loadState, "the post stays on screen (and its scroll position with it)")
        assertEquals(listOf("a", "b"), viewModel.commentIds())
        assertFalse(viewModel.current.post?.liked ?: true)

        repo.postGate!!.complete(Unit)
        repo.commentsGate!!.complete(Unit)
        advanceUntilIdle()
        assertFalse(viewModel.current.refreshing)
        assertEquals(true, viewModel.current.post?.liked, "the personal data came back")
        assertEquals(CommentOrder.Newest, viewModel.current.order, "the order the person chose is kept")
        assertEquals(setOf("a"), viewModel.current.collapsed, "so are the collapsed threads")
        assertEquals(2, repo.postCalls.size)
        assertEquals(CommentOrder.Newest, repo.commentCalls.last().order)
        assertEquals(1, repo.commentCalls.last().page)
    }

    @Test
    fun loggingOutRefreshesTheScreenToo() = runTest(dispatcher) {
        val repo = repoWith(post(base = testPost(slug = slug, isLiked = true, numLikes = 4)))
        val manager = loggedInSession(dispatcher)
        val viewModel = viewModel(repo, manager)
        advanceUntilIdle()
        assertEquals(true, viewModel.current.post?.liked)
        repo.post = ApiResult.Ok(post(base = testPost(slug = slug, isLiked = false, numLikes = 4)))
        manager.logout()
        advanceUntilIdle()
        assertEquals(2, repo.postCalls.size)
        assertEquals(2, repo.commentCalls.size)
        assertEquals(false, viewModel.current.post?.liked, "no stale heart after logging out")
    }

    @Test
    fun theSessionBeingRestoredAtStartupIsNotAChange() = runTest(dispatcher) {

        val repo = repoWith()
        val manager = unrestoredSession(dispatcher)
        viewModel(repo, manager)
        advanceUntilIdle()
        manager.restore()
        advanceUntilIdle()
        assertEquals(1, repo.postCalls.size)
        assertEquals(1, repo.commentCalls.size)
    }

    @Test
    fun aLoginThatFailsChangesNothing() = runTest(dispatcher) {
        val repo = repoWith()
        val manager = guestSession(dispatcher)
        viewModel(repo, manager)
        advanceUntilIdle()
        manager.login(FakeCredentials)
        advanceUntilIdle()
        assertEquals(1, repo.postCalls.size)
        assertEquals(1, repo.commentCalls.size)
    }

    @Test
    fun aSessionChangeWhileTheFirstLoadIsStillComingStartsItOverAndDropsTheStaleAnswer() = runTest(dispatcher) {
        val repo = repoWith(post(base = testPost(slug = slug, title = "Wpis gościa"))) {
            postGate = CompletableDeferred()
            ignoreCancellation = true
        }
        val manager = guestWhoCanLogIn(dispatcher)
        val viewModel = viewModel(repo, manager)
        runCurrent()
        manager.login(FakeCredentials)
        repo.post = ApiResult.Ok(post(base = testPost(slug = slug, title = "Wpis zalogowanego")))
        runCurrent()
        assertEquals(2, repo.postCalls.size, "the first load is started over for the new session")
        assertEquals(2, repo.commentCalls.size)
        repo.postGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals("Wpis zalogowanego", viewModel.current.post?.title)
        assertEquals(PostLoadState.Content, viewModel.current.loadState)
    }

    @Test
    fun aPostThatFailedToLoadIsLoadedAgainWhenTheSessionChanges() = runTest(dispatcher) {
        val repo = FakeDetailRepository().apply { post = ApiResult.Err(ApiError.Unauthorized) }
        val manager = guestWhoCanLogIn(dispatcher)
        val viewModel = viewModel(repo, manager)
        advanceUntilIdle()
        assertEquals(PostLoadState.Error(FeedError.Unauthorized), viewModel.current.loadState)
        repo.post = ApiResult.Ok(post())
        manager.login(FakeCredentials)
        advanceUntilIdle()
        assertEquals(PostLoadState.Content, viewModel.current.loadState)
        assertEquals("Ala ma kota", viewModel.current.post?.title)
    }

    @Test
    fun aMissingPostIsAskedForAgainWhenTheSessionChanges() = runTest(dispatcher) {

        val repo = FakeDetailRepository().apply { post = ApiResult.Err(ApiError.NotFound) }
        val manager = guestWhoCanLogIn(dispatcher)
        val viewModel = viewModel(repo, manager)
        advanceUntilIdle()
        assertEquals(PostLoadState.NotFound, viewModel.current.loadState)
        repo.post = ApiResult.Ok(post())
        manager.login(FakeCredentials)
        advanceUntilIdle()
        assertEquals(PostLoadState.Content, viewModel.current.loadState)
    }

    @Test
    fun aSessionChangeDuringARefreshStartsANewOneAndTheOldAnswerIsDropped() = runTest(dispatcher) {
        val repo = repoWith(post(base = testPost(slug = slug, title = "Przed zmianą"))) {
            serve(CommentOrder.Oldest, 1, *commentsOf("a"))
        }
        val manager = guestWhoCanLogIn(dispatcher)
        val viewModel = viewModel(repo, manager)
        advanceUntilIdle()
        repo.ignoreCancellation = true
        val slow = CompletableDeferred<Unit>()
        repo.postGate = slow
        viewModel.refresh()
        runCurrent()
        repo.postGate = null
        repo.post = ApiResult.Ok(post(base = testPost(slug = slug, title = "Po zalogowaniu")))
        manager.login(FakeCredentials)
        advanceUntilIdle()
        assertEquals("Po zalogowaniu", viewModel.current.post?.title)
        slow.complete(Unit)
        advanceUntilIdle()
        assertEquals("Po zalogowaniu", viewModel.current.post?.title)
        assertFalse(viewModel.current.refreshing)
    }



    @Test
    fun theContentIsNotSettledUntilBothThePostAndTheFirstCommentsHaveArrived() = runTest(dispatcher) {

        val repo = repoWith {
            serve(CommentOrder.Oldest, 1, *commentsOf("a"))
            commentsGate = CompletableDeferred()
        }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        runCurrent()
        assertEquals(PostLoadState.Content, viewModel.current.loadState, "the post is here")
        assertFalse(viewModel.current.contentSettled, "its comments are not")
        repo.commentsGate!!.complete(Unit)
        advanceUntilIdle()
        assertTrue(viewModel.current.contentSettled)
    }

    @Test
    fun commentsArrivingBeforeThePostDoNotSettleTheContentEither() = runTest(dispatcher) {
        val repo = repoWith {
            serve(CommentOrder.Oldest, 1, *commentsOf("a"))
            postGate = CompletableDeferred()
        }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        runCurrent()
        assertEquals(CommentsFetch.Loaded, viewModel.current.comments.fetch)
        assertFalse(viewModel.current.contentSettled)
        repo.postGate!!.complete(Unit)
        advanceUntilIdle()
        assertTrue(viewModel.current.contentSettled)
    }

    @Test
    fun aCommentsFailureStillSettlesTheContentSoThePostCanBeRead() = runTest(dispatcher) {
        val viewModel = viewModel(repoWith { commentsFailure = ApiError.Server(500) }, guestSession(dispatcher))
        advanceUntilIdle()
        assertTrue(viewModel.current.contentSettled)
    }

    @Test
    fun aPostThatFailedOrIsMissingIsNeverSettledContent() = runTest(dispatcher) {
        val missing = FakeDetailRepository().apply { post = ApiResult.Err(ApiError.NotFound) }
        val viewModel = viewModel(missing, guestSession(dispatcher))
        advanceUntilIdle()
        assertFalse(viewModel.current.contentSettled)
    }

    @Test
    fun theViewModelOfAScreenThatLeftCompositionIsRebuiltFromTheSavedStateAlone() = runTest(dispatcher) {


        val handle = SavedStateHandle()
        val repo = repoWith {
            serve(CommentOrder.MostLiked, 1, testComment("a", testComment("a1")), testComment("b"))
        }
        val first = viewModel(repo, guestSession(dispatcher), handle)
        advanceUntilIdle()
        first.setOrder(CommentOrder.MostLiked)
        advanceUntilIdle()
        first.toggleCollapsed("a")
        first.reveal()

        val rebuilt = viewModel(repo, guestSession(dispatcher), handle)
        assertEquals(CommentOrder.MostLiked, rebuilt.current.order)
        assertEquals(setOf("a"), rebuilt.current.collapsed)
        assertFalse(rebuilt.current.contentSettled, "nothing is shown as ready until the fetches are back")
        advanceUntilIdle()
        assertTrue(rebuilt.current.contentSettled)
        assertEquals(listOf("a", "b"), rebuilt.commentIds())
        assertEquals(CommentOrder.MostLiked, repo.commentCalls.last().order)
    }



    @Test
    fun relabelRecomputesEveryAgeWithoutAskingTheServer() = runTest(dispatcher) {
        val created = Instant.parse("2026-10-04T11:55:00+02:00")
        val repo = repoWith(post(base = testPost(slug = slug, createdAt = created))) {
            serve(CommentOrder.Oldest, 1, testComment("a", testComment("a1", createdAt = created), createdAt = created))
        }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        assertEquals("5 min temu", viewModel.current.post?.timeLabel)
        assertEquals("5 min temu", viewModel.current.comments.items.single().timeLabel)

        now = Instant.parse("2026-10-04T14:00:00+02:00")
        viewModel.relabel()
        assertEquals("2 godz. temu", viewModel.current.post?.timeLabel)
        val a = viewModel.current.comments.items.single()
        assertEquals("2 godz. temu", a.timeLabel)
        assertEquals("2 godz. temu", a.replies.single().timeLabel)
        assertEquals(1, repo.postCalls.size)
        assertEquals(1, repo.commentCalls.size)
    }

    @Test
    fun relabelKeepsTheLikesMadeMeanwhile() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, testComment("a", numLikes = 1)) }
        val viewModel = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        viewModel.toggleCommentLike("a", wantsLiked = true, onRequireLogin = {})
        advanceUntilIdle()
        now = Instant.parse("2026-10-05T12:00:00+02:00")
        viewModel.relabel()
        val a = viewModel.current.comments.items.single()
        assertTrue(a.liked)
        assertEquals(2, a.likeCount)
        assertEquals("wczoraj", a.timeLabel)
    }

    @Test
    fun relabelBeforeAnythingIsLoadedIsHarmless() = runTest(dispatcher) {
        val viewModel = viewModel(repoWith { postGate = CompletableDeferred() }, guestSession(dispatcher))
        runCurrent()
        viewModel.relabel()
        assertEquals(PostLoadState.Loading, viewModel.current.loadState)
    }



    @Test
    fun aHugeThreadIsMappedWithoutOverflowingTheStack() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, commentChain(50_000)) }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        assertEquals(1, viewModel.current.comments.items.size)
        assertEquals(49_999, viewModel.current.comments.items.single().replyCount)
    }



    @Test
    fun aCommentWithAPictureThatHasNoUuidIsEditedWithoutTouchingItsPictures() = runTest(dispatcher) {
        val withUuid = pl.hejtownik.core.model.ImageRef(urls = mapOf("200x200" to "https://cdn.hejto.pl/a.jpg"), uuid = "u-1", type = "image", position = 2)
        val withoutUuid = pl.hejtownik.core.model.ImageRef(urls = mapOf("200x200" to "https://cdn.hejto.pl/b.jpg"), uuid = null, type = "image", position = 1)
        val repo = repoWith { serve(CommentOrder.Oldest, 1, testComment("c1", images = listOf(withUuid, withoutUuid)), testComment("c2", images = listOf(withUuid))) }
        val viewModel = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        val unknown = viewModel.commentForEdit("c1")!!
        assertTrue(unknown.imagesUnknown)
        val known = viewModel.commentForEdit("c2")!!
        assertFalse(known.imagesUnknown)
        assertEquals(listOf("u-1"), known.imageUuids)
        assertEquals("https://cdn.hejto.pl/a.jpg", known.images.single().url)
    }

    @Test
    fun theFavoriteAndFollowMarksAndTheEnabledFlagsComeFromTheServer() = runTest(dispatcher) {
        val repo = repoWith(post(base = testPost(slug = slug, isFavorited = true, isFollowed = true, favoritesEnabled = false)))
        val viewModel = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        val post = viewModel.current.post!!
        assertTrue(post.favorited)
        assertTrue(post.followed)
        assertFalse(post.favoritesEnabled)
    }

    @Test
    fun aFavoriteAndAFollowAreShownAtOnceSentAndAnnounced() = runTest(dispatcher) {
        val repo = repoWith()
        val session = loggedInSession(dispatcher)
        val harness = InteractionHarness(dispatcher, repo, session)
        val viewModel = viewModel(repo, session, harness = harness)
        advanceUntilIdle()
        viewModel.toggleFavorite(wantsFavorited = true, onRequireLogin = { error("a member is never sent to the login") })
        viewModel.toggleFollow(wantsFollowed = true, onRequireLogin = { error("a member is never sent to the login") })
        assertTrue(viewModel.current.post!!.favorited)
        assertTrue(viewModel.current.post!!.followed)
        advanceUntilIdle()
        assertEquals(listOf("favorite:$slug", "follow:$slug"), repo.writeCalls)
        assertEquals(SnackbarText.FavoriteChanged(added = true, slug = slug), harness.messages.current.value!!.text)
    }

    @Test
    fun aGuestWhoFavoritesIsSentToTheLogin() = runTest(dispatcher) {
        val repo = repoWith()
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        var asked = 0
        viewModel.toggleFavorite(wantsFavorited = true, onRequireLogin = { asked++ })
        viewModel.toggleFollow(wantsFollowed = true, onRequireLogin = { asked++ })
        advanceUntilIdle()
        assertEquals(2, asked)
        assertEquals(emptyList(), repo.writeCalls)
        assertFalse(viewModel.current.post!!.favorited)
    }

    @Test
    fun aLikeRefusedBecauseTheSessionEndedIsPutBackAndSendsThePersonToTheLogin() = runTest(dispatcher) {
        val repo = repoWith(post(base = testPost(slug = slug, numLikes = 3))) { writeResult = ApiResult.Err(ApiError.Unauthorized) }
        val session = loggedInSession(dispatcher)
        val harness = InteractionHarness(dispatcher, repo, session)
        val viewModel = viewModel(repo, session, harness = harness)
        advanceUntilIdle()
        var asked = 0
        viewModel.toggleLike(wantsLiked = true, onRequireLogin = { asked++ })
        advanceUntilIdle()
        assertEquals(1, asked)
        assertEquals(false, viewModel.current.post?.liked)
        assertEquals(3, viewModel.current.post?.likeCount)
        assertNull(harness.messages.current.value)
    }

    @Test
    fun aRefusedCommentLikeRaisesATryAgainSnackbar() = runTest(dispatcher) {
        val repo = repoWith {
            serve(CommentOrder.Oldest, 1, testComment("a"))
            writeResult = ApiResult.Err(ApiError.Network(IOException("offline")))
        }
        val session = loggedInSession(dispatcher)
        val harness = InteractionHarness(dispatcher, repo, session)
        val viewModel = viewModel(repo, session, harness = harness)
        advanceUntilIdle()
        viewModel.toggleCommentLike("a", wantsLiked = true, onRequireLogin = {})
        advanceUntilIdle()
        assertEquals(SnackbarActionLabel.Retry, harness.messages.current.value!!.action!!.label)
        assertFalse(viewModel.current.comments.items.single().liked)
    }

    @Test
    fun theHeartOfAPostAndItsCommentCountFollowTheSharedStore() = runTest(dispatcher) {

        val repo = repoWith(post(base = testPost(slug = slug, numLikes = 3, numComments = 2)))
        val session = loggedInSession(dispatcher)
        val harness = InteractionHarness(dispatcher, repo, session)
        val viewModel = viewModel(repo, session, harness = harness)
        advanceUntilIdle()
        harness.store.update(slug) { it.copy(liked = true, likeCount = 4, commentCount = 3) }
        advanceUntilIdle()
        val post = viewModel.current.post!!
        assertTrue(post.liked)
        assertEquals(4, post.likeCount)
        assertEquals(3, post.commentCount)
    }

    @Test
    fun aPostFetchedBeforeALikeDoesNotTakeTheHeartBack() = runTest(dispatcher) {

        val repo = repoWith(post(base = testPost(slug = slug, numLikes = 3))) { postGate = CompletableDeferred() }
        val session = loggedInSession(dispatcher)
        val harness = InteractionHarness(dispatcher, repo, session)
        harness.store.seed(testPost(slug = slug, numLikes = 3), since = harness.store.stamp())
        val viewModel = viewModel(repo, session, harness = harness)
        runCurrent()
        harness.interactions.toggleLike(slug, wantsLiked = true) {}
        repo.postGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(true, viewModel.current.post?.liked)
        assertEquals(4, viewModel.current.post?.likeCount)
    }

    @Test
    fun aCommentThePersonPostsReloadsTheThreadInPlaceAndOffersToShowIt() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1")) }
        val session = loggedInSession(dispatcher)
        val harness = InteractionHarness(dispatcher, repo, session)
        val viewModel = viewModel(repo, session, harness = harness)
        advanceUntilIdle()
        assertEquals(1, repo.commentCalls.size)

        repo.serve(CommentOrder.Oldest, 1, *commentsOf("c1", "mine"))
        harness.interactions.onCommentPosted(slug)
        advanceUntilIdle()
        assertEquals(2, repo.commentCalls.size, "the first page is fetched again")
        assertEquals(listOf("c1", "mine"), viewModel.commentIds())
        val shown = harness.messages.current.value!!
        assertEquals(SnackbarText.CommentPosted(slug), shown.text)
        assertEquals(SnackbarActionLabel.Show, shown.action!!.label)
    }

    @Test
    fun aThreadWhoseRepliesAreMissingFromTheSmallPageIsFetchedAgainWholeAndShowsEveryReply() = runTest(dispatcher) {

        val repo = repoWith {
            totalRows = 150
            pageFor = { _, limit ->
                if (limit >= 150) listOf(testComment("c1", testComment("r1"), testComment("r2")), testComment("c2", testComment("r3")))
                else listOf(testComment("c1"), testComment("c2"))
            }
        }
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()

        assertEquals(listOf(100, 150), repo.commentCalls.map { it.pageSize })
        assertEquals(listOf("c1", "r1", "r2", "c2", "r3"), viewModel.current.comments.items.everyId())
        assertEquals(2, viewModel.current.comments.items.first().replyCount)
        assertTrue(viewModel.current.comments.endReached, "everything is loaded: 'To już wszystko'")
    }

    private fun threadWith(vararg tops: Comment): FakeDetailRepository.() -> Unit = {
        totalRows = tops.map { it.threadSize() }.sum()
        pageFor = { _, _ -> tops.toList() }
    }

    @Test
    fun aReplyTheViewerJustWroteShowsUnderItsParentAndIsAnchoredForScrollAndHighlight() = runTest(dispatcher) {
        val repo = repoWith(configure = threadWith(testComment("c1"), testComment("c2")))
        val session = loggedInSession(dispatcher)
        val harness = InteractionHarness(dispatcher, repo, session)
        val viewModel = viewModel(repo, session, harness = harness)
        advanceUntilIdle()
        assertNull(viewModel.current.anchor)

        repo.apply(threadWith(testComment("c1", testComment("mine", createdAt = Instant.parse("2026-10-04T12:00:00+02:00"))), testComment("c2")))
        harness.interactions.onCommentPosted(slug)
        advanceUntilIdle()

        assertEquals(listOf("c1", "mine", "c2"), viewModel.current.comments.items.everyId())
        assertEquals("mine", viewModel.current.comments.items.first().replies.single().id)
        assertEquals("mine", viewModel.current.anchor?.commentId)
    }

    @Test
    fun theViewersOwnCommentIsPickedOverANewerOneBySomeoneElse() = runTest(dispatcher) {
        val repo = repoWith(configure = threadWith(testComment("c1")))
        val session = loggedInSession(dispatcher)
        val harness = InteractionHarness(dispatcher, repo, session)
        val viewModel = viewModel(repo, session, harness = harness)
        advanceUntilIdle()

        repo.apply(
            threadWith(
                testComment("c1"),
                testComment("mine", author = "kasia", createdAt = Instant.parse("2026-10-04T12:00:00+02:00")),
                testComment("other", author = "ktos", createdAt = Instant.parse("2026-10-04T12:01:00+02:00")),
            ),
        )
        harness.interactions.onCommentPosted(slug)
        advanceUntilIdle()
        assertEquals("mine", viewModel.current.anchor?.commentId)
    }

    @Test
    fun aCommentTheServerShowsOnlyOnTheSecondLookIsStillFoundAndAnchored() = runTest(dispatcher) {
        val repo = repoWith(configure = threadWith(testComment("c1")))
        val session = loggedInSession(dispatcher)
        val harness = InteractionHarness(dispatcher, repo, session)
        val viewModel = viewModel(repo, session, harness = harness)
        advanceUntilIdle()

        harness.interactions.onCommentPosted(slug)
        runCurrent()
        assertNull(viewModel.current.anchor, "not in the thread yet")
        repo.apply(threadWith(testComment("c1"), testComment("mine")))
        advanceUntilIdle()
        assertEquals("mine", viewModel.current.anchor?.commentId)
    }

    @Test
    fun aCommentThatNeverShowsUpEndsTheSearchAfterTheRetriesAndAnchorsNothing() = runTest(dispatcher) {
        val repo = repoWith(configure = threadWith(testComment("c1")))
        val session = loggedInSession(dispatcher)
        val harness = InteractionHarness(dispatcher, repo, session)
        val viewModel = viewModel(repo, session, harness = harness)
        advanceUntilIdle()
        val before = repo.commentCalls.size
        harness.interactions.onCommentPosted(slug)
        advanceUntilIdle()
        assertEquals(before + 1 + PostDetailViewModel.POSTED_RETRIES, repo.commentCalls.size)
        assertNull(viewModel.current.anchor)
    }

    @Test
    fun aNewReplyInsideACollapsedThreadOpensItFirst() = runTest(dispatcher) {
        val repo = repoWith(configure = threadWith(testComment("c1", testComment("r1"))))
        val session = loggedInSession(dispatcher)
        val harness = InteractionHarness(dispatcher, repo, session)
        val viewModel = viewModel(repo, session, harness = harness)
        advanceUntilIdle()
        viewModel.toggleCollapsed("c1")
        assertTrue("c1" in viewModel.current.collapsed)

        repo.apply(threadWith(testComment("c1", testComment("r1"), testComment("mine"))))
        harness.interactions.onCommentPosted(slug)
        advanceUntilIdle()
        assertTrue("c1" !in viewModel.current.collapsed, "the thread that holds the new reply is opened")
        assertEquals("mine", viewModel.current.anchor?.commentId)
    }

    @Test
    fun theShowActionOfTheSnackbarAnchorsTheNewCommentAgain() = runTest(dispatcher) {
        val repo = repoWith(configure = threadWith(testComment("c1")))
        val session = loggedInSession(dispatcher)
        val harness = InteractionHarness(dispatcher, repo, session)
        val viewModel = viewModel(repo, session, harness = harness)
        advanceUntilIdle()
        repo.apply(threadWith(testComment("c1"), testComment("mine")))
        harness.interactions.onCommentPosted(slug)
        advanceUntilIdle()
        val first = viewModel.current.anchor!!
        viewModel.anchorHandled(first.id)
        assertNull(viewModel.current.anchor)

        harness.messages.current.value!!.action!!.perform()
        assertEquals("mine", viewModel.current.anchor?.commentId)
    }

    @Test
    fun theCommentCountOfThePostGoesUpWhenTheViewerComments() = runTest(dispatcher) {
        val repo = repoWith(post(base = testPost(slug = slug, numComments = 2)))
        val session = loggedInSession(dispatcher)
        val harness = InteractionHarness(dispatcher, repo, session)
        val viewModel = viewModel(repo, session, harness = harness)
        advanceUntilIdle()
        harness.interactions.onCommentPosted(slug)
        advanceUntilIdle()
        assertEquals(3, viewModel.current.post!!.commentCount)
    }

    @Test
    fun aCommentOnAnotherPostIsNoneOfThisScreensBusiness() = runTest(dispatcher) {
        val repo = repoWith()
        val session = loggedInSession(dispatcher)
        val harness = InteractionHarness(dispatcher, repo, session)
        viewModel(repo, session, harness = harness)
        advanceUntilIdle()
        harness.interactions.onCommentPosted("another-post")
        advanceUntilIdle()
        assertEquals(1, repo.commentCalls.size)
        assertNull(harness.messages.current.value)
    }

    @Test
    fun showingTheNewCommentInTheOldestFirstThreadLoadsTheRestOfThePagesAndAsksForTheEnd() = runTest(dispatcher) {
        val repo = repoWith {
            serve(CommentOrder.Oldest, 1, *commentsOf("c1", "c2"))
            serve(CommentOrder.Oldest, 2, *commentsOf("c3"))
            serve(CommentOrder.Oldest, 3, *commentsOf("mine"))
            totalPages = 3
        }
        val viewModel = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(listOf("c1", "c2"), viewModel.commentIds())

        viewModel.showNewComment()
        advanceUntilIdle()
        assertEquals(listOf("c1", "c2", "c3", "mine"), viewModel.commentIds())
        val request = viewModel.current.scrollRequest!!
        assertEquals(ScrollTarget.CommentsEnd, request.target)
        viewModel.scrollHandled(request.id)
        assertNull(viewModel.current.scrollRequest)
    }

    @Test
    fun showingTheNewCommentWaitsForTheReloadThatIsStillOut() = runTest(dispatcher) {

        val repo = repoWith {
            serve(CommentOrder.Oldest, 1, *commentsOf("c1"))
            serve(CommentOrder.Oldest, 2, *commentsOf("mine"))
            totalPages = 2
        }
        val session = loggedInSession(dispatcher)
        val harness = InteractionHarness(dispatcher, repo, session)
        val viewModel = viewModel(repo, session, harness = harness)
        advanceUntilIdle()
        repo.commentsGate = CompletableDeferred()
        harness.interactions.onCommentPosted(slug)
        runCurrent()
        assertTrue(viewModel.current.refreshing, "the thread is being fetched again")
        viewModel.showNewComment()
        runCurrent()
        assertNull(viewModel.current.scrollRequest, "nothing to scroll to yet")
        repo.commentsGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("c1", "mine"), viewModel.commentIds())
        assertEquals(ScrollTarget.CommentsEnd, viewModel.current.scrollRequest!!.target)
    }

    @Test
    fun showingTheNewCommentInANewestFirstThreadAsksForTheFirstComment() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Newest, 1, *commentsOf("mine", "c1")) }
        val viewModel = viewModel(repo, loggedInSession(dispatcher), SavedStateHandle().apply { set(PostDetailViewModel.KEY_ORDER, CommentOrder.Newest.name) })
        advanceUntilIdle()
        viewModel.showNewComment()
        advanceUntilIdle()
        assertEquals(ScrollTarget.CommentsStart, viewModel.current.scrollRequest!!.target)
        assertEquals(1, repo.commentCalls.size, "no further pages are needed for the newest first")
    }

    @Test
    fun aStaleScrollReportDoesNotClearANewerRequest() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1")) }
        val viewModel = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        viewModel.showNewComment()
        advanceUntilIdle()
        val first = viewModel.current.scrollRequest!!
        viewModel.showNewComment()
        advanceUntilIdle()
        viewModel.scrollHandled(first.id)
        assertEquals(ScrollTarget.CommentsEnd, viewModel.current.scrollRequest?.target, "the newer request is still waiting")
    }



    private fun anchored(vararg uuids: String?) = FakeNotificationRepository().apply { forPostCommentUuids = uuids.toList() }

    @Test
    fun aPostOpenedFromANotificationAsksForItsNotificationsAndAnchorsTheFirstCommentThatIsLoaded() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1", "c2", "c3")) }
        val notifications = anchored(null, "not-loaded", "c2", "c3")
        val viewModel = viewModel(repo, loggedInSession(dispatcher), notifications = notifications, fromNotification = true)
        advanceUntilIdle()

        assertEquals(listOf(slug), notifications.forPostCalls)
        val anchor = assertNotNull(viewModel.current.anchor)
        assertEquals("c2", anchor.commentId)
    }

    @Test
    fun aReplyDeepInAThreadCanBeTheAnchor() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, testComment("c1", testComment("c1a", testComment("c1a1")))) }
        val viewModel = viewModel(repo, loggedInSession(dispatcher), notifications = anchored("c1a1"), fromNotification = true)
        advanceUntilIdle()
        assertEquals("c1a1", viewModel.current.anchor?.commentId)
    }

    @Test
    fun theAnchorWaitsForTheCommentsWhenTheyAreSlower() = runTest(dispatcher) {
        val slowComments = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1", "c2")); commentsGate = CompletableDeferred() }
        val viewModel = viewModel(slowComments, loggedInSession(dispatcher), notifications = anchored("c2"), fromNotification = true)
        advanceUntilIdle()
        assertNull(viewModel.current.anchor)
        slowComments.commentsGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals("c2", viewModel.current.anchor?.commentId)
    }

    @Test
    fun aChangeOfOrderBeforeTheAnchorIsDecidedNeverAnchorsAgainstTheOldOrdersComments() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        val slowNotifications = anchored("c2").apply { forPostGate = gate }
        val repo = repoWith {
            serve(CommentOrder.Oldest, 1, *commentsOf("c1", "c2"))
            serve(CommentOrder.Newest, 1, *commentsOf("c2", "c1"))
        }
        val viewModel = viewModel(repo, loggedInSession(dispatcher), notifications = slowNotifications, fromNotification = true)
        advanceUntilIdle()
        assertNull(viewModel.current.anchor, "the notifications are still on their way")

        repo.commentsGate = CompletableDeferred()
        viewModel.setOrder(CommentOrder.Newest)
        runCurrent()
        gate.complete(Unit)
        advanceUntilIdle()
        assertNull(viewModel.current.anchor, "the new order's comments are not here yet: nothing to anchor against")

        repo.commentsGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals("c2", viewModel.current.anchor?.commentId, "decided once, for the order that is on screen")
    }

    @Test
    fun theAnchorWaitsForTheNotificationsWhenTheyAreSlower() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        val slowNotifications = anchored("c2").apply { forPostGate = gate }
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1", "c2")) }
        val viewModel = viewModel(repo, loggedInSession(dispatcher), notifications = slowNotifications, fromNotification = true)
        advanceUntilIdle()
        assertNull(viewModel.current.anchor)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals("c2", viewModel.current.anchor?.commentId)
    }

    @Test
    fun noAnchorWhenNoNotificationNamesALoadedComment() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1")) }
        val viewModel = viewModel(repo, loggedInSession(dispatcher), notifications = anchored("elsewhere", null), fromNotification = true)
        advanceUntilIdle()
        assertNull(viewModel.current.anchor)
        assertEquals(PostLoadState.Content, viewModel.current.loadState)
    }

    @Test
    fun aFailedNotificationRequestIsIgnoredSilently() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1")) }
        val notifications = anchored("c1").apply { forPostFailure = ApiError.Network(IOException("boom")) }
        val viewModel = viewModel(repo, loggedInSession(dispatcher), notifications = notifications, fromNotification = true)
        advanceUntilIdle()
        assertNull(viewModel.current.anchor)
        assertNull(viewModel.current.refreshError)
        assertEquals(PostLoadState.Content, viewModel.current.loadState)
        assertEquals(listOf("c1"), viewModel.commentIds())
    }

    @Test
    fun aGuestAsksForNothing() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1")) }
        val notifications = anchored("c1")
        val viewModel = viewModel(repo, guestSession(dispatcher), notifications = notifications, fromNotification = true)
        advanceUntilIdle()
        assertTrue(notifications.forPostCalls.isEmpty())
        assertNull(viewModel.current.anchor)
    }

    @Test
    fun aPostNotOpenedFromANotificationNeverAnchorsAndNeverAsksForTheReadOnes() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1")) }
        val notifications = anchored("c1").apply { forPostReadCommentUuids = listOf("c1") }
        val viewModel = viewModel(repo, loggedInSession(dispatcher), notifications = notifications)
        advanceUntilIdle()
        assertNull(viewModel.current.anchor)
        assertEquals(listOf("new"), notifications.forPostStatuses, "only the new ones are asked for, to be marked read")
    }



    private fun serverCountsUnread(count: Int) {
        accountReads.account = ApiResult.Ok(Account(username = "kasia", numUnreadNotifications = count))
    }

    @Test
    fun openingAPostThatHasNewNotificationsMarksThemReadOnceByPostAndRefreshesTheBadge() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1", "c2")) }
        val notifications = anchored("c2", null)
        serverCountsUnread(3)
        val viewModel = viewModel(repo, loggedInSession(dispatcher), notifications = notifications)
        advanceUntilIdle()

        assertEquals(listOf(slug to false), notifications.markPostReadCalls)
        assertEquals(3, unreadStore.count.value, "the badge is the server's count after the mark")
        assertEquals(1, accountReads.calls.count { it == "me" })

        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(1, notifications.markPostReadCalls.size, "once per open, not per refresh")
    }

    @Test
    fun aPostOpenedFromANotificationMarksItsNotificationsReadToo() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1", "c2")) }
        val notifications = anchored("c2")
        val viewModel = viewModel(repo, loggedInSession(dispatcher), notifications = notifications, fromNotification = true)
        advanceUntilIdle()
        assertEquals("c2", viewModel.current.anchor?.commentId, "still anchored: the highlight does not depend on the mark")
        assertEquals(listOf(slug to false), notifications.markPostReadCalls)
    }

    @Test
    fun aPostWithoutNewNotificationsSendsNoMark() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1")) }
        val notifications = anchored()
        viewModel(repo, loggedInSession(dispatcher), notifications = notifications)
        advanceUntilIdle()
        assertEquals(emptyList(), notifications.markPostReadCalls)
        assertEquals(5, unreadStore.count.value, "and the badge is left alone")
    }

    @Test
    fun theMarkWaitsForTheCommentsToBeLoaded() = runTest(dispatcher) {
        val slowComments = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1")); commentsGate = CompletableDeferred() }
        val notifications = anchored("c1")
        viewModel(slowComments, loggedInSession(dispatcher), notifications = notifications)
        advanceUntilIdle()
        assertEquals(emptyList(), notifications.markPostReadCalls)
        slowComments.commentsGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf(slug to false), notifications.markPostReadCalls)
    }

    @Test
    fun theMarkWaitsForTheNotificationsToBeKnown() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        val notifications = anchored("c1").apply { forPostGate = gate }
        viewModel(repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1")) }, loggedInSession(dispatcher), notifications = notifications)
        advanceUntilIdle()
        assertEquals(emptyList(), notifications.markPostReadCalls)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, notifications.markPostReadCalls.size)
    }

    @Test
    fun aGuestMarksNothingAndAsksForNothing() = runTest(dispatcher) {
        val notifications = anchored("c1")
        viewModel(repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1")) }, guestSession(dispatcher), notifications = notifications)
        advanceUntilIdle()
        assertEquals(emptyList(), notifications.markPostReadCalls)
        assertEquals(emptyList(), notifications.forPostCalls)
        assertEquals(emptyList(), accountReads.calls)
    }

    @Test
    fun aFailedMarkIsSilentAndTheBadgeIsStillAskedForSoItIsNeverLeftWrong() = runTest(dispatcher) {
        val notifications = anchored("c1").apply { markPostReadResult = ApiResult.Err(ApiError.Network(IOException("boom"))) }
        serverCountsUnread(4)
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1")) }
        val session = loggedInSession(dispatcher)
        val harness = InteractionHarness(dispatcher, repo, session)
        val viewModel = viewModel(repo, session, harness = harness, notifications = notifications)
        advanceUntilIdle()
        assertEquals(1, notifications.markPostReadCalls.size)
        assertEquals(4, unreadStore.count.value)
        assertNull(viewModel.current.refreshError)
        assertEquals(PostLoadState.Content, viewModel.current.loadState)
        assertNull(harness.messages.current.value, "nothing is announced")
    }

    @Test
    fun theMarkAndTheBadgeRefreshSurviveLeavingTheScreen() = runTest(dispatcher) {
        val notifications = anchored("c1").apply { markPostReadGate = CompletableDeferred() }
        serverCountsUnread(2)
        val viewModel = viewModel(repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1")) }, loggedInSession(dispatcher), notifications = notifications)
        runCurrent()
        assertEquals(1, notifications.markPostReadCalls.size, "the PUT is out")


        viewModel.viewModelScope.cancel()
        notifications.markPostReadGate!!.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, notifications.markPostReadCalls.size, "still once")
        assertEquals(2, unreadStore.count.value, "and the count was asked for afterwards")
    }

    @Test
    fun leavingTheScreenRightAfterTheCommentsAppearStillSendsTheMarkOnce() = runTest(dispatcher) {
        val slowComments = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1")); commentsGate = CompletableDeferred() }
        val notifications = anchored("c1")
        val viewModel = viewModel(slowComments, loggedInSession(dispatcher), notifications = notifications)
        advanceUntilIdle()
        slowComments.commentsGate!!.complete(Unit)
        runCurrent()
        viewModel.viewModelScope.cancel()
        advanceUntilIdle()
        assertEquals(listOf(slug to false), notifications.markPostReadCalls)
    }

    @Test
    fun tappingAPostRowThenOpeningItStillAnchorsTheTappedCommentAndMarksByPostOnly() = runTest(dispatcher) {

        val notifications = FakeNotificationRepository().apply { forPostCommentUuids = listOf("c2") }
        val session = loggedInSession(dispatcher)
        val unread = UnreadNotificationsStore().apply { set(3) }
        notifications.pages[NotificationScope.My to 1] =
            listOf(testNotification(uuid = "n1", raw = buildJsonObject { put("post_slug", slug) }))
        val list = NotificationsViewModel(
            notifications = notifications,
            sessionManager = session,
            unread = unread,
            unreadCount = UnreadCountRefresher(accountReads, unread, ViewerStore()),
            messages = SnackbarController(),
            strings = TestNotificationStrings,
            savedState = SavedStateHandle(),
            uptimeMillis = { dispatcher.scheduler.currentTime },
            applicationScope = kotlinx.coroutines.CoroutineScope(dispatcher),
        )
        advanceUntilIdle()

        list.markRead("n1")
        val detail = viewModel(
            repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1", "c2")) }, session,
            notifications = notifications, fromNotification = true,
        )

        advanceTimeBy(NotificationsViewModel.POST_MARK_GRACE_MILLIS - 1)
        runCurrent()

        assertEquals(emptyList(), notifications.markReadCalls, "the tap wrote nothing of its own before the post screen was done")
        assertEquals("c2", detail.current.anchor?.commentId, "the tapped notification is still among the new ones")
        assertEquals(listOf(slug to false), notifications.markPostReadCalls)
        assertEquals(2, unread.count.value, "dropped at the tap")

        advanceUntilIdle()
        assertEquals(listOf(listOf("n1")), notifications.markReadCalls, "the fallback write for the row's own uuid, long after the anchor was decided")
    }

    @Test
    fun whenTheNewNotificationsCouldNotBeAskedForNothingIsMarked() = runTest(dispatcher) {
        val notifications = anchored("c1").apply { forPostFailure = ApiError.Network(IOException("boom")) }
        viewModel(repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1")) }, loggedInSession(dispatcher), notifications = notifications)
        advanceUntilIdle()
        assertEquals(emptyList(), notifications.markPostReadCalls)
    }

    @Test
    fun aNotificationThatIsAlreadyReadStillAnchorsItsComment() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1", "c2")) }
        val notifications = anchored().apply { forPostReadCommentUuids = listOf("c2") }
        val viewModel = viewModel(repo, loggedInSession(dispatcher), notifications = notifications, fromNotification = true)
        advanceUntilIdle()
        assertEquals("c2", viewModel.current.anchor?.commentId)
        assertEquals(listOf("new", "read"), notifications.forPostStatuses)
    }

    @Test
    fun aNewNotificationNamingAnUnloadedCommentFallsBackToTheReadOnes() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1", "c2")) }
        val notifications = anchored("elsewhere").apply { forPostReadCommentUuids = listOf("c1") }
        val viewModel = viewModel(repo, loggedInSession(dispatcher), notifications = notifications, fromNotification = true)
        advanceUntilIdle()
        assertEquals("c1", viewModel.current.anchor?.commentId)
    }

    @Test
    fun aNewNotificationBeatsAReadOneAndTheReadOnesAreNotEvenAsked() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1", "c2")) }
        val notifications = anchored("c2").apply { forPostReadCommentUuids = listOf("c1") }
        val viewModel = viewModel(repo, loggedInSession(dispatcher), notifications = notifications, fromNotification = true)
        advanceUntilIdle()
        assertEquals("c2", viewModel.current.anchor?.commentId)
        assertEquals(listOf("new"), notifications.forPostStatuses)
    }

    @Test
    fun aFailedReadRequestIsIgnoredSilently() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1")) }
        val notifications = anchored().apply { forPostReadFailure = ApiError.Network(IOException("boom")) }
        val viewModel = viewModel(repo, loggedInSession(dispatcher), notifications = notifications, fromNotification = true)
        advanceUntilIdle()
        assertNull(viewModel.current.anchor)
        assertNull(viewModel.current.refreshError)
        assertEquals(PostLoadState.Content, viewModel.current.loadState)
        assertEquals(listOf("new", "read"), notifications.forPostStatuses)
    }

    @Test
    fun aFailedNewRequestStillTriesTheReadOnes() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1")) }
        val notifications = anchored("c1").apply {
            forPostFailure = ApiError.Network(IOException("boom"))
            forPostReadCommentUuids = listOf("c1")
        }
        val viewModel = viewModel(repo, loggedInSession(dispatcher), notifications = notifications, fromNotification = true)
        advanceUntilIdle()
        assertEquals("c1", viewModel.current.anchor?.commentId)
    }

    @Test
    fun theReadRequestWaitsForTheCommentsAndAsksOnlyOnce() = runTest(dispatcher) {
        val slowComments = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1", "c2")); commentsGate = CompletableDeferred() }
        val notifications = anchored().apply { forPostReadCommentUuids = listOf("c2") }
        val viewModel = viewModel(slowComments, loggedInSession(dispatcher), notifications = notifications, fromNotification = true)
        advanceUntilIdle()

        assertNull(viewModel.current.anchor)
        assertEquals(listOf("new"), notifications.forPostStatuses)
        slowComments.commentsGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals("c2", viewModel.current.anchor?.commentId)
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(listOf("new", "read"), notifications.forPostStatuses)
    }

    @Test
    fun theAnchorIsOneShotAndAPullToRefreshDoesNotScrollAgain() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1", "c2")) }
        val notifications = anchored("c2")
        val viewModel = viewModel(repo, loggedInSession(dispatcher), notifications = notifications, fromNotification = true)
        advanceUntilIdle()
        val anchor = assertNotNull(viewModel.current.anchor)

        viewModel.anchorHandled(anchor.id)
        assertNull(viewModel.current.anchor)

        viewModel.refresh()
        advanceUntilIdle()
        assertNull(viewModel.current.anchor)
        assertEquals(1, notifications.forPostCalls.size)
    }

    @Test
    fun handlingAnotherAnchorRequestLeavesTheCurrentOne() = runTest(dispatcher) {
        val repo = repoWith { serve(CommentOrder.Oldest, 1, *commentsOf("c1")) }
        val viewModel = viewModel(repo, loggedInSession(dispatcher), notifications = anchored("c1"), fromNotification = true)
        advanceUntilIdle()
        val anchor = assertNotNull(viewModel.current.anchor)
        viewModel.anchorHandled(anchor.id + 1)
        assertEquals(anchor, viewModel.current.anchor)
    }



    private val poll = pl.hejtownik.core.model.Poll(
        uuid = "p-1",
        title = "Czy?",
        options = listOf(pl.hejtownik.core.model.PollOption("Tak", 1, 3), pl.hejtownik.core.model.PollOption("Nie", 2, 1)),
        numVotes = 4,
    )

    @Test
    fun aPostWithAPollShowsItsOptionsAndPercentagesAndNoVote() = runTest(dispatcher) {
        val viewModel = viewModel(repoWith(post(testPost(slug = slug, poll = poll))), guestSession(dispatcher))
        advanceUntilIdle()
        val ui = assertNotNull(viewModel.current.post?.poll)
        assertEquals(listOf(75, 25), ui.options.map { it.percent })
        assertEquals(4, ui.totalVotes)
        assertNull(ui.userVote)
        assertFalse(ui.showsResults)
    }

    @Test
    fun aGuestsVoteOpensTheLoginAndSendsNothing() = runTest(dispatcher) {
        val repo = repoWith(post(testPost(slug = slug, poll = poll)))
        val viewModel = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        var asked = 0
        viewModel.votePoll(1) { asked++ }
        advanceUntilIdle()
        assertEquals(1, asked)
        assertEquals(emptyList(), repo.writeCalls)
    }

    @Test
    fun aVoteIsSentOnceAndShowsTheResultsWithTheViewersChoice() = runTest(dispatcher) {
        val repo = repoWith(post(testPost(slug = slug, poll = poll))) { writeGate = CompletableDeferred() }
        val viewModel = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        viewModel.votePoll(2) { error("a member is not sent to the login") }
        viewModel.votePoll(1) { error("a second tap while the first is out is ignored") }
        advanceUntilIdle()
        assertTrue(viewModel.current.pollVoting)
        repo.writeGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("votePoll:p-1:2"), repo.writeCalls)
        val ui = assertNotNull(viewModel.current.post?.poll)
        assertEquals(2, ui.userVote)
        assertTrue(ui.showsResults)
        assertEquals(5, ui.totalVotes)
        assertEquals(listOf(60, 40), ui.options.map { it.percent })
        assertFalse(viewModel.current.pollVoting)
        viewModel.votePoll(1) { error("already voted") }
        advanceUntilIdle()
        assertEquals(1, repo.writeCalls.size, "a poll voted in takes no second vote")
    }

    @Test
    fun aRefusedVoteKeepsThePollOpenAndSaysSo() = runTest(dispatcher) {
        val repo = repoWith(post(testPost(slug = slug, poll = poll))) { writeResult = ApiResult.Err(ApiError.Forbidden) }
        val harness = InteractionHarness(dispatcher, repo, loggedInSession(dispatcher))
        val viewModel = viewModel(repo, loggedInSession(dispatcher), harness = harness)
        advanceUntilIdle()
        viewModel.votePoll(1) { error("a 403 never goes to the login") }
        advanceUntilIdle()
        assertNull(viewModel.current.post?.poll?.userVote)
        assertFalse(viewModel.current.pollVoting)
        assertEquals(
            SnackbarText.WriteFailed(pl.hejtownik.android.interact.WriteKind.PollVote, pl.hejtownik.android.interact.FailureReason.Forbidden, slug),
            harness.messages.current.value?.text,
        )
    }

    @Test
    fun aConflictMeansTheServerAlreadyHoldsAVoteSoThePostIsLoadedAgain() = runTest(dispatcher) {
        val repo = repoWith(post(testPost(slug = slug, poll = poll))) { writeResult = ApiResult.Err(ApiError.Conflict) }
        val viewModel = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        val loads = repo.postCalls.size
        viewModel.votePoll(1) {}
        advanceUntilIdle()
        assertEquals(loads + 1, repo.postCalls.size)
    }

    @Test
    fun aClosedPollOrAnUnknownOptionTakesNoVote() = runTest(dispatcher) {
        val repo = repoWith(post(testPost(slug = slug, poll = poll.copy(isClosed = true))))
        val viewModel = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        viewModel.votePoll(1) {}
        assertTrue(viewModel.current.post?.poll?.showsResults == true)
        val open = repoWith(post(testPost(slug = slug, poll = poll)))
        val other = viewModel(open, loggedInSession(dispatcher))
        advanceUntilIdle()
        other.votePoll(9) {}
        advanceUntilIdle()
        assertEquals(emptyList(), repo.writeCalls + open.writeCalls)
    }
}
