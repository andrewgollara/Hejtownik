package pl.hejtownik.android.settings

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.messages.BubbleOfferState
import pl.hejtownik.android.messages.notify.BubbleLink
import pl.hejtownik.android.messages.FakeConversationRepository
import pl.hejtownik.android.messages.MemoryMessagingState
import pl.hejtownik.android.messages.MessagingAccessStore
import pl.hejtownik.android.messages.MessagingCleanup
import pl.hejtownik.android.messages.MessagingCoordinator
import pl.hejtownik.android.messages.MessagingState
import pl.hejtownik.android.messages.TestClock
import pl.hejtownik.android.messages.WorkScheduler
import pl.hejtownik.android.messages.conversation
import androidx.lifecycle.viewModelScope
import pl.hejtownik.android.messages.notify.SystemNotificationStatus
import pl.hejtownik.android.ui.messages.ConsentInputs
import pl.hejtownik.android.ui.messages.onEnablePressed
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.model.MessagingAccess
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

private class RecordingCleanup : MessagingCleanup {
    var notificationCancels = 0
    var shortcutAndDraftRemovals = 0

    var stateNow: (() -> MessagingState)? = null
    val statesAtCancel = mutableListOf<MessagingState>()
    val statesAtShortcutRemoval = mutableListOf<MessagingState>()
    override fun cancelNotifications() {
        notificationCancels++
        stateNow?.let { statesAtCancel += it() }
    }

    override fun removeShortcutsAndDrafts() {
        shortcutAndDraftRemovals++
        stateNow?.let { statesAtShortcutRemoval += it() }
    }
}

private class RecordingScheduler : WorkScheduler {
    val calls = mutableListOf<String>()
    override fun schedule(intervalMinutes: Int) {
        calls += "schedule:$intervalMinutes"
    }

    override fun cancel() {
        calls += "cancel"
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class MessagingSettingsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val scopes = mutableListOf<CoroutineScope>()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        scopes.forEach { it.cancel() }
    }

    private val clock = TestClock()
    private val local = InMemoryLocalSettings()
    private val stateStore = MemoryMessagingState(MessagingState(account = "kasia", access = MessagingAccess.Verified))
    private val access = MessagingAccessStore(clock, persist = stateStore)
    private val repo = FakeConversationRepository(clock)
    private val cleanup = RecordingCleanup()
    private var system = SystemNotificationStatus()
    private var rechecks = 0
    private var testBubblePosts = 0
    private var testBubbleResult = true

    private fun viewModel(session: SessionManager, sdk: Int = 34) = MessagingSettingsViewModel(
        local = local,
        stateStore = stateStore,
        accessStore = access,
        conversations = repo,
        sessionManager = session,
        cleanup = cleanup,
        recheck = { rechecks++ },
        readSystem = { system },
        postTestBubble = { testBubblePosts++; testBubbleResult },
        appScope = CoroutineScope(dispatcher + SupervisorJob()).also { scopes += it },
        sdk = sdk,
    )

    private suspend fun member(sdk: Int = 34) = viewModel(loggedInSession(dispatcher), sdk)

    private val MessagingSettingsViewModel.panel get() = state.value
    private val messaging get() = local.settings.value.messaging

    private fun unverified(verdict: MessagingAccess = MessagingAccess.Unknown) {
        stateStore.update { it.copy(access = verdict) }
        access.bind(null)
    }

    @Test
    fun theScreenStartsWithEveryPrivateAndQuietDefault() = runTest(dispatcher) {
        val panel = member().panel
        val s = panel.settings
        assertFalse(s.messagingEnabledByUser, "message notifications are off until the person says yes")
        assertFalse(s.repliesEnabled, "replies are off")
        assertFalse(s.bubblesEnabled, "bubbles are off until the offer is accepted")
        assertFalse(s.onlyFromFollowed)
        assertFalse(s.quietHours.enabled)
        assertEquals(22 * 60, s.quietHours.fromMinute)
        assertEquals(7 * 60, s.quietHours.toMinute)
        assertEquals(PollInterval.Quarter, s.pollInterval)
        assertEquals(MessageTextMode.HiddenOnLockScreen, s.textMode)
        assertEquals(BubbleOfferState.Hidden, panel.offer)
        assertEquals(MessagingNotice.None, panel.notice)
    }

