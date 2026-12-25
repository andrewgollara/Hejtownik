package pl.hejtownik.android.messages

import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import pl.hejtownik.android.messages.notify.ReplyItem
import pl.hejtownik.android.notifications.NotificationTarget
import pl.hejtownik.android.notifications.FakeNotificationRepository
import pl.hejtownik.android.notifications.TestNotificationStrings
import pl.hejtownik.android.notifications.testNotification
import pl.hejtownik.android.profile.FakeUserRepository
import pl.hejtownik.android.settings.MessageTextMode
import pl.hejtownik.android.settings.MessagingSettings
import pl.hejtownik.android.settings.QuietHoursSetting
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.OffsetPage
import pl.hejtownik.core.model.Account
import pl.hejtownik.core.model.Conversation
import pl.hejtownik.core.model.ConversationMessage
import pl.hejtownik.core.model.ConversationStatus
import pl.hejtownik.core.model.MessagingAccess
import pl.hejtownik.core.model.SentMessage
import pl.hejtownik.core.model.UserProfile
import pl.hejtownik.core.repo.ConversationListStatus
import pl.hejtownik.core.repo.ConversationRepository
import pl.hejtownik.core.repo.NotificationScope
import pl.hejtownik.core.route.RouteController
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RoutePolicy
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private class ListOnlyConversations : ConversationRepository {
    var page: List<Conversation> = emptyList()
    var failure: ApiError? = null
    var listCalls = 0

    var duringList: (() -> Unit)? = null

    override suspend fun list(status: ConversationListStatus, query: String?, offset: Int, pageSize: Int): ApiResult<OffsetPage<Conversation>> {
        listCalls++
        duringList?.invoke()
        failure?.let { return ApiResult.Err(it) }
        return ApiResult.Ok(OffsetPage(offset, pageSize, page.size, page))
    }

    override suspend fun checkAccess(): ApiResult<MessagingAccess> = throw AssertionError("the worker never probes (spec 16.1)")
    override suspend fun details(uuid: String, markAsRead: Boolean): ApiResult<Conversation> = throw AssertionError("the worker never reads details")
    override suspend fun markRead(uuid: String): ApiResult<Unit> = throw AssertionError("the worker never marks read")
    override suspend fun messages(uuid: String, offset: Int, pageSize: Int): ApiResult<OffsetPage<ConversationMessage>> = throw AssertionError("not for the worker")
    override suspend fun start(username: String): ApiResult<String> = throw AssertionError("not for the worker")
    override suspend fun send(uuid: String, content: String, attachmentUuids: List<String>): ApiResult<SentMessage> = throw AssertionError("not for the worker")
    override suspend fun archive(uuid: String): ApiResult<Unit> = throw AssertionError("not for the worker")
    override suspend fun unarchive(uuid: String): ApiResult<Unit> = throw AssertionError("not for the worker")
    override suspend fun delete(uuid: String): ApiResult<Unit> = throw AssertionError("not for the worker")
    override suspend fun deleteMessage(conversationUuid: String, messageUuid: String): ApiResult<Unit> = throw AssertionError("not for the worker")
}

private class RecordingNotifier : PollNotifier {
    val messages = mutableListOf<Pair<MessageCandidate, MessageTextMode>>()
    val replies = mutableListOf<List<ReplyItem>>()
    override fun announceMessage(candidate: MessageCandidate, mode: MessageTextMode) {
        messages += candidate to mode
    }

    override fun announceReplies(items: List<ReplyItem>, mode: MessageTextMode) {
        replies += items
    }
}

private class FakePollSession(var user: String? = "kasia") : PollSession {
    override suspend fun loggedInUser(): String? = user
}

class MessagePollRunnerTest {

    private val on = MessagingSettings(messagingEnabledByUser = true)

