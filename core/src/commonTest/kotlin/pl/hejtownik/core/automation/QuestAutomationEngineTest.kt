package pl.hejtownik.core.automation

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.LoginError
import pl.hejtownik.core.model.QuestStatus
import pl.hejtownik.core.model.UserQuest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class QuestAutomationEngineTest {

    private fun Harness.givePioruny(threshold: Int = 5, progress: Int = 0) {
        api.quests = mutableListOf(runningQuest(threshold = threshold, progress = progress, now = clock.current))
    }



    @Test
    fun withTheSwitchOffNothingIsAskedAndNothingIsSent() = runTest {
        val h = Harness(settings = AutomationSettings())
        h.givePioruny()

        assertEquals(AutomationStep.Off, h.engine.step())

        assertEquals(emptyList(), h.api.calls)
        assertEquals(0, h.store.saves)
    }

    @Test
    fun withNobodyLoggedInNothingIsAsked() = runTest {
        val h = Harness(account = null)
        h.givePioruny()

        assertEquals(AutomationStep.Off, h.engine.step())
        assertEquals(emptyList(), h.api.calls)
    }

    @Test
    fun aKindThatIsSwitchedOffDoesNothingEvenForAMatchingQuest() = runTest {
        val h = Harness(settings = AutomationSettings(enabled = true, piorun = false, start = false, comment = false, comments = listOf("a", "b")))
        h.givePioruny()

        val step = h.engine.step()

        assertIs<AutomationStep.Idle>(step)
        assertEquals(0, h.api.count("like"))
        assertEquals(0, h.api.count("start"))
        assertEquals(0, h.api.count("comment"))
    }



    @Test
    fun likesUntilTheQuestsOwnThresholdAndNeverBeyondIt() = runTest {
        val h = Harness()
        h.givePioruny(threshold = 5)

        val end = h.run()

        assertEquals(5, h.api.liked.size, "exactly the threshold")
        assertEquals(5, h.api.liked.toSet().size, "never the same post twice")
        assertIs<AutomationStep.Idle>(end.outcome)
        assertEquals(IdleReason.QuestComplete, (end.outcome as AutomationStep.Idle).why)

        val before = h.api.count("like")
        h.run()
        assertEquals(before, h.api.count("like"))
    }

    @Test
    fun theProgressIsReadBeforeAndAfterEveryAction() = runTest {
        val h = Harness()
        h.givePioruny(threshold = 2)

        h.run()

        val log = h.api.calls
        for ((i, call) in log.withIndex()) {
            if (call.startsWith("like:")) {
                assertEquals("quests", log.subList(0, i).last { !it.startsWith("posts") }, "read before $call")
                assertEquals("quests", log[i + 1], "read right after $call")
            }
        }
    }

    @Test
    fun aQuestAlreadyMostlyDoneIsOnlyFinishedNotExceeded() = runTest {
        val h = Harness()
        h.givePioruny(threshold = 10, progress = 8)

        h.run()

        assertEquals(2, h.api.liked.size)
    }

    @Test
    fun aQuestWithoutAThresholdIsNeverAutomated() = runTest {
        val h = Harness()
        h.givePioruny(threshold = 0)

        val step = h.engine.step()

        assertEquals(IdleReason.NoThreshold, (step as AutomationStep.Idle).why)
        assertEquals(0, h.api.count("like"))
    }

    @Test
    fun whenTheServerDoesNotCountTheProbeItStopsAfterTheProbeActionsAndStaysOff() = runTest {
        val h = Harness()
        h.api.counts = false
        h.givePioruny(threshold = 30)

        val end = h.run()

        assertEquals(AutomationStep.Stopped(StopReason.NoProgress, h.clock.current + QuestAutomationLimits.STOP_DURATION), end.outcome)
        assertEquals(QuestAutomationLimits.PROBE_ACTIONS, h.api.liked.size)
    }

    @Test
    fun aCounterThatStopsGrowingAfterTheProbeStopsAfterThreeStalledActions() = runTest {
        val h = Harness()
        h.givePioruny(threshold = 30)
        h.api.onLike = { if (h.api.liked.size >= 2) h.api.counts = false }

        val end = h.run()

        assertEquals(StopReason.NoProgress, (end.outcome as AutomationStep.Stopped).reason)
        assertEquals(2 + QuestAutomationLimits.STALL_LIMIT, h.api.liked.size)
    }

    @Test
    fun theOwnLikeCapHoldsEvenIfTheProgressReadIsStale() = runTest {

        val h = Harness()
        h.api.counts = false
        h.givePioruny(threshold = 2)

        h.run()

        assertEquals(2, h.api.liked.size, "exactly what the quest asks, even though the progress read stays at 0")
    }

    @Test
    fun likesSkipPostsAlreadyLikedOwnOnesAndOnesWithLikesOffOrSensitive() = runTest {
        val h = Harness()
        h.api.posts = mutableListOf(
            AutomationPost("done", liked = true, commented = false, own = false),
            AutomationPost("mine", liked = false, commented = false, own = true),
            AutomationPost("nolikes", liked = false, commented = false, own = false, likesEnabled = false),
            AutomationPost("nsfw", liked = false, commented = false, own = false, sensitive = true),
            AutomationPost("good", liked = false, commented = false, own = false),
        )
        h.givePioruny(threshold = 5)

        h.engine.step()

        assertEquals(listOf("good"), h.api.liked)
    }

    @Test
    fun withNoPostToLikeItIdlesAndGivesNothing() = runTest {
        val h = Harness()
        h.api.posts = mutableListOf()
        h.givePioruny()

        val step = h.engine.step()

        assertEquals(IdleReason.NoCandidates, (step as AutomationStep.Idle).why)
        assertEquals(0, h.api.count("like"))
        assertEquals(0, h.store.state.actions.size, "no request was made for an action, so none is counted")
    }

    @Test
    fun aQuestOfAnotherKindIsNotAutomated() = runTest {
        val h = Harness()
        h.api.quests = mutableListOf(runningQuest(name = "Wyzwanie specjalne", threshold = 30, now = h.clock.current))

        val step = h.engine.step()

        assertEquals(IdleReason.NotAutomated, (step as AutomationStep.Idle).why)
        assertEquals(0, h.api.count("like") + h.api.count("comment") + h.api.count("start"))
    }



    @Test
    fun theGapBetweenActionsIsBetweenTwentyAndNinetySecondsWhateverTheRandomSays() = runTest {
        for (bits in listOf(0, Int.MAX_VALUE, -1, 123456789)) {
            val h = Harness(random = FixedRandom(bits))
            h.givePioruny(threshold = 8)
            h.run()
            val times = h.api.likeTimes
            assertEquals(8, times.size)
            for ((a, b) in times.zipWithNext()) {
                val gap = b - a
                assertTrue(gap >= QuestAutomationLimits.MIN_GAP, "gap $gap below the minimum (bits $bits)")
                assertTrue(gap <= QuestAutomationLimits.MAX_GAP, "gap $gap above the maximum (bits $bits)")
            }
        }
    }

    @Test
    fun theGapVariesWithTheRandom() = runTest {
        val h = Harness()
        h.givePioruny(threshold = 12)
        h.run()
        val gaps = h.api.likeTimes.zipWithNext { a, b -> b - a }.toSet()
        assertTrue(gaps.size > 3, "the gaps are not one fixed number: $gaps")
    }

    @Test
    fun aStepBeforeTheGapIsOverWaitsAndSendsNothing() = runTest {
        val h = Harness()
        h.givePioruny(threshold = 8)
        h.engine.step()
        h.clock.current += 5.seconds
        val callsBefore = h.api.calls.size

        val step = h.engine.step()

        assertIs<AutomationStep.Waiting>(step)
        assertEquals(WaitReason.Gap, step.why)
        assertEquals(callsBefore, h.api.calls.size, "not even a read")
    }

    @Test
    fun atMostTwelveActionsInAnyHourAndFortyInADay() = runTest {
        val h = Harness()
        h.givePioruny(threshold = 500)
        val start = h.clock.current


        while (h.clock.current - start < 25.hours) {
            val end = h.run()
            val wait = when (val outcome = end.outcome) {
                is AutomationStep.Waiting -> outcome.retryIn
                is AutomationStep.Idle -> outcome.recheckIn
                else -> fail("unexpected $outcome")
            }
            h.clock.current += wait
        }

        val times = h.api.likeTimes
        assertTrue(times.isNotEmpty())
        for (t in times) {
            assertTrue(times.count { it >= t && it < t + 1.hours } <= QuestAutomationLimits.MAX_PER_HOUR, "more than 12 in the hour from $t")
            assertTrue(times.count { it >= t && it < t + 24.hours } <= QuestAutomationLimits.MAX_PER_DAY, "more than 40 in the day from $t")
        }
        assertEquals(QuestAutomationLimits.MAX_PER_DAY, times.count { it < start + 24.hours }, "the day's cap is reached and not passed")
    }

    @Test
    fun theHourlyCapAnswersWithTheWaitUntilTheOldestActionLeavesTheHour() = runTest {
        val h = Harness()
        h.givePioruny(threshold = 100)
        var last: AutomationStep? = null
        repeat(40) {
            val end = h.run()
            last = end.outcome
            if (end.outcome is AutomationStep.Waiting) return@repeat
        }
        val waiting = last as AutomationStep.Waiting
        assertEquals(WaitReason.HourlyCap, waiting.why)
        assertTrue(waiting.retryIn > Duration.ZERO && waiting.retryIn <= 1.hours)
        assertEquals(12, h.api.liked.size)
    }

    @Test
    fun theCapsAreKeptAcrossARestartOfTheEngine() = runTest {
        val first = Harness()
        first.givePioruny(threshold = 100)
        first.run()
        assertEquals(12, first.api.liked.size)


        val second = Harness(clock = first.clock, store = first.store)
        second.api.quests = first.api.quests
        second.api.posts = first.api.posts
        val end = second.run()

        assertEquals(0, second.api.liked.size)
        assertIs<AutomationStep.Waiting>(end.outcome)
    }



    private suspend fun stopsOn(failure: ApiResult.Err, reason: StopReason, onLike: Boolean = false) {
        val h = Harness()
        h.givePioruny(threshold = 10)
        if (onLike) h.api.likeFailure = failure else h.api.questsFailure = failure

        val step = h.engine.step()

        assertEquals(AutomationStep.Stopped(reason, h.clock.current + QuestAutomationLimits.STOP_DURATION), step, "$failure")
        val callsAtStop = h.api.calls.size

        h.clock.current += 1.minutes
        assertIs<AutomationStep.Stopped>(h.engine.step())
        h.clock.current += 23.hours
        assertIs<AutomationStep.Stopped>(h.engine.step())
        assertEquals(callsAtStop, h.api.calls.size, "no request while stopped")
        assertEquals(reason, h.store.state.lastStop?.reason)
    }

    @Test
    fun stopsAtOnceOn401() = runTest { stopsOn(err(ApiError.Unauthorized), StopReason.SignedOut) }

    @Test
    fun stopsAtOnceOnAFailedRelogin() = runTest { stopsOn(err(ApiError.LoginFailed(LoginError.InvalidCredentials)), StopReason.SignedOut) }

    @Test
    fun stopsAtOnceOn403() = runTest { stopsOn(err(ApiError.Forbidden), StopReason.Forbidden) }

    @Test
    fun stopsAtOnceOn429() = runTest { stopsOn(err(ApiError.RateLimited(30.seconds)), StopReason.TooManyRequests) }

    @Test
    fun stopsAtOnceOnAChallengePage() = runTest { stopsOn(err(ApiError.Challenge), StopReason.Challenge) }

    @Test
    fun stopsAtOnceOnALockedAccount() = runTest { stopsOn(err(ApiError.Locked), StopReason.Forbidden) }

    @Test
    fun stopsAtOnceOnABanHintInTheServersWords() = runTest {
        stopsOn(err(ApiError.Validation("Twoje konto zostało zbanowane"), "Twoje konto zostało zbanowane"), StopReason.BanHint)
        stopsOn(err(ApiError.Conflict, "Captcha required"), StopReason.BanHint)
    }

    @Test
    fun aFailedReadAfterAnActionStopsOnAStopClassErrorAndOnlyThen() = runTest {

        val stop = Harness()
        stop.givePioruny(threshold = 10)
        stop.api.failQuestsFrom = 2
        stop.api.failQuestsWith = err(ApiError.RateLimited(null))
        val step = stop.engine.step()
        assertEquals(AutomationStep.Stopped(StopReason.TooManyRequests, stop.clock.current + QuestAutomationLimits.STOP_DURATION), step)
        assertEquals(1, stop.api.liked.size, "the like was sent; nothing more after the stop")

        val soft = Harness()
        soft.givePioruny(threshold = 10)
        soft.api.failQuestsFrom = 2
        soft.api.failQuestsWith = err(ApiError.Network(RuntimeException("offline")))
        assertIs<AutomationStep.Acted>(soft.engine.step(), "a network error after the action is not a stop")
    }

    @Test
    fun aStopClassErrorOnStartingTheNextQuestStopsToo() = runTest {
        val h = Harness()
        h.api.quests = mutableListOf()
        h.api.startFailure = err(ApiError.Forbidden)
        val step = h.engine.step()
        assertEquals(AutomationStep.Stopped(StopReason.Forbidden, h.clock.current + QuestAutomationLimits.STOP_DURATION), step)
        assertEquals(0, h.api.started)
    }

    @Test
    fun aBenignWordLikeBannerOrBankIsNotABanHint() = runTest {
        val h = Harness()
        h.givePioruny(threshold = 10)
        h.api.likeFailure = err(ApiError.Validation("banner or bank"), "banner or bank")
        val step = h.engine.step()
        assertTrue(step !is AutomationStep.Stopped, "$step")
    }

    @Test
    fun theDailyCapAnswersWithTheWaitUntilTheOldestActionLeavesTheDay() = runTest {
        val h = Harness()
        h.givePioruny(threshold = 100)
        val now = h.clock.current

        val actions = (0 until QuestAutomationLimits.MAX_PER_DAY).map { now - 23.hours + (it * 35).minutes }
        h.store.state = AutomationState(account = "tester", actions = actions)

        val step = h.engine.step()

        assertIs<AutomationStep.Waiting>(step)
        assertEquals(WaitReason.DailyCap, step.why)
        assertEquals(1.hours, step.retryIn)
        assertEquals(emptyList(), h.api.calls, "not even a read")

        h.clock.current += 1.hours + 1.seconds
        assertIs<AutomationStep.Acted>(h.engine.step())
    }

    @Test
    fun stopsOnTheseErrorsWhenTheyComeFromTheAction() = runTest {
        stopsOn(err(ApiError.Forbidden), StopReason.Forbidden, onLike = true)
        stopsOn(err(ApiError.RateLimited(null)), StopReason.TooManyRequests, onLike = true)
        stopsOn(err(ApiError.Challenge), StopReason.Challenge, onLike = true)
    }

    @Test
    fun theStopEndsAfterTwentyFourHoursAndTheEngineMayActAgain() = runTest {
        val h = Harness()
        h.givePioruny(threshold = 10)
        h.api.questsFailure = err(ApiError.Forbidden)
        h.engine.step()
        h.api.questsFailure = null

        h.clock.current += 24.hours + 1.seconds

        assertIs<AutomationStep.Acted>(h.engine.step())
    }

    @Test
    fun aStopAlsoStopsTheRunnerAtOnce() = runTest {
        val h = Harness()
        h.givePioruny(threshold = 20)
        h.api.likeFailure = err(ApiError.RateLimited(null))

        val end = h.run()

        assertIs<AutomationStep.Stopped>(end.outcome)
        assertEquals(1, h.api.count("like"), "one request, then silence")
    }

    @Test
    fun aNetworkFailureIsNotAStopButTooManyInARowPauseTheRun() = runTest {
        val h = Harness()
        h.givePioruny(threshold = 10)
        h.api.questsFailure = err(ApiError.Network(RuntimeException("x")))

        val first = h.engine.step()
        assertEquals(WaitReason.Transient, (first as AutomationStep.Waiting).why)
        h.clock.current += first.retryIn
        h.engine.step()
        h.clock.current += 10.minutes
        h.engine.step()
        h.clock.current += 10.minutes
        val after = h.engine.step()

        assertEquals(null, h.store.state.stoppedUntil, "never a 24 hour stop for a network failure")
        assertIs<AutomationStep.Waiting>(after)
        assertTrue((after as AutomationStep.Waiting).retryIn >= 30.minutes, "a long pause after three failures in a row")
    }

    @Test
    fun aServerErrorOnALikeIsTransientAndTwoRefusalsInARowStop() = runTest {
        val h = Harness()
        h.givePioruny(threshold = 10)
        h.api.likeFailure = err(ApiError.Server(503))
        assertIs<AutomationStep.Waiting>(h.engine.step())

        val v = Harness()
        v.givePioruny(threshold = 10)
        v.api.likeFailure = err(ApiError.Validation("bad"), null)
        assertIs<AutomationStep.Acted>(v.engine.step())
        v.clock.current += 2.minutes
        assertEquals(StopReason.Refused, (v.engine.step() as AutomationStep.Stopped).reason)
    }

    @Test
    fun aPostThatIsGoneIsSkippedAndNotTried_Again() = runTest {
        val h = Harness()
        h.givePioruny(threshold = 10)
        h.api.likeFailure = err(ApiError.NotFound)
        h.engine.step()
        h.api.likeFailure = null
        h.clock.current += 2.minutes

        h.engine.step()

        assertEquals(2, h.api.liked.size + h.api.count("like:p1"), "p1 was tried once, then the next post")
        assertEquals(1, h.api.calls.count { it == "like:p1" })
    }



    @Test
    fun startsTheNextQuestWhenNoneRunsAndTheOfferIsOpen() = runTest {
        val h = Harness()
        h.api.quests = mutableListOf(runningQuest(now = h.clock.current - 30.hours, status = QuestStatus.Completed, progress = 5))

        val step = h.engine.step()

        assertEquals(AutomationKind.Start, (step as AutomationStep.Acted).kind)
        assertEquals(1, h.api.started)
        assertEquals("quests", h.api.calls.last(), "the list is read again after the start")
    }

    @Test
    fun neverStartsWhileAQuestRuns() = runTest {
        val h = Harness(settings = AutomationSettings(enabled = true, start = true))
        h.givePioruny()

        h.run()

        assertEquals(0, h.api.started)
    }

    @Test
    fun doesNotStartWhenTheSwitchIsOffOrTheOfferIsLater() = runTest {
        val off = Harness(settings = AutomationSettings(enabled = true, start = false))
        off.api.quests = mutableListOf()
        assertIs<AutomationStep.Idle>(off.engine.step())
        assertEquals(0, off.api.started)

        val later = Harness()
        later.api.quests = mutableListOf(runningQuest(now = later.clock.current, status = QuestStatus.Completed, progress = 5))
        val step = later.engine.step()
        assertIs<AutomationStep.Idle>(step)
        assertEquals(0, later.api.started)
        assertTrue((step as AutomationStep.Idle).recheckIn <= QuestAutomationLimits.IDLE_RECHECK)
    }

    @Test
    fun aRefusedStartIsNotRepeatedForHalfAnHourAndIsNoStop() = runTest {
        val h = Harness()
        h.api.quests = mutableListOf()
        h.api.startFailure = err(ApiError.Conflict, "Za wcześnie")

        val first = h.engine.step()
        assertIs<AutomationStep.Acted>(first)
        h.clock.current += 5.minutes
        val second = h.engine.step()

        assertIs<AutomationStep.Idle>(second)
        assertEquals(1, h.api.count("start"))
        h.clock.current += 30.minutes
        h.api.startFailure = null
        assertIs<AutomationStep.Acted>(h.engine.step())
        assertEquals(1, h.api.started)
    }



    private fun Harness.commentQuest(threshold: Int = 6) {
        api.quests = mutableListOf(runningQuest(name = "Skomentuj $threshold wpisów", threshold = threshold, now = clock.current))
    }

    @Test
    fun commentsOnlyForAQuestThatNeedsCommentsAndOnlyFromTheOwnersList() = runTest {
        val h = Harness()
        h.commentQuest(threshold = 6)

        h.run()

        assertEquals(6, h.api.comments.size)
        assertTrue(h.api.comments.all { it.second in listOf("Dobre", "Ciekawe", "Dzięki") }, "every text comes from the list: ${h.api.comments}")
        assertEquals(6, h.api.comments.map { it.first }.toSet().size, "one comment per post")
        assertEquals(0, h.api.count("like"))
    }

    @Test
    fun theSameTextIsNeverPostedTwiceInARow() = runTest {
        for (seed in 0..9) {
            val h = Harness(settings = AutomationSettings(enabled = true, comment = true, comments = listOf("a", "b")), random = kotlin.random.Random(seed))
            h.commentQuest(threshold = 12)
            h.run()
            val texts = h.api.comments.map { it.second }
            assertEquals(12, texts.size)
            for ((x, y) in texts.zipWithNext()) assertNotEquals(x, y, "seed $seed: $texts")
        }
    }

    @Test
    fun withOneTextOnlyOneCommentIsWrittenBecauseItWouldRepeat() = runTest {
        val h = Harness(settings = AutomationSettings(enabled = true, comment = true, comments = listOf("Dobre")))
        h.commentQuest(threshold = 5)

        val end = h.run()

        assertEquals(1, h.api.comments.size)
        assertEquals(IdleReason.NoCommentText, (end.outcome as AutomationStep.Idle).why)
    }

    @Test
    fun anEmptyListSkipsTheCommentStepWithoutAnyRequestToWrite() = runTest {
        val h = Harness(settings = AutomationSettings(enabled = true, comment = true, comments = emptyList()))
        h.commentQuest()

        val step = h.engine.step()

        assertEquals(IdleReason.NoCommentText, (step as AutomationStep.Idle).why)
        assertEquals(0, h.api.count("comment"))
        assertEquals(0, h.api.count("posts"), "no feed read either")
    }

    @Test
    fun commentsSkipPostsAlreadyCommentedOwnOnesAndOnesWithCommentsOff() = runTest {
        val h = Harness()
        h.api.posts = mutableListOf(
            AutomationPost("c", liked = false, commented = true, own = false),
            AutomationPost("mine", liked = false, commented = false, own = true),
            AutomationPost("closed", liked = false, commented = false, own = false, commentsEnabled = false),
            AutomationPost("ok", liked = false, commented = false, own = false),
        )
        h.commentQuest()

        h.engine.step()

        assertEquals(listOf("ok"), h.api.comments.map { it.first })
    }

    @Test
    fun theCommentKindIsOffWhenItsSwitchIsOff() = runTest {
        val h = Harness(settings = AutomationSettings(enabled = true, comment = false, comments = listOf("a", "b")))
        h.commentQuest()

        assertIs<AutomationStep.Idle>(h.engine.step())
        assertEquals(0, h.api.count("comment"))
    }



    @Test
    fun aCrashDuringALikeDoesNotRepeatThatPostAndKeepsTheCount() = runTest {
        val h = Harness()
        h.givePioruny(threshold = 10)
        h.api.likeThrows = IllegalStateException("process died")
        assertFailsWith<IllegalStateException> { h.engine.step() }
        assertEquals(1, h.store.state.actions.size, "the action was counted before it was sent")
        assertEquals(AutomationKind.Piorun, h.store.state.pending?.kind)


        val back = Harness(clock = h.clock, store = h.store)
        back.api.quests = h.api.quests
        back.clock.current += 2.minutes
        back.engine.step()

        assertEquals(listOf("p2"), back.api.liked, "p1 is not tried again, the next post is")
        assertEquals(null, back.store.state.pending)
        assertEquals(2, back.store.state.actions.size)
    }

    @Test
    fun aCrashDuringAStartDoesNotStartAgainAtOnce() = runTest {
        val h = Harness()
        h.api.quests = mutableListOf()
        h.store.state = AutomationState(
            account = "tester",
            actions = listOf(h.clock.current),
            pending = PendingAction(AutomationKind.Start, null, h.clock.current),
            nextActionAt = h.clock.current + 40.seconds,
        )
        h.clock.current += 2.minutes

        h.engine.step()

        assertEquals(0, h.api.started, "the start may have gone through: the list is read, nothing is started blindly")
        assertEquals(null, h.store.state.pending)
    }

    @Test
    fun aCrashDuringACommentNeverCommentsOnThatPostAgain() = runTest {
        val h = Harness()
        h.commentQuest()
        h.store.state = AutomationState(
            account = "tester",
            actions = listOf(h.clock.current),
            pending = PendingAction(AutomationKind.Comment, "p1", h.clock.current),
            lastComment = "Dobre",
            nextActionAt = h.clock.current + 40.seconds,
        )
        h.clock.current += 2.minutes

        h.engine.step()

        assertEquals(listOf("p2"), h.api.comments.map { it.first })
        assertNotEquals("Dobre", h.api.comments.single().second, "and not the same text as the one that may have gone out")
    }

    @Test
    fun theRecentPostsMemoryIsBounded() = runTest {
        val h = Harness()
        h.givePioruny(threshold = 10_000)
        h.store.state = AutomationState(account = "tester", recentSlugs = (1..500).map { "old$it" })

        h.engine.step()

        assertTrue(h.store.state.recentSlugs.size <= QuestAutomationLimits.RECENT_SLUGS)
        assertTrue(h.store.state.recentSlugs.contains("p1"))
    }



    @Test
    fun withTheRouteNotReadyNothingIsAskedSentOrCounted() = runTest {
        val route = SwitchableRoute(ready = false)
        val h = Harness(route = route)
        h.givePioruny()

        val step = h.engine.step()

        assertEquals(WaitReason.RouteBlocked, (step as AutomationStep.Waiting).why)
        assertEquals(emptyList(), h.api.calls, "no request of any kind")
        assertEquals(emptyList(), h.store.state.actions, "nothing counted")
        assertEquals(null, h.store.state.pending, "nothing journalled")
        assertEquals(NoteCode.RouteBlocked, h.store.state.note?.code, "only the note for the status line")

        route.ready = true
        assertIs<AutomationStep.Acted>(h.engine.step())
    }

    @Test
    fun theRunnerDoesNotLoopOnABlockedRoute() = runTest {
        val h = Harness(route = SwitchableRoute(ready = false))
        h.givePioruny()

        val end = h.run()

        assertEquals(WaitReason.RouteBlocked, ((end.outcome) as AutomationStep.Waiting).why)
        assertEquals(emptyList(), h.api.calls)
    }



    @Test
    fun aSecondStepWhileOneIsRunningIsBusyAndSendsNothing() = runTest {
        val h = Harness()
        h.givePioruny(threshold = 10)
        val gate = CompletableDeferred<Unit>()
        h.api.likeGate = gate

        val first = async { h.engine.step() }
        yield()
        yield()
        val second = h.engine.step()

        assertEquals(AutomationStep.Busy, second)
        gate.complete(Unit)
        assertIs<AutomationStep.Acted>(first.await())
        assertEquals(1, h.api.count("like"))
    }



    @Test
    fun theRunnerStopsWhenTheCallerSaysItIsNoLongerActive() = runTest {
        val h = Harness()
        h.givePioruny(threshold = 30)
        var allowed = 3
        val end = h.runner.run(active = { allowed-- > 0 }, sleep = h::sleep, budget = null)

        assertEquals(AutomationStep.Inactive, end.outcome)
        assertEquals(3, h.api.liked.size)
    }

    @Test
    fun aRunWithABudgetEndsInsteadOfSleepingPastIt() = runTest {
        val h = Harness()
        h.givePioruny(threshold = 30)

        val end = h.run(budget = 5.minutes)

        assertEquals(WaitReason.Budget, ((end.outcome) as AutomationStep.Waiting).why)
        assertTrue(h.sleeps.sumOf { it.inWholeSeconds } <= 5 * 60, "slept ${h.sleeps}")
        assertTrue(h.api.liked.size in 3..15)
    }

    @Test
    fun atMostFourBackgroundRunsInADay() = runTest {
        val h = Harness()
        repeat(4) { assertTrue(h.engine.claimWorkRun(), "run $it") }
        assertEquals(false, h.engine.claimWorkRun())
        h.clock.current += 23.hours
        assertEquals(false, h.engine.claimWorkRun())
        h.clock.current += 2.hours
        assertTrue(h.engine.claimWorkRun())
    }



    @Test
    fun anotherAccountKeepsTheDevicesLimitsButNotTheOthersQuestOrJournal() = runTest {
        val h = Harness()
        h.givePioruny(threshold = 10)
        h.engine.step()
        assertEquals("tester", h.store.state.account)

        h.account = "inna"
        h.clock.current += 2.minutes
        h.engine.step()

        assertEquals("inna", h.store.state.account)
        assertEquals(2, h.store.state.actions.size, "the limits are the device's: the first account's action still counts")
        assertEquals(null, h.store.state.pending)
    }

    @Test
    fun aLockSurvivesALogoutAndAnotherLogin() = runTest {
        val h = Harness()
        h.givePioruny(threshold = 10)
        h.api.questsFailure = err(ApiError.Forbidden)
        h.engine.step()
        h.api.questsFailure = null

        h.account = "inna"
        h.clock.current += 2.hours

        assertIs<AutomationStep.Stopped>(h.engine.step(), "the 24 h lock is the device's")
        assertEquals(0, h.api.liked.size)
    }

    @Test
    fun aDamagedSavedStateIsALockNotACleanSlate() = runTest {
        val h = Harness()
        h.givePioruny(threshold = 10)
        h.store.state = AutomationState(damaged = true)

        val step = h.engine.step()

        assertEquals(AutomationStep.Stopped(StopReason.StateLost, h.clock.current + QuestAutomationLimits.STOP_DURATION), step)
        assertEquals(emptyList(), h.api.calls)
        assertEquals(false, h.store.state.damaged, "saved as a lock")
        h.clock.current += 25.hours
        assertIs<AutomationStep.Acted>(h.engine.step(), "after the day it works again")
    }

    @Test
    fun theOwnersStopBetweenTheReadsAndTheSendSendsNothing() = runTest {
        val h = Harness()
        h.givePioruny(threshold = 10)
        var reads = 0
        h.api.onPostsRead = { reads++; h.settings = h.settings.copy(enabled = false) }

        val step = h.engine.step()

        assertEquals(AutomationStep.Off, step)
        assertEquals(0, h.api.liked.size)
        assertEquals(null, h.store.state.pending)
        assertEquals(0, h.store.state.actions.size, "the dropped action is not counted")
        assertEquals(1, reads)
    }

    @Test
    fun theGapCountsFromTheMomentTheSendCameBack() = runTest {
        val h = Harness()
        h.givePioruny(threshold = 10)
        h.api.onLike = { h.clock.current += 30.seconds }
        val before = h.clock.current

        h.engine.step()

        val next = checkNotNull(h.store.state.nextActionAt)
        assertTrue(next - before >= 30.seconds + QuestAutomationLimits.MIN_GAP, "the 20 s floor starts after the 30 s the request took: $next")
    }

    @Test
    fun theManualStopRecordsTheReasonButDoesNotLockAnything() = runTest {
        val h = Harness()
        h.givePioruny(threshold = 10)
        h.engine.step()

        h.engine.stopManually()

        assertEquals(StopReason.Manual, h.store.state.lastStop?.reason)
        assertEquals(null, h.store.state.stoppedUntil)
        assertEquals(null, h.store.state.pending)
    }

    @Test
    fun theCountersTellTheLastHourAndTheLastDay() = runTest {
        val h = Harness()
        h.givePioruny(threshold = 100)
        h.run()
        h.clock.current += 90.minutes

        val counters = h.store.state.counters(h.clock.current)

        assertEquals(0, counters.lastHour)
        assertEquals(12, counters.lastDay)
    }
}