    @Test
    fun theTimingRowsAreDisabledNotHiddenUntilAKindOfNotificationIsWanted() = runTest(dispatcher) {
        val vm = member()
        assertFalse(vm.panel.timingRowsEnabled)
        assertFalse(vm.panel.messageRowsEnabled)
        vm.setRepliesEnabled(true)
        advanceUntilIdle()
        assertTrue(vm.panel.timingRowsEnabled, "replies alone wake the interval, the quiet hours and the text mode")
        assertFalse(vm.panel.messageRowsEnabled, "but only messages have 'followed only' and bubbles")
        vm.setMessagesEnabled(true)
        advanceUntilIdle()
        assertTrue(vm.panel.messageRowsEnabled)
    }

    @Test
    fun thePermissionAndBubblesDependOnTheAndroidVersion() = runTest(dispatcher) {
        assertTrue(member(sdk = 33).panel.permissionRequired)
        assertFalse(member(sdk = 32).panel.permissionRequired)
        assertTrue(member(sdk = 30).panel.bubblesAvailable)
        assertFalse(member(sdk = 29).panel.bubblesAvailable)
    }

    @Test
    fun theMessagesSwitchIsTheConsentAndAsksForThePermissionWhereOneIsNeededAndMissing() = runTest(dispatcher) {
        val vm = member(sdk = 34)
        system = SystemNotificationStatus(appAllowed = false)
        assertTrue(vm.setMessagesEnabled(true), "Android 13+ without the permission: the screen must ask")
        advanceUntilIdle()
        assertTrue(messaging.messagingEnabledByUser, "the consent is recorded even before the answer")

        system = SystemNotificationStatus(appAllowed = true)
        assertFalse(vm.setMessagesEnabled(true), "already allowed: nothing to ask")
    }

    @Test
    fun belowAndroid13NothingIsAskedForButTheConsentIsRecorded() = runTest(dispatcher) {
        val vm = member(sdk = 32)
        system = SystemNotificationStatus(appAllowed = false)
        assertFalse(vm.setMessagesEnabled(true))
        assertTrue(messaging.messagingEnabledByUser)
    }

    @Test
    fun theRepliesSwitchFollowsTheSameConsentRules() = runTest(dispatcher) {
        val vm = member(sdk = 34)
        system = SystemNotificationStatus(appAllowed = false)
        assertTrue(vm.setRepliesEnabled(true))
        assertTrue(messaging.repliesEnabled)
        assertFalse(messaging.messagingEnabledByUser, "the two kinds are separate consents")
    }

    @Test
    fun consentWithNothingKnownAboutTheAccountIsTheUserActionThatProbesOnce() = runTest(dispatcher) {
        unverified()
        val vm = member()
        vm.setMessagesEnabled(true)
        advanceUntilIdle()
        assertEquals(listOf("checkAccess"), repo.calls)
        assertEquals(MessagingAccess.Verified, access.access.value)
        assertEquals(MessagingAccess.Verified, stateStore.state.value.access, "the verdict is persisted for the worker")

        vm.setRepliesEnabled(true)
        advanceUntilIdle()
        assertEquals(listOf("checkAccess"), repo.calls, "a verified account is not asked again")
    }

    @Test
    fun aVerifiedAccountAndAGuestAreNeverProbedBySwitchingOn() = runTest(dispatcher) {
        member().setMessagesEnabled(true)
        advanceUntilIdle()
        assertEquals(emptyList(), repo.calls)

        unverified()
        val guest = viewModel(guestSession(dispatcher))
        guest.setMessagesEnabled(true)
        advanceUntilIdle()
        assertEquals(emptyList(), repo.calls, "nobody is logged in: nothing is asked")
    }