    private inner class Harness(
        var settings: MessagingSettings = on,
        state: MessagingState = MessagingState(account = "kasia", access = MessagingAccess.Verified, baselined = true),
        var foreground: Boolean = false,
        unreadConversations: Int = 1,
        unreadNotifications: Int = 0,
        val zone: ZoneId = ZoneId.of("Europe/Warsaw"),
        route: RoutePolicy = RoutePolicy.Off,
    ) {
        val clock = TestClock(Instant.parse("2026-11-17T12:00:00+01:00"))
        val store = MemoryMessagingState(state)
        val users = FakeUserRepository().apply { account = ApiResult.Ok(Account(username = "kasia", numUnreadConversations = unreadConversations, numUnreadNotifications = unreadNotifications)) }
        val conversations = ListOnlyConversations()
        val feed = FakeNotificationRepository()
        val notifier = RecordingNotifier()
        val session = FakePollSession()
        val runner = MessagePollRunner(
            session = session,
            users = users,
            conversations = conversations,
            notifications = feed,
            store = store,
            settings = { settings },
            isForeground = { foreground },
            notifier = notifier,
            notificationStrings = TestNotificationStrings,
            clock = clock,
            zone = { zone },
            route = route,
        )
    }

    private fun unread(uuid: String, lastUuid: String, from: String = "anna_test", status: ConversationStatus = ConversationStatus.Active, isRead: Boolean = false) =
        conversation(uuid, with = from, isRead = isRead, status = status, last = message(lastUuid, author = from, content = "Cześć, to ja", excerpt = "Cześć, to ja"))



    @Test
    fun aRunWithTheAppInTheForegroundIsOneRequestAndPostsNothing() = runTest {
        val h = Harness(foreground = true)
        h.conversations.page = listOf(unread("c1", "m1"))

        assertEquals(PollOutcome.Done, h.runner.run(0))

        assertEquals(listOf("me"), h.users.calls, "GET /account and nothing more")
        assertEquals(0, h.conversations.listCalls)
        assertTrue(h.notifier.messages.isEmpty())
        assertEquals(1, h.store.state.value.unreadConversations, "the counts are stored")
    }

    @Test
    fun aRunInsideQuietHoursIsOneRequestAndPostsNothingAndWhatWaitedIsAnnouncedAfterTheWindow() = runTest {
        val h = Harness(settings = on.copy(quietHours = QuietHoursSetting(enabled = true, fromMinute = 11 * 60, toMinute = 13 * 60)))
        h.conversations.page = listOf(unread("c1", "m1"))

        h.runner.run(0)
        assertEquals(listOf("me"), h.users.calls)
        assertTrue(h.notifier.messages.isEmpty())

        h.clock.advance(90.minutes)
        h.runner.run(0)
        assertEquals(listOf("m1"), h.notifier.messages.map { it.first.messageUuid }, "the message that arrived in the quiet hours is announced once the window ends")
    }

    @Test
    fun beforeNotBeforeNothingIsAskedAtAll() = runTest {
        val h = Harness(state = MessagingState(account = "kasia", access = MessagingAccess.Verified, baselined = true, notBefore = Instant.parse("2026-11-17T12:10:00+01:00")))
        assertEquals(PollOutcome.Done, h.runner.run(0))
        assertTrue(h.users.calls.isEmpty(), "no request before notBefore")
    }



    @Test
    fun withTorNotReadyARunMakesNoRequestAndAsksForOneRetryOnly() = runTest {
        for (mode in listOf(RouteMode.Tor, RouteMode.WireGuard, RouteMode.Proxy)) {
            val h = Harness(route = RouteController(mode))
            h.conversations.page = listOf(unread("c1", "m1"))

            assertEquals(PollOutcome.Retry, h.runner.run(0), "$mode: offline, try again once")
            assertEquals(PollOutcome.Done, h.runner.run(1), "$mode: and not a second time")

            assertTrue(h.users.calls.isEmpty(), "$mode: not even GET /account")
            assertEquals(0, h.conversations.listCalls)
            assertEquals(0, h.feed.listCalls.size, "$mode: nor the notifications feed")
            assertTrue(h.notifier.messages.isEmpty() && h.notifier.replies.isEmpty())
        }
    }

    @Test
    fun aBlockedRouteDoesNotEvenRestoreTheSessionOrTouchTheStoredState() = runTest {
        val h = Harness(route = RouteController(RouteMode.Tor), state = MessagingState(account = "kasia", access = MessagingAccess.Verified, baselined = true))
        val before = h.store.state.value
        h.runner.run(0)
        assertEquals(before, h.store.state.value)
    }

