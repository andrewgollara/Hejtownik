package pl.hejtownik.android.settings

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import pl.hejtownik.android.detail.MemorySecretStore
import pl.hejtownik.android.detail.NeverLogin
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.interact.FailureReason
import pl.hejtownik.android.interact.InteractionRunner
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.interact.WriteKind
import pl.hejtownik.android.profile.ViewerAccount
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.designsystem.component.ThrobberStyle
import pl.hejtownik.designsystem.theme.AvatarShape
import pl.hejtownik.designsystem.theme.CardDensity
import pl.hejtownik.designsystem.theme.CornerStyle
import pl.hejtownik.designsystem.theme.HejtoLook
import pl.hejtownik.designsystem.theme.HejtoPalette
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.android.community.CommunityPick
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.Session
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.auth.SessionStore
import pl.hejtownik.core.model.AccountFlag
import pl.hejtownik.core.route.RouteController
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RoutePolicy
import pl.hejtownik.core.model.AccountSettings
import pl.hejtownik.core.model.DefaultPostType
import pl.hejtownik.core.model.DefaultSort
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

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

    private val account = FakeAccountSettingsRepository()
    private val local = InMemoryLocalSettings()
    private val viewer = ViewerStore()
    private val messages = SnackbarController()
    private var logins = 0
    private val reported = mutableListOf<AccountSettings>()

    private fun viewModel(session: SessionManager, route: RoutePolicy = RoutePolicy.Off) = SettingsViewModel(
        accountSettings = account,
        sessionManager = session,
        local = local,
        viewer = viewer,
        runner = InteractionRunner({ session.state.value is SessionState.LoggedIn }, appScope, messages),
        reportAccount = { reported += it },
        route = route,
        notices = messages,
    )

    private val SettingsViewModel.current get() = state.value

    private fun SettingsViewModel.ready(): AccountSettings = assertIs<AccountPanel.Ready>(current.account).settings

    private fun body(key: String, value: Boolean) = JsonObject(mapOf(key to JsonPrimitive(value)))

    private suspend fun loggedInWithPassword(): SessionManager {
        val store = SessionStore(MemorySecretStore())
        store.saveSession(Session(accessToken = "fake-token", expiresAtEpochMillis = 4_102_444_800_000L, username = "kasia"))
        store.savePassword("not-a-real-password")
        return SessionManager(NeverLogin, store, workContext = dispatcher).also { it.restore() }
    }



    @Test
    fun aGuestHasNoAccountSettingsAndNothingIsAskedForThem() = runTest(dispatcher) {
        val vm = viewModel(guestSession(dispatcher))
        advanceUntilIdle()
        assertEquals(AccountPanel.Guest, vm.current.account)
        assertNull(vm.current.accountName)
        assertFalse(vm.current.passwordStored)
        assertEquals(0, account.reads)
    }

    @Test
    fun aGuestCanStillChangeTheLocalSettingsAndNothingIsSent() = runTest(dispatcher) {
        val vm = viewModel(guestSession(dispatcher))
        advanceUntilIdle()

        vm.setTheme(ThemeChoice.Dark)
        vm.setDynamicColor(true)
        vm.setPreviewsFromOtherSites(true)
        advanceUntilIdle()

        assertEquals(LocalSettings(ThemeChoice.Dark, dynamicColor = true, previewsFromOtherSites = true), local.settings.value)
        assertEquals(local.settings.value, vm.current.local, "the screen shows what the store holds")
        assertEquals(emptyList(), account.updates)
    }

    @Test
    fun theDefaultCommunityIsALocalChoiceThatCanBeSetAndRemovedAndSendsNothing() = runTest(dispatcher) {
        val vm = viewModel(guestSession(dispatcher))
        advanceUntilIdle()
        val pick = CommunityPick("hydepark", "Hydepark", listOf("discussion", "link"))
        vm.setDefaultCommunity(pick)
        advanceUntilIdle()
        assertEquals(pick, local.settings.value.defaultCommunity)
        assertEquals(pick, vm.current.local.defaultCommunity)
        vm.setDefaultCommunity(null)
        assertNull(local.settings.value.defaultCommunity)
        assertEquals(emptyList(), account.updates)
    }

    @Test
    fun aGuestCannotWriteTheAccountAndIsSentToTheLogin() = runTest(dispatcher) {
        val vm = viewModel(guestSession(dispatcher))
        advanceUntilIdle()
        vm.setFlag(AccountFlag.ShowNsfw, true) { logins++ }
        advanceUntilIdle()
        assertEquals(1, logins)
        assertEquals(emptyList(), account.updates)
    }

    @Test
    fun theLocalSettingsFollowTheStoreWhoeverChangesIt() = runTest(dispatcher) {
        val vm = viewModel(guestSession(dispatcher))
        advanceUntilIdle()
        local.update { it.copy(theme = ThemeChoice.Light) }
        advanceUntilIdle()
        assertEquals(ThemeChoice.Light, vm.current.local.theme)
    }



    @Test
    fun aMemberSeesLoadingThenTheirSettings() = runTest(dispatcher) {
        account.settingsResult = ApiResult.Ok(AccountSettings(showNsfw = true, defaultSort = DefaultSort.Top7d))
        account.settingsGate = CompletableDeferred()
        val vm = viewModel(loggedInSession(dispatcher))
        runCurrent()
        assertEquals(AccountPanel.Loading, vm.current.account)
        assertEquals("kasia", vm.current.accountName)

        account.settingsGate!!.complete(Unit)
        advanceUntilIdle()

        assertEquals(AccountPanel.Ready(AccountSettings(showNsfw = true, defaultSort = DefaultSort.Top7d)), vm.current.account)
        assertEquals(1, account.reads)
    }

    @Test
    fun theNameOfTheAccountIsWhatTheAccountSaysNotWhatWasTypedAtTheLogin() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals("kasia", vm.current.accountName, "until the account has answered: the session's own name")
        viewer.set("Kasia_z_Hejto")
        advanceUntilIdle()
        assertEquals("Kasia_z_Hejto", vm.current.accountName)
    }

    @Test
    fun aFailedReadIsAKindOfErrorNeverATextAndRetryLoadsAgain() = runTest(dispatcher) {
        account.settingsResult = ApiResult.Err(ApiError.Network(RuntimeException("secret-looking detail")))
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(AccountPanel.Failed(FeedError.Network), vm.current.account)

        account.settingsResult = ApiResult.Ok(AccountSettings(blurNsfw = false))
        account.settingsGate = CompletableDeferred()
        vm.retry()
        runCurrent()
        assertEquals(AccountPanel.Loading, vm.current.account, "retrying shows the spinner again")
        account.settingsGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(false, vm.ready().blurNsfw)
        assertEquals(2, account.reads)
    }

    @Test
    fun everyKindOfReadFailureHasItsOwnKind() = runTest(dispatcher) {
        val table = mapOf(
            ApiError.Server(503) to FeedError.Server,
            ApiError.RateLimited(null) to FeedError.RateLimited,
            ApiError.Decoding("/account/settings", "boom") to FeedError.Decoding,
            ApiError.NotFound to FeedError.NotFound,
        )
        for ((error, kind) in table) {
            account.settingsResult = ApiResult.Err(error)
            val vm = viewModel(loggedInSession(dispatcher))
            advanceUntilIdle()
            assertEquals(AccountPanel.Failed(kind), vm.current.account, error.toString())
        }
    }

    @Test
    fun aMoreRecentRetryWinsOverASlowEarlierRead() = runTest(dispatcher) {
        account.settingsResult = ApiResult.Err(ApiError.Server(500))
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()


        val slow = CompletableDeferred<Unit>()
        account.settingsGate = slow
        account.settingsResult = ApiResult.Ok(AccountSettings(showNsfw = false))
        vm.retry()
        runCurrent()
        account.settingsGate = null
        account.settingsResult = ApiResult.Ok(AccountSettings(showNsfw = true))
        vm.retry()
        advanceUntilIdle()
        slow.complete(Unit)
        advanceUntilIdle()

        assertEquals(AccountSettings(showNsfw = true), vm.ready(), "the answer of the older request is dropped")
    }

    @Test
    fun whenTheSessionEndsTheAccountSettingsAreGoneAndTheNextLoginReadsThemAgain() = runTest(dispatcher) {
        val session = pl.hejtownik.android.detail.guestWhoCanLogIn(dispatcher)
        val vm = viewModel(session)
        advanceUntilIdle()
        assertEquals(AccountPanel.Guest, vm.current.account)

        session.login(pl.hejtownik.android.detail.FakeCredentials)
        advanceUntilIdle()
        assertEquals(AccountPanel.Ready(AccountSettings()), vm.current.account)
        assertEquals(1, account.reads)

        session.logout()
        advanceUntilIdle()
        assertEquals(AccountPanel.Guest, vm.current.account)
        assertNull(vm.current.accountName, "the account that left leaves nothing on the screen")
    }



    @Test
    fun aFlagChangesOnScreenBeforeTheServerAnswersAndSendsOnlyThatField() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        account.updateGate = CompletableDeferred()

        vm.setFlag(AccountFlag.ShowNsfw, true) { logins++ }
        assertTrue(vm.ready().showNsfw, "shown in the tap, before anything is sent")
        assertEquals(emptyList(), account.updates)
        runCurrent()
        assertEquals(listOf(body("show_nsfw", true)), account.updates.map { it.body })

        account.updateGate!!.complete(Unit)
        advanceUntilIdle()
        assertTrue(vm.ready().showNsfw)
        assertNull(messages.current.value, "a saved setting needs no announcement")
        assertEquals(0, logins)
    }

    @Test
    fun everyFlagSendsItsOwnKeyAndChangesOnlyItself() = runTest(dispatcher) {
        for (flag in AccountFlag.entries) {
            account.updates.clear()
            val before = AccountSettings()
            account.settingsResult = ApiResult.Ok(before)
            val vm = viewModel(loggedInSession(dispatcher))
            advanceUntilIdle()

            vm.setFlag(flag, !before.get(flag)) { logins++ }
            advanceUntilIdle()

            assertEquals(listOf(body(flag.wire, !before.get(flag))), account.updates.map { it.body }, flag.name)
            assertEquals(before.with(flag, !before.get(flag)), vm.ready(), flag.name)
        }
    }

    @Test
    fun aRefusedChangeIsPutBackAndExplainedWithAWayToTryAgain() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        account.updateResult = ApiResult.Err(ApiError.Network(RuntimeException("x")))

        vm.setFlag(AccountFlag.BlurNsfw, false) { logins++ }
        advanceUntilIdle()

        assertTrue(vm.ready().blurNsfw, "back to what the server holds")
        val shown = assertNotNull(messages.current.value)
        assertEquals(SnackbarText.WriteFailed(WriteKind.Setting, FailureReason.Network, "blur_nsfw"), shown.text)
        assertNotNull(shown.action, "Ponów")

        account.updateResult = ApiResult.Ok(Unit)
        messages.performAction(shown)
        advanceUntilIdle()
        assertFalse(vm.ready().blurNsfw, "the retry put the change on screen again and the server took it")
        assertEquals(2, account.updates.size)
        assertEquals(0, logins)
    }

    @Test
    fun aRefusedSaveOfTheBoxOrTheWeeklyDigestPutsTheSwitchBackAndNamesTheSetting() = runTest(dispatcher) {
        for (flag in listOf(AccountFlag.ShowNotificationsBox, AccountFlag.SubscribeWeeklyWrapped)) {
            val vm = viewModel(loggedInSession(dispatcher))
            advanceUntilIdle()
            account.updateResult = ApiResult.Err(ApiError.Network(RuntimeException("x")))

            vm.setFlag(flag, false) { logins++ }
            advanceUntilIdle()

            assertTrue(vm.ready().get(flag), "${flag.name}: back to what the server holds")
            assertEquals(SnackbarText.WriteFailed(WriteKind.Setting, FailureReason.Network, flag.wire), messages.current.value?.text)
            messages.current.value?.let { messages.dismissed(it) }
        }
    }

    @Test
    fun theAnswerNotFoundOrConflictIsAFailureForASettingNotAnAlreadyDoneState() = runTest(dispatcher) {
        for (error in listOf(ApiError.NotFound, ApiError.Conflict)) {
            val vm = viewModel(loggedInSession(dispatcher))
            advanceUntilIdle()
            account.updateResult = ApiResult.Err(error)
            vm.setFlag(AccountFlag.ShowWarContent, true) { logins++ }
            advanceUntilIdle()
            assertFalse(vm.ready().showWarContent, "$error: put back")
            assertIs<SnackbarText.WriteFailed>(messages.current.value?.text, error.toString())
            messages.current.value?.let { messages.dismissed(it) }
        }
    }

    @Test
    fun anEndedSessionPutsTheChangeBackAndOpensTheLoginWithoutAMessage() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        account.updateResult = ApiResult.Err(ApiError.Unauthorized)

        vm.setFlag(AccountFlag.CensorSwearWords, false) { logins++ }
        advanceUntilIdle()

        assertTrue(vm.ready().censorSwearWords)
        assertEquals(1, logins)
        assertNull(messages.current.value)
    }

    @Test
    fun aSecondTapOnTheSameSettingWhileItIsBeingSavedIsIgnored() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        account.updateGate = CompletableDeferred()

        vm.setFlag(AccountFlag.AutomaticallyRunGifs, true) { logins++ }
        runCurrent()
        vm.setFlag(AccountFlag.AutomaticallyRunGifs, false) { logins++ }
        runCurrent()
        assertEquals(1, account.updates.size)

        account.updateGate!!.complete(Unit)
        advanceUntilIdle()
        assertTrue(vm.ready().automaticallyRunGifs)
    }

    @Test
    fun twoDifferentSettingsAreSavedIndependently() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        account.updateGate = CompletableDeferred()
        vm.setFlag(AccountFlag.ShowNsfw, true) { logins++ }
        vm.setFlag(AccountFlag.Newsletter, true) { logins++ }
        runCurrent()
        assertEquals(2, account.updates.size)
        account.updateGate!!.complete(Unit)
        advanceUntilIdle()
        assertTrue(vm.ready().showNsfw && vm.ready().subscribeNewsletter)
    }

    @Test
    fun settingAFlagToWhatItAlreadyIsSendsNothing() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.setFlag(AccountFlag.BlurNsfw, true) { logins++ }
        advanceUntilIdle()
        assertEquals(emptyList(), account.updates)
    }

    @Test
    fun noWriteIsPossibleWhileTheSettingsAreNotThereYet() = runTest(dispatcher) {
        account.settingsGate = CompletableDeferred()
        val vm = viewModel(loggedInSession(dispatcher))
        runCurrent()
        vm.setFlag(AccountFlag.ShowNsfw, true) { logins++ }
        vm.setDefaultSort(DefaultSort.Random) { logins++ }
        advanceUntilIdle()
        assertEquals(emptyList(), account.updates)
        assertEquals(AccountPanel.Loading, vm.current.account)
    }

    @Test
    fun theDefaultSortAndPostTypeAreChosenFromTheKnownValuesOnly() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()

        vm.setDefaultSort(DefaultSort.Random) { logins++ }
        advanceUntilIdle()
        assertEquals(DefaultSort.Random, vm.ready().defaultSort)
        assertEquals(JsonObject(mapOf("default_sort" to JsonPrimitive("rand"))), account.updates.last().body)

        vm.setDefaultPostType(DefaultPostType.Discussion) { logins++ }
        advanceUntilIdle()
        assertEquals(DefaultPostType.Discussion, vm.ready().defaultPostType)
        assertEquals(JsonObject(mapOf("default_post_type" to JsonPrimitive("discussion"))), account.updates.last().body)

        val sent = account.updates.size
        vm.setDefaultSort(DefaultSort.Unknown) { logins++ }
        vm.setDefaultPostType(DefaultPostType.Unknown) { logins++ }
        advanceUntilIdle()
        assertEquals(sent, account.updates.size, "the placeholder values are not choices and are never sent")
    }

    @Test
    fun aRefusedSortIsPutBackToTheOneTheServerHad() = runTest(dispatcher) {
        account.settingsResult = ApiResult.Ok(AccountSettings(defaultSort = DefaultSort.Unknown))
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        account.updateResult = ApiResult.Err(ApiError.Server(500))
        vm.setDefaultSort(DefaultSort.New) { logins++ }
        advanceUntilIdle()
        assertEquals(DefaultSort.Unknown, vm.ready().defaultSort, "a sort the app does not know stays as it was, not a guess")
        assertEquals(SnackbarText.WriteFailed(WriteKind.Setting, FailureReason.Server, "default_sort"), messages.current.value?.text)
    }



    @Test
    fun theScreenKnowsWhetherAPasswordIsKeptAndForgettingItKeepsTheSession() = runTest(dispatcher) {
        val session = loggedInWithPassword()
        val vm = viewModel(session)
        advanceUntilIdle()
        assertTrue(vm.current.passwordStored)

        vm.forgetPassword()
        advanceUntilIdle()

        assertFalse(vm.current.passwordStored)
        assertFalse(session.hasStoredPassword())
        assertIs<SessionState.LoggedIn>(session.state.value)
        assertIs<AccountPanel.Ready>(vm.current.account, "forgetting the password is no reason to forget the settings")
    }

    @Test
    fun withoutAKeptPasswordTheScreenSaysSo() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertFalse(vm.current.passwordStored)
    }



    @Test
    fun lockingTheEliteOptionsKeepsTheTextsAndTheRestOfTheLocalSettings() = runTest(dispatcher) {
        val vm = viewModel(guestSession(dispatcher))
        advanceUntilIdle()
        local.update { it.copy(theme = ThemeChoice.Dark, elite = EliteSettings(unlocked = true, memorialTexts = listOf("a"))) }
        advanceUntilIdle()
        assertTrue(vm.current.local.elite.unlocked)
        vm.lockElite()
        advanceUntilIdle()
        assertEquals(EliteSettings(unlocked = false, memorialTexts = listOf("a")), vm.current.local.elite)
        assertEquals(ThemeChoice.Dark, vm.current.local.theme)
    }



    @Test
    fun lockingIsRefusedWithAReasonWhileTheRouteIsNotOffAndNothingIsLocked() = runTest(dispatcher) {
        for (mode in listOf(RouteMode.Tor, RouteMode.WireGuard)) {
            local.update { it.copy(elite = EliteSettings(unlocked = true)) }
            val vm = viewModel(guestSession(dispatcher), route = RouteController(mode))
            advanceUntilIdle()
            assertFalse(vm.lockElite(), "$mode")
            advanceUntilIdle()
            assertTrue(vm.current.local.elite.unlocked, "$mode: a lock would hide the only door to the switch")
            assertEquals(SnackbarText.EliteLockRefused, messages.current.value?.text, "$mode")
            messages.dismissed(messages.current.value!!)
        }
    }

    @Test
    fun lockingWorksWhileTheRouteIsOffAndTheRowShowsTheMode() = runTest(dispatcher) {
        local.update { it.copy(elite = EliteSettings(unlocked = true)) }
        val route = RouteController(RouteMode.Off)
        val vm = viewModel(guestSession(dispatcher), route = route)
        advanceUntilIdle()
        assertEquals(RouteMode.Off, vm.current.routeMode)
        assertTrue(vm.lockElite())
        advanceUntilIdle()
        assertFalse(vm.current.local.elite.unlocked)
        assertEquals(null, messages.current.value)
    }

    @Test
    fun theModeOfTheRouteFollowsTheRouteWhileTheScreenIsOpen() = runTest(dispatcher) {
        val route = RouteController(RouteMode.Off)
        val vm = viewModel(guestSession(dispatcher), route = route)
        advanceUntilIdle()
        route.beginSwitch(RouteMode.Tor)
        advanceUntilIdle()
        assertEquals(RouteMode.Tor, vm.current.routeMode)
        route.beginSwitch(RouteMode.Off)
        route.completeSwitch()
        advanceUntilIdle()
        assertEquals(RouteMode.Off, vm.current.routeMode)
    }

    @Test
    fun theModeOfTheRouteIsInTheStateOfTheScreen() = runTest(dispatcher) {
        val vm = viewModel(guestSession(dispatcher), route = RouteController(RouteMode.Tor))
        advanceUntilIdle()
        assertEquals(RouteMode.Tor, vm.current.routeMode)
    }



    @Test
    fun theHomeViewAndTheSizesAreLocalChoicesOfAGuestToo() = runTest(dispatcher) {
        val vm = viewModel(guestSession(dispatcher))
        advanceUntilIdle()
        vm.setHomeView(HomeChoice.Random)
        vm.setFontSize(FontSizeChoice.Large)
        vm.setInterfaceSize(InterfaceSizeChoice.Comfortable)
        advanceUntilIdle()
        assertEquals(LocalSettings(homeView = HomeChoice.Random, fontSize = FontSizeChoice.Large, interfaceSize = InterfaceSizeChoice.Comfortable), local.settings.value)
        assertEquals(emptyList(), account.updates, "nothing about them reaches the account")
    }

    @Test
    fun theThrobberChoiceIsLocalAndSendsNothingToTheAccount() = runTest(dispatcher) {
        val vm = viewModel(guestSession(dispatcher))
        advanceUntilIdle()
        vm.setThrobber(ThrobberStyle.Astronaut)
        advanceUntilIdle()
        assertEquals(LocalSettings(throbber = ThrobberStyle.Astronaut), local.settings.value)
        assertEquals(emptyList(), account.updates, "nothing about it reaches the account")
    }

    @Test
    fun choosingTheEmbedPolicyVoidsTheConsentsOfEveryScreen() = runTest(dispatcher) {
        val vm = viewModel(guestSession(dispatcher))
        advanceUntilIdle()
        val playback = pl.hejtownik.android.media.MediaPlayback()
        playback.confirm(pl.hejtownik.core.link.EmbedProvider.YouTube)
        vm.setEmbedPolicy(EmbedPolicy.Never)
        advanceUntilIdle()
        vm.setEmbedPolicy(EmbedPolicy.Ask)
        advanceUntilIdle()
        assertEquals(EmbedPolicy.Ask, local.settings.value.embedPolicy)
        assertEquals(false, playback.isConfirmed(pl.hejtownik.core.link.EmbedProvider.YouTube), "Ask, Never, Ask asks again")
    }

    @Test
    fun theAnimationChoicesAreLocalAndSendNothingToTheAccount() = runTest(dispatcher) {
        val vm = viewModel(guestSession(dispatcher))
        advanceUntilIdle()
        vm.setAnimatedAvatars(false)
        vm.setAnimatedImages(AnimatedImages.Never)
        advanceUntilIdle()
        assertEquals(LocalSettings(animatedAvatars = false, animatedImages = AnimatedImages.Never), local.settings.value)
        assertEquals(emptyList(), account.updates, "nothing about them reaches the account")
    }



    @Test
    fun theLookIsLocalAndEveryPartOfItIsChangedAloneForAGuestToo() = runTest(dispatcher) {
        val vm = viewModel(guestSession(dispatcher))
        advanceUntilIdle()
        vm.setCardDensity(CardDensity.Compact)
        vm.setCornerStyle(CornerStyle.Sharper)
        vm.setAvatarShape(AvatarShape.Squircle)
        vm.setShowCounters(false)
        vm.setShowRankBadges(false)
        vm.setBannerSource(BannerSource.None)
        advanceUntilIdle()
        val look = HejtoLook(density = CardDensity.Compact, corners = CornerStyle.Sharper, avatarShape = AvatarShape.Squircle, showCounters = false, showRankBadges = false)
        assertEquals(LocalSettings(look = look, bannerSource = BannerSource.None), local.settings.value)
        assertEquals(local.settings.value, vm.current.local)
        assertEquals(emptyList(), account.updates, "nothing about the look reaches the account")
    }

    @Test
    fun pickingAPaletteTurnsTheWallpaperColoursOffAndPickingTheWallpaperIsTheSwitch() = runTest(dispatcher) {
        val vm = viewModel(guestSession(dispatcher))
        advanceUntilIdle()
        assertFalse(local.settings.value.dynamicColor, "the Hejto palette is the default")
        vm.setDynamicColor(true)
        advanceUntilIdle()
        assertTrue(local.settings.value.dynamicColor)
        vm.setPalette(HejtoPalette.Sea)
        advanceUntilIdle()
        assertEquals(HejtoPalette.Sea, local.settings.value.look.palette)
        assertFalse(local.settings.value.dynamicColor, "a palette the person picked must show, not hide behind the wallpaper")
        vm.setDynamicColor(true)
        advanceUntilIdle()
        assertEquals(HejtoPalette.Sea, local.settings.value.look.palette, "the choice is kept for when the wallpaper colours go off again")
    }

    @Test
    fun resettingTheAppearanceRestoresTheLookAndTheSizesInOneStepAndKeepsTheThemeAndTheHomeView() = runTest(dispatcher) {
        val vm = viewModel(guestSession(dispatcher))
        advanceUntilIdle()
        vm.setTheme(ThemeChoice.Dark)
        vm.setHomeView(HomeChoice.Hot)
        vm.setFontSize(FontSizeChoice.Large)
        vm.setInterfaceSize(InterfaceSizeChoice.Comfortable)
        vm.setPalette(HejtoPalette.Violet)
        vm.setBannerSource(BannerSource.Default)
        vm.resetAppearance()
        advanceUntilIdle()
        assertEquals(LocalSettings(theme = ThemeChoice.Dark, homeView = HomeChoice.Hot), local.settings.value)
        assertEquals(emptyList(), account.updates, "nothing about the look reaches the account")
    }

    @Test
    fun theScreenKnowsTheViewersAccountForThePreviewOfTheBanner() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertNull(vm.current.viewer)
        viewer.setAccount(ViewerAccount(username = "kasia", avatarUrl = null, backgroundUrl = "https://cdn.hejto.pl/b.jpg", rank = "Lider", rankColorHex = "#aabbcc", verified = false, sponsor = true, exSponsor = false))
        advanceUntilIdle()
        assertEquals("kasia", vm.current.viewer?.username)
        viewer.set(null)
        advanceUntilIdle()
        assertNull(vm.current.viewer)
    }

    @Test
    fun theAccountSettingsThatWereReadAreHandedToTheFeedAndSoIsEveryChange() = runTest(dispatcher) {
        account.settingsResult = ApiResult.Ok(AccountSettings(showNsfw = false))
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(listOf(AccountSettings(showNsfw = false)), reported)

        vm.setFlag(AccountFlag.ShowNsfw, true) { logins++ }
        advanceUntilIdle()
        assertEquals(true, reported.last().showNsfw, "shown in the tap, so the feed follows the tap")
    }
}