    @Test
    fun aRefusedAccountIsNotAskedAgainBySwitchingOnWithinTheDay() = runTest(dispatcher) {
        unverified(MessagingAccess.NoAccess(clock.now()))
        val vm = member()
        assertFalse(vm.panel.messagesSwitchEnabled, "a refused account cannot turn messages on")
        assertTrue(vm.panel.repliesSwitchEnabled, "replies do not depend on the conversations verdict")
        vm.setMessagesEnabled(true)
        advanceUntilIdle()
        assertEquals(emptyList(), repo.calls)
    }

    @Test
    fun theRepliesSwitchNeverAsksAnythingAboutMessages() = runTest(dispatcher) {
        for (verdict in listOf(MessagingAccess.Unknown, MessagingAccess.NoAccess(clock.now()), MessagingAccess.Verified)) {
            local.update { it.copy(messaging = it.messaging.copy(repliesEnabled = false)) }
            unverified(verdict)
            val vm = member()
            assertTrue(vm.panel.repliesSwitchEnabled, "$verdict")
            vm.setRepliesEnabled(true)
            advanceUntilIdle()
            assertEquals(emptyList(), repo.calls, "$verdict: no probe, no list")
            assertTrue(local.settings.value.messaging.repliesEnabled)
            assertEquals(verdict, access.access.value, "the verdict is untouched")
        }
    }

    @Test
    fun aRefusedAccountCanStillTurnWhatIsOnOff() = runTest(dispatcher) {
        local.update { it.copy(messaging = it.messaging.copy(messagingEnabledByUser = true, repliesEnabled = true)) }
        unverified(MessagingAccess.NoAccess(clock.now()))
        val vm = member()
        assertTrue(vm.panel.messagesSwitchEnabled)
        assertTrue(vm.panel.repliesSwitchEnabled)
    }

    @Test
    fun aProbeThatFailsLeavesTheVerdictUnknownAndSaysWhy() = runTest(dispatcher) {
        unverified()
        repo.access = ApiResult.Err(ApiError.Network(java.io.IOException("offline")))
        val vm = member()
        vm.setMessagesEnabled(true)
        advanceUntilIdle()
        assertEquals(MessagingAccess.Unknown, access.access.value)
        assertEquals(MessagingNotice.Failed(FeedError.Network), vm.panel.notice)
    }

    @Test
    fun aRefusalFoundBySwitchingOnIsShownAndKept() = runTest(dispatcher) {
        unverified()
        repo.access = ApiResult.Ok(MessagingAccess.NoAccess(clock.now()))
        val vm = member()
        vm.setMessagesEnabled(true)
        advanceUntilIdle()
        assertIs<MessagingAccess.NoAccess>(access.access.value)
        assertEquals(MessagingNotice.NoAccess, vm.panel.notice)
    }

    @Test
    fun withdrawingTheLastKindTakesDownWhatIsStillShowingButNotWhileAnotherKindIsOn() = runTest(dispatcher) {
        val vm = member()
        vm.setMessagesEnabled(true)
        vm.setRepliesEnabled(true)
        advanceUntilIdle()
        vm.setMessagesEnabled(false)
        assertEquals(0, cleanup.notificationCancels, "replies are still wanted")
        vm.setRepliesEnabled(false)
        assertEquals(1, cleanup.notificationCancels)
        assertFalse(messaging.anyKindOn)
    }

    @Test
    fun theSystemIsLookedAtAgainAfterThePermissionDialogAndTheCoordinatorIsTold() = runTest(dispatcher) {
        val vm = member()
        system = SystemNotificationStatus(appAllowed = false, messagesChannelOn = false)
        vm.onSystemChanged()
        assertEquals(system, vm.panel.system)
        assertEquals(1, rechecks)
    }