    @Test
    fun onceTheRouteIsReadyTheRunPollsOverIt() = runTest {
        val route = RouteController(RouteMode.Tor)
        val h = Harness(route = route)
        h.conversations.page = listOf(unread("c1", "m1"))
        assertEquals(PollOutcome.Retry, h.runner.run(0))
        route.reportReady(RouteMode.Tor, 9050)
        assertEquals(PollOutcome.Done, h.runner.run(0))
        assertEquals(listOf("me"), h.users.calls)
        assertEquals(listOf("m1"), h.notifier.messages.map { it.first.messageUuid })
    }

    @Test
    fun aSwitchOffCannotLetARunThroughBeforeTheOldEngineIsGone() = runTest {
        val route = RouteController(RouteMode.Tor).also { it.reportReady(RouteMode.Tor, 9050) }
        val h = Harness(route = route)
        route.beginSwitch(RouteMode.Off)
        assertEquals(PollOutcome.Retry, h.runner.run(0))
        assertTrue(h.users.calls.isEmpty())
        route.completeSwitch()
        assertEquals(PollOutcome.Done, h.runner.run(0))
        assertEquals(listOf("me"), h.users.calls)
    }



    @Test
    fun nothingRunsWithoutAConsentedKindOfNotification() = runTest {
        val h = Harness(settings = MessagingSettings())
        assertEquals(PollOutcome.Done, h.runner.run(0))
        assertTrue(h.users.calls.isEmpty())
    }

    @Test
    fun nothingRunsUntilThePersistedVerdictOfThisAccountIsVerified() = runTest {
        for (access in listOf(MessagingAccess.Unknown, MessagingAccess.NoAccess(null))) {
            val h = Harness(state = MessagingState(account = "kasia", access = access, baselined = true))
            assertEquals(PollOutcome.Done, h.runner.run(0))
            assertTrue(h.users.calls.isEmpty(), "$access: no request, and above all no probe (the strict repository would throw)")
        }
    }

    @Test
    fun aStateOfAnotherAccountIsResetAndNothingIsAsked() = runTest {
        val h = Harness(state = MessagingState(account = "ola", access = MessagingAccess.Verified, baselined = true).withSeen("c1", "m1"))
        assertEquals(PollOutcome.Done, h.runner.run(0))
        assertTrue(h.users.calls.isEmpty())
        assertEquals(MessagingState(account = "kasia"), h.store.state.value, "the other account's verdict and dedupe list are gone")
    }

    @Test
    fun aLoggedOutSessionStopsTheRunWithoutAnyRequest() = runTest {
        val h = Harness()
        h.session.user = null
        assertEquals(PollOutcome.Stop, h.runner.run(0))
        assertTrue(h.users.calls.isEmpty())
    }



    @Test
    fun anUnreadMessageOfSomebodyElseIsAnnouncedWithOneListRequestAndNeverADetailsCall() = runTest {
        val h = Harness(settings = on.copy(textMode = MessageTextMode.Always))
        h.conversations.page = listOf(unread("c1", "m1"))

        assertEquals(PollOutcome.Done, h.runner.run(0))

        assertEquals(1, h.conversations.listCalls)
        val (candidate, mode) = h.notifier.messages.single()
        assertEquals("c1", candidate.conversationUuid)
        assertEquals("anna_test", candidate.sender)
        assertEquals(MessageTextMode.Always, mode, "the mode travels to the notification adapter")
        assertEquals("m1", h.store.state.value.announced["c1"], "recorded as announced")
    }

    @Test
    fun theSameMessageIsNeverAnnouncedTwice() = runTest {
        val h = Harness()
        h.conversations.page = listOf(unread("c1", "m1"))
        h.runner.run(0)
        h.runner.run(0)
        assertEquals(1, h.notifier.messages.size)
    }

    @Test
    fun aNewerMessageReplacingAnUnreadOneWithoutChangingTheCountIsStillCaught() = runTest {
        val h = Harness()
        h.conversations.page = listOf(unread("c1", "m1"))
        h.runner.run(0)
        h.conversations.page = listOf(unread("c1", "m2"))
        h.runner.run(0)
        assertEquals(listOf("m1", "m2"), h.notifier.messages.map { it.first.messageUuid })
    }

