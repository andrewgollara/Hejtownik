package pl.hejtownik.android.profile

import pl.hejtownik.android.account.ViewerResolver
import pl.hejtownik.android.account.ViewerStore

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.detail.FakeCredentials
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.guestWhoCanLogIn
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.feed.FakePostRepository
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.feed.TestFeedStrings
import pl.hejtownik.android.feed.TestNow
import pl.hejtownik.android.feed.testPost
import pl.hejtownik.android.interact.FailureReason
import pl.hejtownik.android.interact.InteractionHarness
import pl.hejtownik.android.interact.InteractionRunner
import pl.hejtownik.android.interact.RelationState
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.interact.WriteKind
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.Credentials
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.model.Account
import pl.hejtownik.core.repo.FeedSort
import java.time.ZoneId
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val appScope = CoroutineScope(dispatcher + SupervisorJob())

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        appScope.cancel()
    }

    private val posts = FakePostRepository()
    private val users = FakeUserRepository()
    private val viewer = ViewerStore()
    private var logins = 0

    private val clock = object : Clock {
        override fun now(): Instant = TestNow
    }

    private lateinit var harness: InteractionHarness

    private fun viewModel(
        target: ProfileTarget,
        session: SessionManager,
        handle: SavedStateHandle = SavedStateHandle(),
    ): ProfileViewModel {
        harness = InteractionHarness(dispatcher, posts, session)
        return ProfileViewModel(
            target = target,
            users = users,
            posts = posts,
            sessionManager = session,
            viewer = viewer,
            interactions = harness.interactions,
            runner = InteractionRunner({ session.state.value is SessionState.LoggedIn }, appScope, harness.messages),
            messages = harness.messages,
            strings = TestFeedStrings,
            savedState = handle,
            clock = clock,
            zone = { ZoneId.of("Europe/Warsaw") },
        )
    }

    private val ProfileViewModel.current get() = state.value

    private fun profileOf(vararg slugs: String) = slugs.map { testPost(slug = it, authorName = "kasia") }



    @Test
    fun theProfileLoadsThenTheNewestPostsOfThatAuthor() = runTest(dispatcher) {
        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia"))
        posts.feedPages[1] = profileOf("a", "b")
        val vm = viewModel(ProfileTarget.User("kasia"), guestSession(dispatcher))
        assertIs<ProfileHeaderState.Loading>(vm.current.header)
        advanceUntilIdle()

        val header = assertIs<ProfileHeaderState.Content>(vm.current.header)
        assertEquals("kasia", header.profile.username)
        assertEquals(listOf("a", "b"), vm.current.list.items.map { it.slug })
        assertEquals(FeedLoadState.Content, vm.current.list.loadState)
        val query = posts.feedQueries.single()
        assertEquals(listOf("kasia"), query.users)
        assertEquals(FeedSort.Newest, query.sort)
        assertEquals(1, query.page)
        assertEquals(20, query.pageSize)
        assertEquals(emptyList(), query.tags)
        assertFalse(vm.current.isOwn)
    }

    @Test
    fun noPostsAreAskedForUntilTheProfileIsKnown() = runTest(dispatcher) {
        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia"))
        users.gate = CompletableDeferred()
        val vm = viewModel(ProfileTarget.User("kasia"), guestSession(dispatcher))
        runCurrent()
        assertEquals(emptyList(), posts.feedQueries)
        users.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, posts.feedQueries.size)
        assertIs<ProfileHeaderState.Content>(vm.current.header)
    }

    @Test
    fun anUnknownUserIsNotFoundAndNoPostsAreAskedFor() = runTest(dispatcher) {
        val vm = viewModel(ProfileTarget.User("nobody"), guestSession(dispatcher))
        advanceUntilIdle()
        assertEquals(ProfileHeaderState.NotFound, vm.current.header)
        assertEquals(emptyList(), posts.feedQueries)
    }

    @Test
    fun aFailureIsAnErrorByTypeAndRetryLoadsTheProfileThenThePosts() = runTest(dispatcher) {
        users.profiles["kasia"] = ApiResult.Err(ApiError.Server(503))
        posts.feedPages[1] = profileOf("a")
        val vm = viewModel(ProfileTarget.User("kasia"), guestSession(dispatcher))
        advanceUntilIdle()
        assertEquals(ProfileHeaderState.Error(FeedError.Server), vm.current.header)
        assertEquals(emptyList(), posts.feedQueries)

        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia"))
        vm.retry()
        advanceUntilIdle()
        assertIs<ProfileHeaderState.Content>(vm.current.header)
        assertEquals(listOf("a"), vm.current.list.items.map { it.slug })
    }

    @Test
    fun aGuestsProfileShowsNoStatsAndALoggedInViewerSeesThem() = runTest(dispatcher) {
        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia"))
        val guest = viewModel(ProfileTarget.User("kasia"), guestSession(dispatcher))
        advanceUntilIdle()
        assertNull(assertIs<ProfileHeaderState.Content>(guest.current.header).profile.stats)

        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia", lastDayStats = testStats()))
        val member = viewModel(ProfileTarget.User("kasia"), loggedInSession(dispatcher))
        advanceUntilIdle()
        assertNotNull(assertIs<ProfileHeaderState.Content>(member.current.header).profile.stats)
    }

    @Test
    fun theViewersRelationComesFromTheProfile() = runTest(dispatcher) {
        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia", isFollowed = true, isBlocked = false))
        val vm = viewModel(ProfileTarget.User("kasia"), loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(RelationState(followed = true, blocked = false), vm.current.relation)
    }

    @Test
    fun aListOfPostsThatIsEmptyIsTheEmptyState() = runTest(dispatcher) {
        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia"))
        val vm = viewModel(ProfileTarget.User("kasia"), guestSession(dispatcher))
        advanceUntilIdle()
        assertEquals(FeedLoadState.Empty, vm.current.list.loadState)
    }



    @Test
    fun followingIsShownAtOnceSentAsTheServersSpellingAndAnnounced() = runTest(dispatcher) {

        users.profiles["fox"] = ApiResult.Ok(testUserProfile("Fox"))
        val vm = viewModel(ProfileTarget.User("fox"), loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.toggleFollow(true) { logins++ }
        assertTrue(vm.current.relation.followed)
        advanceUntilIdle()
        assertTrue("follow:Fox" in users.calls, users.calls.toString())
        assertIs<SnackbarText.RelationChanged>(harness.messages.current.value?.text)
        assertEquals(0, logins)
    }

    @Test
    fun aGuestWhoTapsFollowOrBlockIsSentToTheLoginAndNothingIsSent() = runTest(dispatcher) {
        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia"))
        val vm = viewModel(ProfileTarget.User("kasia"), guestSession(dispatcher))
        advanceUntilIdle()
        vm.toggleFollow(true) { logins++ }
        vm.toggleBlock(true) { logins++ }
        advanceUntilIdle()
        assertEquals(2, logins)
        assertEquals(RelationState(), vm.current.relation)
        assertEquals(listOf("user:kasia"), users.calls)
    }

    @Test
    fun aBlockedViewerIsToldSoNotJustRefused() = runTest(dispatcher) {
        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia"))
        users.writeResult = ApiResult.Err(ApiError.Forbidden)
        val vm = viewModel(ProfileTarget.User("kasia"), loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.toggleFollow(true) { logins++ }
        advanceUntilIdle()
        assertFalse(vm.current.relation.followed, "put back")
        assertEquals(SnackbarText.WriteFailed(WriteKind.FollowUser, FailureReason.Forbidden, "kasia"), harness.messages.current.value?.text)
    }

    @Test
    fun blockingASecondTimeUnblocks() = runTest(dispatcher) {
        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia", isBlocked = true))
        val vm = viewModel(ProfileTarget.User("kasia"), loggedInSession(dispatcher))
        advanceUntilIdle()
        assertTrue(vm.current.relation.blocked)
        vm.toggleBlock(false) { logins++ }
        advanceUntilIdle()
        assertFalse(vm.current.relation.blocked)
        assertTrue("unblock:kasia" in users.calls)
    }

    @Test
    fun aTapBeforeTheProfileIsThereDoesNothing() = runTest(dispatcher) {
        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia"))
        users.gate = CompletableDeferred()
        val vm = viewModel(ProfileTarget.User("kasia"), loggedInSession(dispatcher))
        runCurrent()
        vm.toggleFollow(true) { logins++ }
        assertEquals(RelationState(), vm.current.relation)
        users.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("user:kasia"), users.calls)
    }



    @Test
    fun theOwnProfileAsksTheAccountWhoItIsNotTheLoginText() = runTest(dispatcher) {

        users.account = ApiResult.Ok(Account(username = "Kasia123"))
        users.profiles["Kasia123"] = ApiResult.Ok(testUserProfile("Kasia123", lastDayStats = testStats()))
        posts.feedPages[1] = profileOf("a")
        val vm = viewModel(ProfileTarget.Own, loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(listOf("me", "user:Kasia123"), users.calls)
        assertTrue(vm.current.isOwn)
        assertEquals("Kasia123", assertIs<ProfileHeaderState.Content>(vm.current.header).profile.username)
        assertEquals(listOf("Kasia123"), posts.feedQueries.single().users)
    }

    @Test
    fun followAndBlockDoNothingOnYourOwnProfile() = runTest(dispatcher) {
        users.account = ApiResult.Ok(Account(username = "kasia"))
        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia"))
        val vm = viewModel(ProfileTarget.Own, loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.toggleFollow(true) { logins++ }
        vm.toggleBlock(true) { logins++ }
        advanceUntilIdle()
        assertEquals(RelationState(), vm.current.relation)
        assertEquals(0, logins)
        assertEquals(listOf("me", "user:kasia"), users.calls)
    }

    @Test
    fun anAccountThatCannotBeReadIsAnErrorWithRetryNeverANotFoundForYourself() = runTest(dispatcher) {
        users.account = ApiResult.Err(ApiError.Unauthorized)
        val vm = viewModel(ProfileTarget.Own, loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(ProfileHeaderState.Error(FeedError.Unauthorized), vm.current.header)

        users.account = ApiResult.Ok(Account(username = "kasia"))
        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia"))
        vm.retry()
        advanceUntilIdle()
        assertIs<ProfileHeaderState.Content>(vm.current.header)
    }

    @Test
    fun yourOwnProfileMissingOnTheServerIsAGenericErrorNotUserDoesNotExist() = runTest(dispatcher) {
        users.account = ApiResult.Ok(Account(username = "kasia"))
        val vm = viewModel(ProfileTarget.Own, loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(ProfileHeaderState.Error(FeedError.NotFound), vm.current.header)
    }

    @Test
    fun anotherAccountLoggedInLaterReplacesTheOwnProfileAndItsPosts() = runTest(dispatcher) {
        users.account = ApiResult.Ok(Account(username = "kasia"))
        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia"))
        posts.feedPages[1] = profileOf("k1")
        val session = guestWhoCanLogIn(dispatcher)
        session.login(FakeCredentials)
        val vm = viewModel(ProfileTarget.Own, session)
        advanceUntilIdle()
        assertEquals(listOf("k1"), vm.current.list.items.map { it.slug })


        session.logout()
        advanceUntilIdle()
        users.account = ApiResult.Ok(Account(username = "jan"))
        users.profiles["jan"] = ApiResult.Ok(testUserProfile("jan"))
        posts.feedPages[1] = listOf(testPost(slug = "j1", authorName = "jan"))
        session.login(Credentials("jan", "not-a-real-password"))
        advanceUntilIdle()
        assertEquals("jan", assertIs<ProfileHeaderState.Content>(vm.current.header).profile.username)
        assertEquals(listOf("j1"), vm.current.list.items.map { it.slug })
        assertEquals(listOf("jan"), posts.feedQueries.last().users)
    }



    @Test
    fun aProfileThatIsTheViewersOwnOffersNoFollowOrBlock() = runTest(dispatcher) {
        viewer.set("kasia")
        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia"))
        val vm = viewModel(ProfileTarget.User("kasia"), loggedInSession(dispatcher))
        advanceUntilIdle()
        assertTrue(vm.current.isOwn)
        vm.toggleFollow(true) { logins++ }
        vm.toggleBlock(true) { logins++ }
        advanceUntilIdle()
        assertEquals(RelationState(), vm.current.relation, "nothing changed on screen")
        assertEquals(0, logins)
        assertEquals(listOf("user:kasia"), users.calls, "and nothing was sent")
    }

    @Test
    fun anotherUsersProfileStillOffersThemToAViewerWhoIsKnown() = runTest(dispatcher) {
        viewer.set("jan")
        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia"))
        val vm = viewModel(ProfileTarget.User("kasia"), loggedInSession(dispatcher))
        advanceUntilIdle()
        assertFalse(vm.current.isOwn)
        vm.toggleFollow(true) { logins++ }
        advanceUntilIdle()
        assertTrue(vm.current.relation.followed)
        assertTrue("follow:kasia" in users.calls, users.calls.toString())
    }

    @Test
    fun yourNameIsRecognisedWhateverTheSpellingOfTheLinkOrTheServer() = runTest(dispatcher) {

        viewer.set("Kasia_K")
        users.profiles["kasia_k"] = ApiResult.Ok(testUserProfile("kasia_k"))
        val lower = viewModel(ProfileTarget.User("kasia_k"), loggedInSession(dispatcher))
        advanceUntilIdle()
        assertTrue(lower.current.isOwn)
        lower.toggleFollow(true) { logins++ }
        advanceUntilIdle()
        assertFalse(lower.current.relation.followed)

        users.profiles["KASIA_K"] = ApiResult.Ok(testUserProfile("Kasia_K"))
        val upper = viewModel(ProfileTarget.User("KASIA_K"), loggedInSession(dispatcher))
        advanceUntilIdle()
        assertTrue(upper.current.isOwn)
        upper.toggleBlock(true) { logins++ }
        advanceUntilIdle()
        assertFalse(users.calls.any { it.startsWith("follow:") || it.startsWith("block:") }, users.calls.toString())
    }

    @Test
    fun aNameThatMerelyStartsLikeYoursIsSomebodyElse() = runTest(dispatcher) {
        viewer.set("kasia")
        users.profiles["kasia2"] = ApiResult.Ok(testUserProfile("kasia2"))
        val vm = viewModel(ProfileTarget.User("kasia2"), loggedInSession(dispatcher))
        advanceUntilIdle()
        assertFalse(vm.current.isOwn)
    }

    @Test
    fun learningWhoTheViewerIsAfterTheProfileIsOnScreenTakesTheButtonsAway() = runTest(dispatcher) {

        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia"))
        val vm = viewModel(ProfileTarget.User("kasia"), loggedInSession(dispatcher))
        advanceUntilIdle()
        assertFalse(vm.current.isOwn, "not known yet")

        viewer.set("kasia")
        advanceUntilIdle()
        assertTrue(vm.current.isOwn)

        viewer.set(null)
        advanceUntilIdle()
        assertFalse(vm.current.isOwn, "a logout makes it somebody's profile again")
    }

    @Test
    fun aGuestIsNobodyAndStillTapsFollowIntoTheLogin() = runTest(dispatcher) {
        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia"))
        val vm = viewModel(ProfileTarget.User("kasia"), guestSession(dispatcher))
        advanceUntilIdle()
        assertFalse(vm.current.isOwn)
        vm.toggleFollow(true) { logins++ }
        assertEquals(1, logins)
    }

    @Test
    fun theOwnProfileOfTheTabIsOwnFromTheFirstFrame() = runTest(dispatcher) {
        users.account = ApiResult.Ok(Account(username = "kasia"))
        val vm = viewModel(ProfileTarget.Own, loggedInSession(dispatcher))
        assertTrue(vm.current.isOwn)
    }

    @Test
    fun theOwnProfileCarriesTheRankProgressOfTheAccountAndAnotherProfileDoesNot() = runTest(dispatcher) {
        users.account = ApiResult.Ok(Account(username = "kasia", nextRank = "Lider", rankProgress = "42"))
        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia", achievements = listOf(testAchievement())))
        users.profiles["jan"] = ApiResult.Ok(testUserProfile("jan"))
        val own = viewModel(ProfileTarget.Own, loggedInSession(dispatcher))
        val other = viewModel(ProfileTarget.User("jan"), loggedInSession(dispatcher))
        advanceUntilIdle()

        val progress = assertNotNull(assertIs<ProfileHeaderState.Content>(own.current.header).profile.rankProgress)
        assertEquals("Lider", progress.nextRank)
        assertEquals(42, progress.percent)
        assertEquals(1, assertIs<ProfileHeaderState.Content>(own.current.header).profile.achievements.size)
        assertNull(assertIs<ProfileHeaderState.Content>(other.current.header).profile.rankProgress, "GET /users/{username} carries no progress")
    }

    @Test
    fun aGuestProfileLoadsWithNoAchievementsAndNoProgress() = runTest(dispatcher) {
        users.profiles["jan"] = ApiResult.Ok(testUserProfile("jan"))
        val vm = viewModel(ProfileTarget.User("jan"), guestSession(dispatcher))
        advanceUntilIdle()
        val profile = assertIs<ProfileHeaderState.Content>(vm.current.header).profile
        assertEquals(emptyList(), profile.achievements)
        assertNull(profile.rankProgress)
        assertNull(profile.userbarUrl)
    }



    @Test
    fun loggingOutEmptiesTheOwnProfileSoTheNextAccountNeverSeesTheLastOne() = runTest(dispatcher) {
        users.account = ApiResult.Ok(Account(username = "kasia"))
        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia"))
        posts.feedPages[1] = profileOf("k1")
        val session = guestWhoCanLogIn(dispatcher)
        session.login(FakeCredentials)
        val vm = viewModel(ProfileTarget.Own, session)
        advanceUntilIdle()
        assertEquals(listOf("k1"), vm.current.list.items.map { it.slug })

        val callsBefore = users.calls.size
        val queriesBefore = posts.feedQueries.size
        session.logout()
        advanceUntilIdle()
        assertIs<ProfileHeaderState.Loading>(vm.current.header)
        assertEquals(emptyList(), vm.current.list.items)
        assertEquals(FeedLoadState.Initial, vm.current.list.loadState)
        assertTrue(vm.current.isOwn)
        assertEquals(callsBefore, users.calls.size, "a logged-out viewer is not asked who they are")
        assertEquals(queriesBefore, posts.feedQueries.size, "and the old posts are not asked for again")


        users.account = ApiResult.Ok(Account(username = "jan"))
        users.profiles["jan"] = ApiResult.Ok(testUserProfile("jan"))
        posts.feedPages[1] = listOf(testPost(slug = "j1", authorName = "jan"))
        users.gate = CompletableDeferred()
        session.login(Credentials("jan", "not-a-real-password"))
        runCurrent()
        assertIs<ProfileHeaderState.Loading>(vm.current.header, "nothing of the previous account while the new profile loads")
        assertEquals(emptyList(), vm.current.list.items)
        users.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals("jan", assertIs<ProfileHeaderState.Content>(vm.current.header).profile.username)
        assertEquals(listOf("j1"), vm.current.list.items.map { it.slug })
        assertEquals(listOf("jan"), posts.feedQueries.last().users)
    }

    @Test
    fun anAnswerThatArrivesAfterTheLogoutIsDropped() = runTest(dispatcher) {
        users.account = ApiResult.Ok(Account(username = "kasia"))
        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia"))
        posts.feedPages[1] = profileOf("k1")
        val session = guestWhoCanLogIn(dispatcher)
        session.login(FakeCredentials)
        users.gate = CompletableDeferred()
        val vm = viewModel(ProfileTarget.Own, session)
        runCurrent()
        assertIs<ProfileHeaderState.Loading>(vm.current.header, "the profile request is in flight")

        session.logout()
        runCurrent()
        users.gate!!.complete(Unit)
        advanceUntilIdle()
        assertIs<ProfileHeaderState.Loading>(vm.current.header, "the answer of the account that left is not shown")
        assertEquals(emptyList(), vm.current.list.items)
        assertEquals(emptyList(), posts.feedQueries, "and its posts are never asked for")
    }

    @Test
    fun aPageOfPostsThatArrivesAfterTheLogoutIsDropped() = runTest(dispatcher) {
        users.account = ApiResult.Ok(Account(username = "kasia"))
        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia"))
        posts.feedPages[1] = profileOf("k1")
        posts.gate = CompletableDeferred()
        val session = guestWhoCanLogIn(dispatcher)
        session.login(FakeCredentials)
        val vm = viewModel(ProfileTarget.Own, session)
        runCurrent()
        assertIs<ProfileHeaderState.Content>(vm.current.header)
        assertEquals(FeedLoadState.Initial, vm.current.list.loadState, "the posts are on their way")

        session.logout()
        runCurrent()
        posts.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(emptyList(), vm.current.list.items, "kasia's posts do not appear in a page nobody is logged in to see")
        assertIs<ProfileHeaderState.Loading>(vm.current.header)
    }

    @Test
    fun loggingOutOfAnotherUsersProfileKeepsItOnScreen() = runTest(dispatcher) {

        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia"))
        posts.feedPages[1] = profileOf("a")
        val session = guestWhoCanLogIn(dispatcher)
        session.login(FakeCredentials)
        val vm = viewModel(ProfileTarget.User("kasia"), session)
        advanceUntilIdle()
        session.logout()
        advanceUntilIdle()
        assertEquals("kasia", assertIs<ProfileHeaderState.Content>(vm.current.header).profile.username)
        assertEquals(listOf("a"), vm.current.list.items.map { it.slug })
    }



    @Test
    fun pullToRefreshReloadsTheProfileAndTheFirstPageKeepingWhatIsOnScreen() = runTest(dispatcher) {
        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia", numPosts = 1))
        posts.feedPages[1] = profileOf("a")
        val vm = viewModel(ProfileTarget.User("kasia"), guestSession(dispatcher))
        advanceUntilIdle()

        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia", numPosts = 2))
        posts.feedPages[1] = profileOf("n", "a")
        users.gate = CompletableDeferred()
        posts.gate = CompletableDeferred()
        vm.refresh()
        runCurrent()
        assertTrue(vm.current.list.refreshing)
        assertIs<ProfileHeaderState.Content>(vm.current.header, "the old header stays under the refresh")
        assertEquals(listOf("a"), vm.current.list.items.map { it.slug }, "and so do the old posts")
        users.gate!!.complete(Unit)
        posts.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(2, assertIs<ProfileHeaderState.Content>(vm.current.header).profile.postCount)
        assertEquals(listOf("n", "a"), vm.current.list.items.map { it.slug })
        assertFalse(vm.current.list.refreshing)
        assertEquals(2, users.calls.count { it == "user:kasia" })
    }

    private fun viewerAccount(avatar: String?, background: String? = null, userbar: String? = null) = ViewerAccount(
        username = "kasia", avatarUrl = avatar, backgroundUrl = background, userbarUrl = userbar, rank = null, rankColorHex = null,
        verified = false, sponsor = false, exSponsor = false,
    )

    @Test
    fun theOwnProfileLoadsItsHeaderAgainWhenTheAccountsPicturesChange() = runTest(dispatcher) {
        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia"))
        posts.feedPages[1] = profileOf("a")
        viewer.setAccount(viewerAccount(avatar = "https://cdn.hejto.pl/a.jpg"))
        val vm = viewModel(ProfileTarget.User("kasia"), loggedInSession(dispatcher))
        advanceUntilIdle()
        val before = users.calls.count { it == "user:kasia" }

        viewer.setAccount(viewerAccount(avatar = "https://cdn.hejto.pl/a.jpg", userbar = "https://cdn.hejto.pl/u.jpg"))
        advanceUntilIdle()
        assertEquals(before + 1, users.calls.count { it == "user:kasia" }, "a new userbar reloads the header")

        viewer.setAccount(viewerAccount(avatar = "https://cdn.hejto.pl/a.jpg", userbar = "https://cdn.hejto.pl/u.jpg"))
        advanceUntilIdle()
        assertEquals(before + 1, users.calls.count { it == "user:kasia" }, "the same pictures again reload nothing")
        assertIs<ProfileHeaderState.Content>(vm.current.header)
    }

    @Test
    fun aProfileOfSomebodyElseIgnoresTheViewersPictureChanges() = runTest(dispatcher) {
        users.profiles["jan"] = ApiResult.Ok(testUserProfile("jan"))
        posts.feedPages[1] = profileOf("a")
        viewer.setAccount(viewerAccount(avatar = "https://cdn.hejto.pl/a.jpg"))
        viewModel(ProfileTarget.User("jan"), loggedInSession(dispatcher))
        advanceUntilIdle()
        val before = users.calls.count { it == "user:jan" }

        viewer.setAccount(viewerAccount(avatar = "https://cdn.hejto.pl/b.jpg"))
        advanceUntilIdle()

        assertEquals(before, users.calls.count { it == "user:jan" })
    }

    @Test
    fun aRefreshOfAFailedProfileStartsItOver() = runTest(dispatcher) {
        users.profiles["kasia"] = ApiResult.Err(ApiError.Network(java.io.IOException()))
        val vm = viewModel(ProfileTarget.User("kasia"), guestSession(dispatcher))
        advanceUntilIdle()
        assertEquals(ProfileHeaderState.Error(FeedError.Network), vm.current.header)
        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia"))
        vm.refresh()
        advanceUntilIdle()
        assertIs<ProfileHeaderState.Content>(vm.current.header)
    }

    @Test
    fun loggingInReloadsTheProfileSoTheViewersRelationAppears() = runTest(dispatcher) {
        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia", isFollowed = false))
        val session = guestWhoCanLogIn(dispatcher)
        val vm = viewModel(ProfileTarget.User("kasia"), session)
        advanceUntilIdle()
        assertFalse(vm.current.relation.followed)

        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia", isFollowed = true, lastDayStats = testStats()))
        session.login(FakeCredentials)
        advanceUntilIdle()
        assertTrue(vm.current.relation.followed)
        assertNotNull(assertIs<ProfileHeaderState.Content>(vm.current.header).profile.stats)
    }

    @Test
    fun anAnswerToAnOlderProfileRequestNeverReplacesANewerOne() = runTest(dispatcher) {
        users.profiles["kasia"] = ApiResult.Err(ApiError.Server(500))
        val vm = viewModel(ProfileTarget.User("kasia"), guestSession(dispatcher))
        advanceUntilIdle()

        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia", numPosts = 7))
        vm.retry()
        vm.retry()
        advanceUntilIdle()
        assertEquals(7, assertIs<ProfileHeaderState.Content>(vm.current.header).profile.postCount)
    }

    @Test
    fun theMaskedPostsTheViewerRevealedSurviveProcessDeath() = runTest(dispatcher) {
        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia"))
        posts.feedPages[1] = listOf(testPost(slug = "m", nsfw = true))
        val handle = SavedStateHandle()
        val before = viewModel(ProfileTarget.User("kasia"), guestSession(dispatcher), handle)
        advanceUntilIdle()
        assertNotNull(before.current.list.items.single().card.maskReason)
        before.reveal("m")

        val after = viewModel(ProfileTarget.User("kasia"), guestSession(dispatcher), handle)
        advanceUntilIdle()
        assertNull(after.current.list.items.single().card.maskReason)
    }

    @Test
    fun aLogoutOfTheOwnProfileForgetsWhichMaskedPostsTheLastAccountRevealedAndSaysSo() = runTest(dispatcher) {
        users.account = ApiResult.Ok(Account(username = "kasia"))
        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia"))
        posts.feedPages[1] = listOf(testPost(slug = "m", nsfw = true))
        val handle = SavedStateHandle()
        val session = guestWhoCanLogIn(dispatcher)
        session.login(FakeCredentials)
        val vm = viewModel(ProfileTarget.Own, session, handle)
        advanceUntilIdle()
        vm.reveal("m")
        assertEquals(listOf("m"), handle.get<ArrayList<String>>("profile_revealed")?.toList())

        session.logout()
        advanceUntilIdle()

        assertEquals(emptyList(), handle.get<ArrayList<String>>("profile_revealed").orEmpty(), "the owner that saves the set is told")
        session.login(FakeCredentials)
        advanceUntilIdle()
        assertNotNull(vm.current.list.items.single().card.maskReason, "the next account starts masked")
    }

    @Test
    fun aProfileOpenedBeforeTheNameIsKnownAsksTheAccountOnceAndTurnsOutToBeTheViewers() = runTest(dispatcher) {
        users.account = ApiResult.Ok(Account(username = "kasia"))
        users.profiles["kasia"] = ApiResult.Ok(testUserProfile("kasia"))
        val empty = ViewerStore()
        val session = loggedInSession(dispatcher)
        val resolver = ViewerResolver(users, session, empty)
        harness = InteractionHarness(dispatcher, posts, session)
        val vm = ProfileViewModel(
            target = ProfileTarget.User("Kasia"), users = users, posts = posts, sessionManager = session, viewer = empty,
            interactions = harness.interactions, runner = InteractionRunner({ true }, appScope, harness.messages), messages = harness.messages,
            strings = TestFeedStrings, savedState = SavedStateHandle(), clock = clock, zone = { ZoneId.of("Europe/Warsaw") },
            viewerResolver = resolver,
        )
        assertFalse(vm.current.isOwn)
        advanceUntilIdle()
        assertTrue(vm.current.isOwn, "the lazy lookup made it the viewer's own, without waiting for the poll")
        assertEquals(1, users.calls.count { it == "me" })
    }
}