    @Test
    fun aDisabledSystemChannelIsReportedAndABlockedAppIsReportedOnceNotPerChannel() = runTest(dispatcher) {
        local.update { it.copy(messaging = it.messaging.copy(messagingEnabledByUser = true)) }
        system = SystemNotificationStatus(appAllowed = true, messagesChannelOn = false, repliesChannelOn = true)
        var panel = member().panel
        assertTrue(panel.messagesChannelOff)
        assertFalse(panel.repliesChannelOff)
        assertFalse(panel.appBlockedBySystem)

        system = SystemNotificationStatus(appAllowed = false, messagesChannelOn = false, repliesChannelOn = false)
        panel = member().panel
        assertTrue(panel.appBlockedBySystem, "the whole app is blocked: one line, not three")
        assertFalse(panel.messagesChannelOff)
        assertFalse(panel.repliesChannelOff)
    }

    @Test
    fun aBlockedAppIsOnlyAProblemWhileSomethingIsWanted() = runTest(dispatcher) {
        system = SystemNotificationStatus(appAllowed = false)
        assertFalse(member().panel.appBlockedBySystem, "nothing is switched on: the phone's choice is no news")
    }

    @Test
    fun everySetterWritesThroughTheLocalStoreAtOnce() = runTest(dispatcher) {
        val vm = member()
        vm.setOnlyFromFollowed(true)
        assertTrue(messaging.onlyFromFollowed)
        vm.setQuietHoursEnabled(true)
        assertTrue(messaging.quietHours.enabled)
        vm.setQuietFrom(23 * 60 + 30)
        vm.setQuietTo(6 * 60 + 15)
        assertEquals(QuietHoursSetting(enabled = true, fromMinute = 23 * 60 + 30, toMinute = 6 * 60 + 15), messaging.quietHours)
        vm.setPollInterval(PollInterval.TwoHours)
        assertEquals(PollInterval.TwoHours, messaging.pollInterval)
        vm.setTextMode(MessageTextMode.Never)
        assertEquals(MessageTextMode.Never, messaging.textMode)
        advanceUntilIdle()
        assertEquals(messaging, vm.panel.settings, "the screen shows what was stored")
    }

    @Test
    fun aMinuteOutsideTheDayIsIgnored() = runTest(dispatcher) {
        val vm = member()
        vm.setQuietFrom(-1)
        vm.setQuietFrom(24 * 60)
        vm.setQuietTo(99_999)
        assertEquals(QuietHoursSetting(), messaging.quietHours)
    }

    @Test
    fun aSettingAfterAResultClearsTheResultLine() = runTest(dispatcher) {
        val vm = member()
        vm.clearData()
        advanceUntilIdle()
        assertEquals(MessagingNotice.Cleared, vm.panel.notice)
        vm.setPollInterval(PollInterval.Half)
        assertEquals(MessagingNotice.None, vm.panel.notice)
    }

    @Test
    fun theStatusNamesTheFirstMissingLinkOfTheChain() = runTest(dispatcher) {
        system = SystemNotificationStatus(bubblesAllowed = false)
        val vm = member()
        assertEquals(BubbleLink.MessagesOff, vm.panel.bubbleLink)
        vm.setMessagesEnabled(true)
        advanceUntilIdle()
        assertEquals(BubbleLink.BubblesSwitchOff, vm.panel.bubbleLink)
        assertEquals(BubbleLink.PlatformTooOld, member(sdk = 28).panel.bubbleLink)
    }

    @Test
    fun theTestBubbleIsPostedWithoutAnySettingAndReportsWhatHappened() = runTest(dispatcher) {
        val vm = member()
        vm.sendTestBubble()
        assertEquals(1, testBubblePosts)
        assertEquals(MessagingNotice.TestBubbleSent, vm.panel.notice)
        testBubbleResult = false
        vm.sendTestBubble()
        assertEquals(MessagingNotice.TestBubbleNotPosted, vm.panel.notice)
    }

    @Test
    fun theTestBubbleIsNotPostedWhereAChainLinkIsMissingAndNamesIt() = runTest(dispatcher) {
        system = SystemNotificationStatus(appAllowed = false)
        val vm = member()
        vm.sendTestBubble()
        assertEquals(0, testBubblePosts)
        assertEquals(MessagingNotice.TestBubbleNotPosted, vm.panel.notice)
        assertEquals(BubbleLink.NotificationsBlocked, vm.panel.testBubbleLink)
    }