    @Test
    fun aMessageTheForegroundScreenAlreadyShowedIsNeverAnnounced() = runTest {
        val h = Harness()
        h.conversations.page = listOf(unread("c1", "m1"))
        MessageSeen(h.store).listShown("kasia", h.conversations.page)
        h.runner.run(0)
        assertTrue(h.notifier.messages.isEmpty())
    }

    @Test
    fun noUnreadConversationsAndABaselineMeansNoListRequest() = runTest {
        val h = Harness(unreadConversations = 0)
        h.runner.run(0)
        assertEquals(0, h.conversations.listCalls, "a quiet run is one request")
    }

    @Test
    fun theFirstRunAfterEnablingRecordsTheConversationsSilentlyEvenWithoutUnreadOnes() = runTest {
        val h = Harness(state = MessagingState(account = "kasia", access = MessagingAccess.Verified), unreadConversations = 2)
        h.conversations.page = listOf(unread("c1", "m1"), unread("c2", "m2"))

        h.runner.run(0)

        assertTrue(h.notifier.messages.isEmpty(), "no burst of old messages when the feature is switched on")
        assertEquals(mapOf("c1" to "m1", "c2" to "m2"), h.store.state.value.announced)
        assertTrue(h.store.state.value.baselined)

        h.conversations.page = listOf(unread("c1", "m1"), unread("c2", "m3"))
        h.runner.run(0)
        assertEquals(listOf("m3"), h.notifier.messages.map { it.first.messageUuid }, "from then on only what is new")
    }

    @Test
    fun theBaselineIsTakenEvenWhenNothingIsUnreadYet() = runTest {
        val h = Harness(state = MessagingState(account = "kasia", access = MessagingAccess.Verified), unreadConversations = 0)
        h.conversations.page = listOf(unread("c1", "m1", isRead = true))
        h.runner.run(0)
        assertEquals(1, h.conversations.listCalls)
        assertTrue(h.store.state.value.baselined, "or the first message to arrive later would be swallowed as 'baseline'")
    }

    @Test
    fun myOwnMessagesAndConversationsThatAreNotActiveAreSkippedSoABlockedSenderIsNeverAnnouncedByAColdWorker() = runTest {
        val h = Harness(unreadConversations = 3)
        h.conversations.page = listOf(
            unread("c1", "m1", from = "kasia"),
            unread("c2", "m2", status = ConversationStatus.Blocked),
            unread("c3", "m3", status = ConversationStatus.Unknown("")),
        )
        h.runner.run(0)
        assertTrue(h.notifier.messages.isEmpty())
    }

    @Test
    fun onlyFollowedAsksOncePerSenderAnnouncesFollowedOnesAndFailsOpenOnALookupError() = runTest {
        val h = Harness(settings = on.copy(onlyFromFollowed = true), unreadConversations = 4)
        h.users.profiles["anna_test"] = ApiResult.Ok(UserProfile(username = "anna_test", isFollowed = true))
        h.users.profiles["bartek_test"] = ApiResult.Ok(UserProfile(username = "bartek_test", isFollowed = false))

        h.conversations.page = listOf(unread("c1", "m1", from = "anna_test"), unread("c2", "m2", from = "bartek_test"), unread("c3", "m3", from = "celina_test"), unread("c4", "m4", from = "anna_test"))

        h.runner.run(0)

        assertEquals(listOf("m1", "m3", "m4"), h.notifier.messages.map { it.first.messageUuid })
        assertEquals(1, h.users.calls.count { it == "user:anna_test" }, "one lookup per sender")
        assertEquals("m2", h.store.state.value.announced["c2"], "a message that was filtered out is not asked about again")
    }



    @Test
    fun aSessionLostWhileTheListIsInFlightPostsNothingAndWritesNothingIntoTheResetState() = runTest {
        val h = Harness()
        h.conversations.page = listOf(unread("c1", "m1"))

        h.conversations.duringList = { h.store.update { MessagingState() } }

        assertEquals(PollOutcome.Done, h.runner.run(0))

        assertTrue(h.notifier.messages.isEmpty(), "nothing is posted for the account that left")
        assertEquals(MessagingState(), h.store.state.value, "and the reset state stays exactly as the logout left it (no announced uuid, no counts, no baseline)")
    }