    @Test
    fun turningBubblesOnOpensTheOfferAndChangesNothingYet() = runTest(dispatcher) {
        val vm = member()
        vm.setBubbles(true)
        assertEquals(BubbleOfferState.Asking, vm.panel.offer, "the sheet says what a bubble shows before any answer")
        assertFalse(messaging.bubblesEnabled)
    }

    @Test
    fun yesEnablesBubblesAndRemembersTheOfferForThisAccount() = runTest(dispatcher) {
        system = SystemNotificationStatus(bubblesAllowed = true)
        val vm = member()
        vm.setBubbles(true)
        vm.answerBubbleOffer(true)
        assertTrue(messaging.bubblesEnabled)
        assertTrue(stateStore.state.value.bubbleOffered)
        assertEquals(BubbleOfferState.Hidden, vm.panel.offer)
    }

    @Test
    fun yesWithTheSystemRefusingBubblesSaysSoWithALinkToTheSystemSettings() = runTest(dispatcher) {
        system = SystemNotificationStatus(bubblesAllowed = false)
        val vm = member()
        vm.setBubbles(true)
        vm.answerBubbleOffer(true)
        assertTrue(messaging.bubblesEnabled)
        assertEquals(BubbleOfferState.EnabledButSystemOff, vm.panel.offer)
        advanceUntilIdle()
        assertEquals(BubbleOfferState.EnabledButSystemOff, vm.panel.bubbleSystemNote, "and the row keeps saying it afterwards")
        vm.dismissBubbleOffer()
        assertEquals(BubbleOfferState.Hidden, vm.panel.offer)
        assertTrue(messaging.bubblesEnabled)
    }

    @Test
    fun noKeepsBubblesOffAndIsRemembered() = runTest(dispatcher) {
        val vm = member()
        vm.setBubbles(true)
        vm.answerBubbleOffer(false)
        assertFalse(messaging.bubblesEnabled)
        assertTrue(stateStore.state.value.bubbleOffered)
        assertEquals(BubbleOfferState.Hidden, vm.panel.offer)
        vm.setBubbles(true)
        assertEquals(BubbleOfferState.Asking, vm.panel.offer, "the settings may ask again on purpose, unlike the notification path")
    }

    @Test
    fun aSwipeAwayOfTheQuestionIsANo() = runTest(dispatcher) {
        val vm = member()
        vm.setBubbles(true)
        vm.dismissBubbleOffer()
        assertFalse(messaging.bubblesEnabled)
        assertTrue(stateStore.state.value.bubbleOffered)
        assertEquals(BubbleOfferState.Hidden, vm.panel.offer)
    }

    @Test
    fun turningBubblesOffIsImmediateAndNeedsNoQuestion() = runTest(dispatcher) {
        local.update { it.copy(messaging = it.messaging.copy(bubblesEnabled = true)) }
        val vm = member()
        vm.setBubbles(false)
        assertFalse(messaging.bubblesEnabled)
        assertEquals(BubbleOfferState.Hidden, vm.panel.offer)
    }

    @Test
    fun whereThePlatformHasNoBubblesTheSwitchDoesNothing() = runTest(dispatcher) {
        val vm = member(sdk = 29)
        vm.setBubbles(true)
        assertEquals(BubbleOfferState.Hidden, vm.panel.offer)
        assertFalse(messaging.bubblesEnabled)
    }

    @Test
    fun checkNowIsOneListRequestAndCountsTheUnreadOnes() = runTest(dispatcher) {
        repo.active += listOf(conversation("a", isRead = false), conversation("b"), conversation("c", isRead = false))
        val vm = member()
        vm.checkNow()
        advanceUntilIdle()
        assertEquals(listOf("list:active::0"), repo.calls, "one request, no details, nothing marked read")
        assertEquals(MessagingNotice.Checked(2), vm.panel.notice)
    }

    @Test
    fun checkNowOnAQuietAccountSaysThereIsNothingNew() = runTest(dispatcher) {
        repo.active += conversation("a")
        val vm = member()
        vm.checkNow()
        advanceUntilIdle()
        assertEquals(MessagingNotice.Checked(0), vm.panel.notice)
    }

    @Test
    fun checkNowThatFailsSaysWhyWithoutAServerText() = runTest(dispatcher) {
        repo.listFailure = ApiError.Network(java.io.IOException("offline"))
        val vm = member()
        vm.checkNow()
        advanceUntilIdle()
        assertEquals(MessagingNotice.Failed(FeedError.Network), vm.panel.notice)
    }

    @Test
    fun checkNowOnAnUnknownAccountProbesThenReadsTheListOnce() = runTest(dispatcher) {
        unverified()
        repo.active += conversation("a", isRead = false)
        val vm = member()
        vm.checkNow()
        advanceUntilIdle()
        assertEquals(listOf("checkAccess", "list:active::0"), repo.calls)
        assertEquals(MessagingNotice.Checked(1), vm.panel.notice)
        assertEquals(MessagingAccess.Verified, stateStore.state.value.access)
    }

    @Test
    fun checkNowOnARefusedAccountSendsNothingBeforeADayAndProbesAfterIt() = runTest(dispatcher) {
        unverified(MessagingAccess.NoAccess(clock.now()))
        val vm = member()
        vm.checkNow()
        advanceUntilIdle()
        assertEquals(emptyList(), repo.calls)
        assertEquals(MessagingNotice.TooSoon, vm.panel.notice)

        clock.advance(25.hours)
        repo.access = ApiResult.Ok(MessagingAccess.NoAccess(clock.now()))
        vm.checkNow()
        advanceUntilIdle()
        assertEquals(listOf("checkAccess"), repo.calls, "the probe, and no list for a refused account")
        assertEquals(MessagingNotice.NoAccess, vm.panel.notice)
    }

    @Test
    fun checkNowIsNothingForAGuestAndNeverRunsTwiceAtOnce() = runTest(dispatcher) {
        unverified()
        viewModel(guestSession(dispatcher)).checkNow()
        advanceUntilIdle()
        assertEquals(emptyList(), repo.calls)

        stateStore.update { it.copy(access = MessagingAccess.Verified) }
        access.bind(null)
        val vm = member()
        vm.checkNow()
        vm.checkNow()
        advanceUntilIdle()
        assertEquals(1, repo.calls.size, "a second tap while one is out is ignored")
    }

    @Test
    fun clearingRunsTheLogoutRoutineAndEmptiesTheStateButKeepsTheSettingsAndTheVerdict() = runTest(dispatcher) {
        local.update { it.copy(messaging = MessagingSettings(messagingEnabledByUser = true, pollInterval = PollInterval.Hour, textMode = MessageTextMode.Never)) }
        stateStore.update {
            it.copy(
                cardDismissed = true,
                bubbleOffered = true,
                baselined = true,
                notBefore = Instant.parse("2100-01-01T00:00:00Z"),
                unreadConversations = 3,
                unreadNotifications = 4,
                announced = mapOf("c1" to "m1", "c2" to "m2"),
                repliesWatermark = Instant.parse("2026-11-01T00:00:00Z"),
            )
        }
        val vm = member()
        vm.clearData()
        advanceUntilIdle()

        assertEquals(1, cleanup.notificationCancels, "our notifications come down")
        assertEquals(1, cleanup.shortcutAndDraftRemovals, "and the shortcuts and the drafts go")
        assertEquals(MessagingState(account = "kasia", access = MessagingAccess.Verified), stateStore.state.value, "nothing of the notification state is left")
        assertEquals(MessagingSettings(messagingEnabledByUser = true, pollInterval = PollInterval.Hour, textMode = MessageTextMode.Never), messaging, "the person's choices stay")
        assertEquals(MessagingNotice.Cleared, vm.panel.notice)
    }