    @Test
    fun anAccountChangeWhileTheListIsInFlightVoidsTheRunToo() = runTest {
        val h = Harness()
        h.conversations.page = listOf(unread("c1", "m1"))
        h.conversations.duringList = { h.store.update { MessagingState(account = "ola") } }
        h.runner.run(0)
        assertTrue(h.notifier.messages.isEmpty())
        assertEquals(MessagingState(account = "ola"), h.store.state.value)
    }

    @Test
    fun aVerdictWithdrawnBetweenTwoNotificationsStopsTheRestOfTheBatch() = runTest {
        val h = Harness(unreadConversations = 2)
        h.conversations.page = listOf(unread("c1", "m1"), unread("c2", "m2", from = "bartek_test"))
        var posted = 0
        val runner = MessagePollRunner(
            session = h.session, users = h.users, conversations = h.conversations, notifications = h.feed, store = h.store,
            settings = { h.settings }, isForeground = { false },
            notifier = object : PollNotifier {
                override fun announceMessage(candidate: MessageCandidate, mode: MessageTextMode) {
                    posted++
                    h.store.update { it.copy(access = MessagingAccess.Unknown) }
                }

                override fun announceReplies(items: List<ReplyItem>, mode: MessageTextMode) = Unit
            },
            notificationStrings = TestNotificationStrings, clock = h.clock,
        )
        runner.run(0)
        assertEquals(1, posted, "the second notification is not posted")
        assertTrue(h.store.state.value.announced.isEmpty(), "nothing is recorded into a state whose verdict is gone")
    }