    @Test
    fun clearingTwiceIsHarmless() = runTest(dispatcher) {
        val vm = member()
        vm.clearData()
        vm.clearData()
        advanceUntilIdle()
        assertEquals(MessagingState(account = "kasia", access = MessagingAccess.Verified), stateStore.state.value)
    }

    @Test
    fun clearingVoidsTheStateFirstSoARunInFlightCannotAnnounceAndGivesTheVerdictBackLast() = runTest(dispatcher) {
        stateStore.update { it.copy(announced = mapOf("c1" to "m1"), baselined = true) }
        cleanup.stateNow = { stateStore.state.value }
        val vm = member()
        vm.clearData()
        advanceUntilIdle()
        val voided = MessagingState(account = "kasia", access = MessagingAccess.Unknown)
        assertEquals(listOf(voided), cleanup.statesAtCancel, "the notifications come down only after the verdict is gone (a worker's re-check then fails)")
        assertEquals(listOf(voided), cleanup.statesAtShortcutRemoval, "and so do the shortcuts and the drafts")
        assertEquals(MessagingState(account = "kasia", access = MessagingAccess.Verified), stateStore.state.value, "the verdict comes back last")
    }

    @Test
    fun clearingBelongsToTheApplicationScopeNotToTheScreen() = runTest(dispatcher) {
        val appScope = CoroutineScope(dispatcher + SupervisorJob()).also { scopes += it }
        val vm = MessagingSettingsViewModel(
            local = local, stateStore = stateStore, accessStore = access, conversations = repo, sessionManager = loggedInSession(dispatcher),
            cleanup = cleanup, recheck = {}, readSystem = { system }, appScope = appScope, sdk = 34,
        )
        stateStore.update { it.copy(announced = mapOf("c1" to "m1")) }
        vm.clearData()

        vm.viewModelScope.cancel()
        advanceUntilIdle()
        assertEquals(emptyMap(), stateStore.state.value.announced)
        assertEquals(1, cleanup.shortcutAndDraftRemovals)
    }

    @Test
    fun aClearDoesNotRestoreTheVerdictOfAnAccountThatTookOverMeanwhile() = runTest(dispatcher) {
        val vm = member()
        vm.clearData()
        stateStore.update { MessagingState(account = "ola", access = MessagingAccess.Unknown) }
        advanceUntilIdle()
        assertEquals(MessagingAccess.Unknown, stateStore.state.value.access)
    }

    @Test
    fun consentWithAnUnsettledVerdictSaysSoUntilTheCheckSettlesIt() = runTest(dispatcher) {
        unverified()
        repo.access = ApiResult.Err(ApiError.Network(java.io.IOException("offline")))
        val vm = member()
        vm.setMessagesEnabled(true)
        advanceUntilIdle()
        assertTrue(vm.panel.messagesUnchecked, "consent is on and the access was never settled")

        repo.access = ApiResult.Ok(MessagingAccess.Verified)
        vm.checkNow()
        advanceUntilIdle()
        assertFalse(vm.panel.messagesUnchecked)
    }

    @Test
    fun noConsentNoUncheckedHint() = runTest(dispatcher) {
        unverified()
        val vm = member()
        assertFalse(vm.panel.messagesUnchecked)
    }

    @Test
    fun aPageOfUnreadConversationsIsAFloorNotACount() = runTest(dispatcher) {
        for (i in 1..20) repo.active += conversation("c$i", isRead = false)
        val vm = member()
        vm.checkNow()
        advanceUntilIdle()
        assertEquals(MessagingNotice.Checked(20, atLeast = true), vm.panel.notice)

        repo.active.removeAt(0)
        vm.checkNow()
        advanceUntilIdle()
        assertEquals(MessagingNotice.Checked(19), vm.panel.notice, "below the page size the number is exact")
    }

    @Test
    fun theSwitchAsksForThePermissionExactlyWhenTheCardsRuleDoes() = runTest(dispatcher) {
        for (sdk in listOf(28, 32, 33, 34)) {
            for (allowed in listOf(true, false)) {
                system = SystemNotificationStatus(appAllowed = allowed)
                val vm = member(sdk = sdk)
                val card = onEnablePressed(
                    ConsentInputs(
                        loggedIn = true, access = MessagingAccess.Verified, consent = true, dismissed = false,
                        permissionRequired = sdk >= 33, permissionGranted = allowed,
                    ),
                ).requestPermission
                assertEquals(card, vm.setMessagesEnabled(true), "sdk $sdk, allowed $allowed")
                assertEquals(card, vm.setRepliesEnabled(true), "replies, sdk $sdk, allowed $allowed")
            }
        }
    }

    @Test
    fun theTextModeIsNotAmongTheRowsThatWaitForAKindOfNotification() = runTest(dispatcher) {
        val vm = member()
        assertFalse(vm.panel.timingRowsEnabled)
        vm.setTextMode(MessageTextMode.Never)
        assertEquals(MessageTextMode.Never, messaging.textMode, "choosing 'Nigdy' before consenting works")
    }

    private class CoordinatorRig(
        session: SessionManager,
        val state: MemoryMessagingState,
        val local: InMemoryLocalSettings,
        val cleanup: RecordingCleanup,
        scope: CoroutineScope,
    ) {
        val scheduler = RecordingScheduler()
        val coordinator = MessagingCoordinator(
            sessions = session.state,
            settings = local.settings.map { it.messaging }.distinctUntilChanged(),
            store = state,
            scheduler = scheduler,
            cleanup = cleanup,
            permission = { true },
            scope = scope,
        )
    }

    @Test
    fun theIntervalTheScreenPicksRescheduleTheWorkAndAnUnrelatedChangeDoesNot() = runTest(dispatcher) {
        val scope = CoroutineScope(dispatcher + SupervisorJob()).also { scopes += it }
        val session = loggedInSession(dispatcher)
        val rig = CoordinatorRig(session, stateStore, local, cleanup, scope)
        rig.coordinator.start()
        val vm = viewModel(session)
        advanceUntilIdle()
        assertEquals(listOf("cancel"), rig.scheduler.calls, "nothing wanted yet")

        vm.setMessagesEnabled(true)
        advanceUntilIdle()
        assertEquals("schedule:15", rig.scheduler.calls.last())

        vm.setPollInterval(PollInterval.Hour)
        advanceUntilIdle()
        assertEquals("schedule:60", rig.scheduler.calls.last())

        val before = rig.scheduler.calls.size
        vm.setOnlyFromFollowed(true)
        vm.setQuietHoursEnabled(true)
        vm.setBubbles(false)
        advanceUntilIdle()
        assertEquals(before, rig.scheduler.calls.size, "(enabled, interval) did not change: nothing is enqueued again")

        vm.setMessagesEnabled(false)
        advanceUntilIdle()
        assertEquals("cancel", rig.scheduler.calls.last(), "switching the last kind off cancels the periodic work")
    }

    @Test
    fun changingTheTextModeTakesDownTheNotificationsThatShowTheOldModesText() = runTest(dispatcher) {
        val scope = CoroutineScope(dispatcher + SupervisorJob()).also { scopes += it }
        val session = loggedInSession(dispatcher)
        local.update { it.copy(messaging = it.messaging.copy(messagingEnabledByUser = true)) }
        val rig = CoordinatorRig(session, stateStore, local, cleanup, scope)
        rig.coordinator.start()
        val vm = viewModel(session)
        advanceUntilIdle()
        val before = cleanup.notificationCancels

        vm.setTextMode(MessageTextMode.Never)
        advanceUntilIdle()
        assertEquals(before + 1, cleanup.notificationCancels)

        vm.setTextMode(MessageTextMode.Never)
        advanceUntilIdle()
        assertEquals(before + 1, cleanup.notificationCancels, "the same mode again is no change")
    }
}