    @Test
    fun aCancelledRunPostsNothing() = runTest {
        val h = Harness()
        h.conversations.page = listOf(unread("c1", "m1"))
        val job = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined).launch(start = kotlinx.coroutines.CoroutineStart.LAZY) { h.runner.run(0) }
        h.conversations.duringList = { job.cancel() }
        job.start()
        job.join()
        assertTrue(h.notifier.messages.isEmpty())
    }



    @Test
    fun repliesThatArriveDuringTheForegroundOrQuietHoursAreAnnouncedLateNotLost() = runTest {
        val h = Harness(settings = MessagingSettings(repliesEnabled = true), unreadConversations = 0, unreadNotifications = 0, foreground = true)
        h.store.update { it.copy(repliesWatermark = Instant.parse("2026-11-17T11:00:00+01:00")) }


        h.users.account = ApiResult.Ok(Account(username = "kasia", numUnreadNotifications = 1))
        h.feed.pages[NotificationScope.My to 1] = listOf(reply("n1", minute = 30))
        h.runner.run(0)
        assertTrue(h.notifier.replies.isEmpty())
        assertEquals(0, h.store.state.value.unreadNotifications)


        h.foreground = false
        h.runner.run(0)
        assertEquals(1, h.notifier.replies.size)
    }



    @Test
    fun aServerErrorEndsTheRunQuietlyWithNoRetryAndNoSecondRequest() = runTest {
        val h = Harness()
        h.users.account = ApiResult.Err(ApiError.Server(503))
        assertEquals(PollOutcome.Done, h.runner.run(0))
        assertEquals(listOf("me"), h.users.calls)

        val g = Harness()
        g.conversations.failure = ApiError.Server(500)
        assertEquals(PollOutcome.Done, g.runner.run(0))
        assertEquals(1, g.conversations.listCalls, "no retry on a 5xx")
    }

    @Test
    fun aNetworkFailureAsksToRunAgainOnceAndThenGivesUp() = runTest {
        val h = Harness()
        h.users.account = ApiResult.Err(ApiError.Network(RuntimeException("offline")))
        assertEquals(PollOutcome.Retry, h.runner.run(0))
        assertEquals(PollOutcome.Done, h.runner.run(1), "at most two attempts")
    }

    @Test
    fun aTooManyRequestsAnswerPersistsNotBeforeAndSucceeds() = runTest {
        val h = Harness()
        h.users.account = ApiResult.Err(ApiError.RateLimited(retryAfter = 120.seconds))
        assertEquals(PollOutcome.Done, h.runner.run(0))
        assertEquals(h.clock.now() + 120.seconds, h.store.state.value.notBefore)

        h.users.calls.clear()
        h.runner.run(0)
        assertTrue(h.users.calls.isEmpty(), "and the next run, before that moment, asks nothing")
    }

    @Test
    fun aTooManyRequestsAnswerWithoutAHintWaitsAReasonableTime() = runTest {
        val h = Harness()
        h.conversations.failure = ApiError.RateLimited(retryAfter = null)
        h.conversations.page = listOf(unread("c1", "m1"))
        h.runner.run(0)
        val notBefore = assertNotNull(h.store.state.value.notBefore)
        assertEquals(MessagePollRunner.DEFAULT_RATE_LIMIT_WAIT, notBefore - h.clock.now())
    }

    @Test
    fun anExpiredSessionEndsTheRunWithoutRetrying() = runTest {
        val h = Harness()
        h.users.account = ApiResult.Err(ApiError.Unauthorized)
        assertEquals(PollOutcome.Done, h.runner.run(0))
        assertEquals(listOf("me"), h.users.calls)
    }



    private fun reply(uuid: String, type: String = "post_comment", minute: Int, readAt: Instant? = null, resourceName: String? = null) =
        testNotification(uuid = uuid, type = type, createdAt = Instant.parse("2026-11-17T11:%02d:00+01:00".format(minute)), readAt = readAt, resourceName = resourceName, sender = "anna_test", excerpt = "Odpowiedź $uuid")

    @Test
    fun anAnnouncedReplyCarriesThePostItIsAbout() = runTest {
        val h = Harness(settings = MessagingSettings(repliesEnabled = true), unreadConversations = 0, unreadNotifications = 2)
        h.store.update { it.copy(repliesWatermark = Instant.parse("2026-11-17T11:00:00+01:00")) }
        val raw = kotlinx.serialization.json.buildJsonObject {
            put("post_slug", kotlinx.serialization.json.JsonPrimitive("moj-wpis"))
        }
        h.feed.pages[NotificationScope.My to 1] = listOf(
            testNotification(uuid = "n1", createdAt = Instant.parse("2026-11-17T11:05:00+01:00"), sender = "anna_test", excerpt = "Odpowiedź", raw = raw),
        )
        h.runner.run(0)
        assertEquals(NotificationTarget.Post("moj-wpis"), h.notifier.replies.single().single().target)
    }

    @Test
    fun theFirstRepliesRunOnlyRecordsWhereTheFeedStandsAndLaterOnesAnnounceOneSummary() = runTest {
        val h = Harness(settings = MessagingSettings(repliesEnabled = true), unreadConversations = 0, unreadNotifications = 2)
        h.feed.pages[NotificationScope.My to 1] = listOf(reply("n1", minute = 5), reply("n2", minute = 6))

        h.runner.run(0)
        assertTrue(h.notifier.replies.isEmpty(), "what was there before the switch is not announced")
        assertEquals(Instant.parse("2026-11-17T11:06:00+01:00"), h.store.state.value.repliesWatermark)
        assertEquals(0, h.conversations.listCalls, "no messages kind: no conversations request")


        h.users.account = ApiResult.Ok(Account(username = "kasia", numUnreadNotifications = 7))
        h.feed.pages[NotificationScope.My to 1] = listOf(
            reply("n3", minute = 20),
            reply("n4", type = "comment_mention", minute = 21),
            reply("n5", type = "post_like", minute = 22),
            reply("n6", minute = 23, readAt = Instant.parse("2026-11-17T11:30:00+01:00")),
            reply("n7", minute = 24, resourceName = "conversation_message"),
            reply("n1", minute = 5),
        )
        h.runner.run(0)
        val summary = h.notifier.replies.single()
        assertEquals(2, summary.size, "a comment and a mention; not the like, not the read one, not the message")
        assertEquals(Instant.parse("2026-11-17T11:24:00+01:00"), h.store.state.value.repliesWatermark)

        h.users.account = ApiResult.Ok(Account(username = "kasia", numUnreadNotifications = 7))
        h.runner.run(0)
        assertEquals(1, h.notifier.replies.size, "nothing new: nothing again (and no request when the count did not rise)")
    }

    @Test
    fun repliesAreFollowedForAnAccountWhoseVerdictIsUnknownOrRefusedAndConversationsAreNeverTouched() = runTest {
        for (access in listOf(MessagingAccess.Unknown, MessagingAccess.NoAccess(null))) {

            val h = Harness(
                settings = MessagingSettings(messagingEnabledByUser = true, repliesEnabled = true),
                state = MessagingState(account = "kasia", access = access),
                unreadConversations = 3, unreadNotifications = 2,
            )
            h.feed.pages[NotificationScope.My to 1] = listOf(reply("n1", minute = 5))
            assertEquals(PollOutcome.Done, h.runner.run(0))
            assertEquals(Instant.parse("2026-11-17T11:05:00+01:00"), h.store.state.value.repliesWatermark, "$access: the feed was read and baselined")

            h.users.account = ApiResult.Ok(Account(username = "kasia", numUnreadConversations = 3, numUnreadNotifications = 5))
            h.feed.pages[NotificationScope.My to 1] = listOf(reply("n2", minute = 20), reply("n1", minute = 5))
            h.runner.run(0)
            assertEquals(1, h.notifier.replies.size, "$access: the new reply is announced")
            assertEquals(0, h.conversations.listCalls, "$access: /conversations is never touched (the strict repository would also throw on a probe)")
            assertTrue(h.notifier.messages.isEmpty())
            assertEquals(access, h.store.state.value.access, "the verdict is left exactly as it was")
            assertFalse(h.store.state.value.baselined, "no messages baseline is taken without a verdict")
        }
    }

    @Test
    fun aRefusedFeedWithAnUnknownVerdictEndsTheRunQuietlyWithoutRefreshRetryOrConversationCall() = runTest {
        for (error in listOf(ApiError.Unauthorized, ApiError.Forbidden)) {
            val h = Harness(settings = MessagingSettings(messagingEnabledByUser = true, repliesEnabled = true), state = MessagingState(account = "kasia"), unreadConversations = 2, unreadNotifications = 1)
            h.feed.failure = error
            assertEquals(PollOutcome.Done, h.runner.run(0), "$error")
            assertEquals(1, h.feed.listCalls.size, "$error: no retry loop")
            assertEquals(listOf(false), h.feed.listRefreshFlags, "$error: the worker's feed call never refreshes, so it cannot end the session")
            assertEquals(0, h.conversations.listCalls)
            assertEquals("kasia", h.store.state.value.account, "the state is left alone")
        }
    }

    @Test
    fun repliesOnlyWithAnUnknownVerdictNeverAsksForAConversationEvenInAFirstRun() = runTest {
        val h = Harness(settings = MessagingSettings(repliesEnabled = true), state = MessagingState(account = "kasia"), unreadConversations = 4, unreadNotifications = 1)
        h.feed.pages[NotificationScope.My to 1] = listOf(reply("n1", minute = 5))
        h.runner.run(0)
        assertEquals(0, h.conversations.listCalls)
        assertEquals(1, h.feed.listCalls.size)
    }

    @Test
    fun messagesWithoutTheVerdictStillDoNothingEvenWhenRepliesAreOffAndNoRequestIsMade() = runTest {
        val h = Harness(settings = on, state = MessagingState(account = "kasia", access = MessagingAccess.NoAccess(null)))
        h.runner.run(0)
        assertTrue(h.users.calls.isEmpty())
        assertEquals(0, h.conversations.listCalls)
        assertTrue(h.feed.listCalls.isEmpty())
    }

    @Test
    fun aRepliesRunWhoseStateWasResetWhileTheFeedIsInFlightPostsNothing() = runTest {
        val h = Harness(settings = MessagingSettings(repliesEnabled = true), state = MessagingState(account = "kasia", repliesWatermark = Instant.parse("2026-11-17T11:00:00+01:00")), unreadNotifications = 3)
        h.feed.pages[NotificationScope.My to 1] = listOf(reply("n9", minute = 30))
        h.feed.duringList = { h.store.update { MessagingState() } }
        h.runner.run(0)
        assertTrue(h.notifier.replies.isEmpty())
        assertEquals(MessagingState(), h.store.state.value)
    }

    @Test
    fun withTheRepliesSwitchOffTheNotificationsFeedIsNeverRead() = runTest {
        val h = Harness(unreadNotifications = 9)
        h.runner.run(0)
        assertTrue(h.feed.listCalls.isEmpty())
    }
}
