package pl.hejtownik.core.automation

import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.model.QuestStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class QuestAutomationCommentLikesTest {

    private fun Harness.commentQuest(threshold: Int = 6, progress: Int = 0, posts: MutableList<AutomationPost> = postsWithComments(20)) {
        api.quests = mutableListOf(runningQuest(name = "Zapiorunuj 30 komentarzy", threshold = threshold, progress = progress, now = clock.current))
        api.posts = posts
    }

    private fun Harness.postQuest(threshold: Int = 6) {
        api.quests = mutableListOf(runningQuest(name = "Zapiorunuj 30 wpisów", threshold = threshold, now = clock.current))
    }



    @Test
    fun aCommentQuestLikesCommentsAndNeverPostsAndNeverBeyondItsThreshold() = runTest {
        val h = Harness()
        h.commentQuest(threshold = 5)

        val end = h.run()

        assertEquals(5, h.api.likedComments.size)
        assertEquals(emptyList(), h.api.liked, "no post is liked for a comment quest")
        assertEquals(0, h.api.count("comment:"))
        assertEquals(IdleReason.QuestComplete, (end.outcome as AutomationStep.Idle).why)
        h.run()
        assertEquals(5, h.api.likedComments.size, "a later run does nothing more")
    }

    @Test
    fun theCommentKindFollowsTheSwitchOfThePioruny() = runTest {
        val h = Harness(settings = AutomationSettings(enabled = true, piorun = false, comment = true, comments = listOf("a", "b"), quietHours = QuietHours.OFF))
        h.commentQuest()

        val step = h.engine.step()

        assertEquals(IdleReason.KindOff, (step as AutomationStep.Idle).why)
        assertEquals(0, h.api.count("likeComment"))
    }

    @Test
    fun aQuestAboutEarningPioruniesIsSaidToNeedOthersAndNothingIsDone() = runTest {
        val h = Harness()
        h.api.quests = mutableListOf(runningQuest(name = "Zdobądź 20 piorunów za komentarze", threshold = 20, now = h.clock.current))

        val step = h.engine.step()

        assertEquals(IdleReason.NeedsOthers, (step as AutomationStep.Idle).why)
        assertEquals(NoteCode.NeedsOthers, h.store.state.note?.code)
        assertEquals(0, h.api.count("like"))
    }

    @Test
    fun anUnknownQuestWordingIsNotAutomatedAndSaysSo() = runTest {
        val h = Harness()
        h.api.quests = mutableListOf(runningQuest(name = "Coś nowego", threshold = 20, now = h.clock.current))

        val step = h.engine.step()

        assertEquals(IdleReason.NotAutomated, (step as AutomationStep.Idle).why)
        assertEquals(NoteCode.NotAutomated, h.store.state.note?.code)
    }

    @Test
    fun commentsAreChosenLikeACarefulPersonWould() = runTest {
        val h = Harness()
        val good = commentOf("ok", postSlug = "good")
        val bad = listOf(
            commentOf("own").copy(own = true),
            commentOf("liked").copy(liked = true),
            commentOf("nolikes").copy(likesEnabled = false),
            commentOf("reported").copy(reported = true),
            commentOf("explicit").copy(explicit = true),
            commentOf("deleted").copy(deleted = true),
            commentOf("blocked").copy(blocked = true),
        ).map { it.copy(postSlug = "good") }
        h.commentQuest(
            posts = mutableListOf(
                AutomationPost("mine", liked = false, commented = false, own = true, comments = listOf(commentOf("c-mine", postSlug = "mine"))),
                AutomationPost("nsfw", liked = false, commented = false, own = false, sensitive = true, comments = listOf(commentOf("c-nsfw", postSlug = "nsfw"))),
                AutomationPost("good", liked = false, commented = false, own = false, comments = bad + good),
            ),
        )

        h.engine.step()

        assertEquals(listOf("good" to "ok"), h.api.likedComments)
    }

    @Test
    fun atMostTwoCommentsOfOnePostAreLiked() = runTest {
        val h = Harness()
        h.commentQuest(threshold = 6, posts = mutableListOf(AutomationPost("p1", false, false, false, comments = (1..5).map { commentOf("c$it", "a$it", "p1") })))

        val end = h.run()

        assertEquals(QuestAutomationLimits.MAX_COMMENT_LIKES_PER_POST, h.api.likedComments.size)
        assertEquals(IdleReason.NoCandidates, (end.outcome as AutomationStep.Idle).why)
    }

    @Test
    fun atMostTwoCommentsOfOneAuthorAreLikedInADay() = runTest {
        val h = Harness()
        h.commentQuest(threshold = 6, posts = (1..6).map { p -> AutomationPost("p$p", false, false, false, comments = listOf(commentOf("c$p", "ten-sam", "p$p"))) }.toMutableList())

        val end = h.run()

        assertEquals(QuestAutomationLimits.MAX_COMMENT_LIKES_PER_AUTHOR_PER_DAY, h.api.likedComments.size)
        assertEquals(IdleReason.NoCandidates, (end.outcome as AutomationStep.Idle).why)
    }

    @Test
    fun theLikesAreSpreadOverPostsBeforeAPostGetsItsSecond() = runTest {
        val h = Harness()
        h.commentQuest(threshold = 4, posts = (1..2).map { p -> AutomationPost("p$p", false, false, false, comments = (1..3).map { commentOf("c$p-$it", "a$p-$it", "p$p") }) }.toMutableList())

        h.run()

        assertEquals(listOf("p1", "p2", "p1", "p2"), h.api.likedComments.map { it.first })
    }

    @Test
    fun aCommentIsNeverLikedTwiceEvenWhenTheCachedFeedStillShowsItUnliked() = runTest {
        val h = Harness()
        h.commentQuest(threshold = 6)

        h.run()

        assertEquals(h.api.likedComments.size, h.api.likedComments.toSet().size)
    }

    @Test
    fun withNoCommentsOnAnyPostItIdlesAndSendsNothing() = runTest {
        val h = Harness()
        h.commentQuest(posts = (1..5).map { AutomationPost("p$it", false, false, false) }.toMutableList())

        val step = h.engine.step()

        assertEquals(IdleReason.NoCandidates, (step as AutomationStep.Idle).why)
        assertEquals(0, h.api.count("likeComment"))
        assertEquals(0, h.store.state.actions.size)
    }

    @Test
    fun theLikeIsJournalledBeforeItIsSent() = runTest {
        val h = Harness()
        h.commentQuest()
        var pending: PendingAction? = null
        h.api.onLikeComment = { pending = h.store.state.pending }

        h.engine.step()

        val journal = checkNotNull(pending)
        assertEquals(AutomationKind.CommentLike, journal.kind)
        assertEquals("c1-1", journal.commentUuid)
        assertEquals(1, h.store.state.commentLikes.size)
        assertNull(h.store.state.pending)
    }

    @Test
    fun aCrashDuringACommentLikeNeverRepeatsThatComment() = runTest {
        val h = Harness()
        h.commentQuest(threshold = 4)
        h.store.state = AutomationState(
            account = "tester",
            pending = PendingAction(AutomationKind.CommentLike, "p1", h.clock.current, commentUuid = "c1-1", author = "autor1-1"),
            quest = QuestMemory(key = "q1", baseline = 0, given = 1, lastProgress = 0, proved = true),
        )

        h.run()

        assertTrue(h.api.likedComments.none { it.second == "c1-1" })
    }

    @Test
    fun aRefusedCommentLikeStopsLikeEveryOtherKind() = runTest {
        val h = Harness()
        h.commentQuest()
        h.api.likeCommentFailure = err(ApiError.Forbidden)

        val step = h.engine.step()

        assertEquals(StopReason.Forbidden, (step as AutomationStep.Stopped).reason)
    }

    @Test
    fun aCommentThatIsGoneIsRememberedAndNotTriedAgain() = runTest {
        val h = Harness()
        h.commentQuest()
        h.api.likeCommentFailure = err(ApiError.NotFound)

        h.engine.step()
        h.api.likeCommentFailure = null
        h.clock.current += 2.minutes
        h.engine.step()

        assertEquals(listOf("c1-1", "c2-1"), h.api.calls.filter { it.startsWith("likeComment") }.map { it.substringAfterLast(':') })
    }

    @Test
    fun theCapsOfTheOtherKindsApplyToCommentLikesToo() = runTest {
        val h = Harness()
        h.commentQuest(threshold = 30)

        h.run()

        assertTrue(h.api.likedComments.size <= QuestAutomationLimits.MAX_PER_HOUR)
        assertTrue(h.sleeps.all { it >= QuestAutomationLimits.MIN_GAP && it <= QuestAutomationLimits.MAX_GAP })
    }



    @Test
    fun threeGoneOrAlreadyDoneAnswersInARowAreARefusalThatStops() = runTest {
        val h = Harness()
        h.commentQuest(threshold = 30)
        h.api.likeCommentFailure = err(ApiError.NotFound)

        val steps = (1..3).map {
            val step = h.engine.step()
            h.clock.current += 2.minutes
            step
        }

        assertIs<AutomationStep.Acted>(steps[0])
        assertIs<AutomationStep.Acted>(steps[1])
        assertEquals(StopReason.Refused, (steps[2] as AutomationStep.Stopped).reason)
        assertEquals(3, h.api.count("likeComment"))
    }

    @Test
    fun aConflictWithoutAHintCountsTheSameWayAndASuccessResetsTheStreak() = runTest {
        val h = Harness()
        h.commentQuest(threshold = 30)
        h.api.likeCommentFailure = err(ApiError.Conflict)
        repeat(2) { h.engine.step(); h.clock.current += 2.minutes }
        h.api.likeCommentFailure = null
        h.engine.step()
        h.clock.current += 2.minutes
        h.api.likeCommentFailure = err(ApiError.Conflict)

        repeat(2) { assertIs<AutomationStep.Acted>(h.engine.step()); h.clock.current += 2.minutes }
    }

    @Test
    fun goneAnswersOnPostLikesAreCountedToo() = runTest {
        val h = Harness()
        h.postQuest(threshold = 30)
        h.api.likeFailure = err(ApiError.NotFound)

        val last = (1..3).map { h.engine.step().also { h.clock.current += 2.minutes } }.last()

        assertEquals(StopReason.Refused, (last as AutomationStep.Stopped).reason)
    }

    @Test
    fun aRehearsalSwitchedOnWhileAStepIsUnderWaySendsNothing() = runTest {
        val h = Harness()
        h.commentQuest()
        h.api.onPostsRead = { h.settings = h.settings.copy(dryRun = true) }

        val step = h.engine.step()

        assertEquals(AutomationStep.Inactive, step)
        assertEquals(0, h.api.count("likeComment"))
        assertEquals(emptyList(), h.store.state.actions)
        assertNull(h.store.state.pending)
    }

    @Test
    fun postsWithCommentLikesOrCommentsSwitchedOffAreNeverChosen() = runTest {
        val h = Harness()
        h.commentQuest(
            posts = mutableListOf(
                AutomationPost("nolikes", false, false, false, likesEnabled = false, comments = listOf(commentOf("a", "x", "nolikes"))),
                AutomationPost("nocomments", false, false, false, commentsEnabled = false, comments = listOf(commentOf("b", "y", "nocomments"))),
                AutomationPost("ok", false, false, false, comments = listOf(commentOf("c", "z", "ok"))),
            ),
        )

        h.engine.step()

        assertEquals(listOf("ok" to "c"), h.api.likedComments)
    }

    @Test
    fun theRehearsalKeepsThePerPostCapOnItsOwnList() = runTest {
        val h = Harness()
        h.settings = h.settings.copy(dryRun = true)
        h.commentQuest(threshold = 30, posts = mutableListOf(AutomationPost("p1", false, false, false, comments = (1..5).map { commentOf("c$it", "a$it", "p1") })))

        val end = h.run()

        assertEquals(QuestAutomationLimits.MAX_COMMENT_LIKES_PER_POST, h.store.state.dryLog.size)
        assertEquals(IdleReason.NoCandidates, (end.outcome as AutomationStep.Idle).why)
    }

    @Test
    fun theRehearsalKeepsThePerAuthorCapOnItsOwnList() = runTest {
        val h = Harness()
        h.settings = h.settings.copy(dryRun = true)
        h.commentQuest(threshold = 30, posts = (1..6).map { p -> AutomationPost("p$p", false, false, false, comments = listOf(commentOf("c$p", "ten-sam", "p$p"))) }.toMutableList())

        h.run()

        assertEquals(QuestAutomationLimits.MAX_COMMENT_LIKES_PER_AUTHOR_PER_DAY, h.store.state.dryLog.size)
    }

    @Test
    fun aRehearsalOfAQuestWithAVeryLongKeyStillEndsAtItsLimitAndTheKeyIsBounded() = runTest {
        val h = Harness()
        h.settings = h.settings.copy(dryRun = true)
        h.api.quests = mutableListOf(runningQuest(name = "Zapiorunuj 30 komentarzy", threshold = 30, now = h.clock.current, uuid = "u".repeat(300)))
        h.api.posts = postsWithComments(20)

        val end = h.run()

        assertEquals(IdleReason.DryRunDone, (end.outcome as AutomationStep.Idle).why)
        assertTrue(h.store.state.dryLog.all { it.questKey.length <= StoredFields.UUID })
    }

    @Test
    fun questsWithAnEmptyUuidAndTheSameLongNameGetDifferentKeys() = runTest {
        suspend fun keyAt(createdOffset: Int): String {
            val h = Harness()
            val q = runningQuest(name = "Zapiorunuj 30 komentarzy " + "x".repeat(200), threshold = 30, now = h.clock.current, uuid = "")
            h.api.quests = mutableListOf(q.copy(createdAt = q.createdAt?.minus(createdOffset.minutes)))
            h.api.posts = postsWithComments(5)
            h.engine.step()
            return checkNotNull(h.store.state.quest).key
        }

        val a = keyAt(0)
        val b = keyAt(5)

        assertTrue(a.length <= StoredFields.UUID && b.length <= StoredFields.UUID)
        assertTrue(a != b)
    }

    @Test
    fun aRealActionClearsTheRehearsalList() = runTest {
        val h = Harness()
        h.settings = h.settings.copy(dryRun = true)
        h.commentQuest()
        h.engine.step()
        assertEquals(1, h.store.state.dryLog.size)

        h.settings = h.settings.copy(dryRun = false)
        h.clock.current += 2.minutes
        h.engine.step()

        assertEquals(emptyList(), h.store.state.dryLog)
    }



    @Test
    fun commentLikesWaitUntilTheListOfBlockedUsersIsFullyKnown() = runTest {
        val h = Harness()
        h.commentQuest()
        h.api.blocksKnown = false

        val step = h.engine.step()

        assertEquals(IdleReason.BlocksUnknown, (step as AutomationStep.Idle).why)
        assertEquals(NoteCode.BlocksUnknown, h.store.state.note?.code)
        assertEquals(0, h.api.count("likeComment") + h.api.count("posts:"), "not even a feed read for it")
        assertEquals(emptyList(), h.store.state.actions)
    }

    @Test
    fun theLikesOfPostsAreNotHeldByTheBlockList() = runTest {
        val h = Harness()
        h.postQuest()
        h.api.blocksKnown = false

        assertIs<AutomationStep.Acted>(h.engine.step())
        assertEquals(1, h.api.liked.size)
    }

    @Test
    fun aBlockThatAppearedAfterTheFeedWasReadIsCaughtRightBeforeTheSend() = runTest {
        val h = Harness()
        h.commentQuest(threshold = 6)
        h.api.blockedNow += "autor1-1"

        val first = h.engine.step()

        assertIs<AutomationStep.Idle>(first)
        assertEquals(0, h.api.count("likeComment"), "nothing was sent to a blocked author")
        assertEquals(emptyList(), h.store.state.actions, "the journalled action was dropped and not counted")
        assertNull(h.store.state.pending)

        h.clock.current += 2.minutes
        h.engine.step()

        assertEquals(listOf("p1" to "c1-2"), h.api.likedComments)
    }

    @Test
    fun theListLosingItsCompletenessRightBeforeTheSendStopsTheSendToo() = runTest {
        val h = Harness()
        h.commentQuest()
        var checks = 0
        h.api.blocksKnownHook = { checks++; checks <= 1 }

        val step = h.engine.step()

        assertEquals(IdleReason.BlocksUnknown, (step as AutomationStep.Idle).why)
        assertEquals(0, h.api.count("likeComment"))
        assertNull(h.store.state.pending)
    }



    @Test
    fun aServerThatDoesNotCountCommentLikesIsFoundAfterTheProbeActionsAndStopsForGood() = runTest {
        val h = Harness()
        h.api.counts = false
        h.commentQuest(threshold = 30)

        val end = h.run()

        assertEquals(StopReason.NoProgress, (end.outcome as AutomationStep.Stopped).reason)
        assertEquals(QuestAutomationLimits.PROBE_ACTIONS, h.api.likedComments.size)
        assertEquals(StopReason.NoProgress, h.store.state.lastStop?.reason)
    }

    @Test
    fun aCounterThatRisesProvesTheQuestAndTheProbeIsNotNeededAgain() = runTest {
        val h = Harness()
        h.commentQuest(threshold = 6)

        h.engine.step()
        assertEquals(false, h.store.state.quest?.proved, "one action is not yet a proof")
        h.clock.current += 90.seconds
        h.engine.step()

        assertEquals(true, h.store.state.quest?.proved)
        assertEquals(0, h.store.state.quest?.stalled)
    }

    @Test
    fun aCounterThatShowsTheProbeLateIsAcceptedOnTheNextRead() = runTest {
        val h = Harness()
        h.api.counts = false
        h.commentQuest(threshold = 6)

        h.engine.step()
        h.api.quests[0] = h.api.quests[0].copy(progress = 1)
        h.clock.current += 90.seconds
        val second = h.engine.step()

        assertIs<AutomationStep.Acted>(second)
        assertEquals(true, h.store.state.quest?.proved)
        assertEquals(2, h.api.likedComments.size)
    }

    @Test
    fun everyNewQuestIsProbedAgain() = runTest {
        val h = Harness()
        h.postQuest(threshold = 2)
        h.run()
        assertEquals(true, h.store.state.quest?.proved)

        h.api.quests[0] = h.api.quests[0].copy(status = QuestStatus.Completed)
        h.api.quests.add(0, runningQuest(name = "Zapiorunuj 30 wpisów", threshold = 4, now = h.clock.current, uuid = "q2"))
        h.clock.current += 2.minutes
        h.engine.step()

        assertEquals("q2", h.store.state.quest?.key)
        assertEquals(false, h.store.state.quest?.proved)
    }



    @Test
    fun theDryRunReadsAndChoosesButWritesNothingAndSpendsNoBudget() = runTest {
        val h = Harness()
        h.settings = h.settings.copy(dryRun = true)
        h.commentQuest(threshold = 30)

        val end = h.run()

        assertEquals(0, h.api.count("likeComment") + h.api.count("like:") + h.api.count("comment:") + h.api.count("start"))
        assertEquals(QuestAutomationLimits.DRY_RUN_LIMIT, h.store.state.dryLog.size)
        assertEquals(IdleReason.DryRunDone, (end.outcome as AutomationStep.Idle).why)
        assertEquals(emptyList(), h.store.state.actions, "the caps are not used up by a rehearsal")
        assertEquals(h.store.state.dryLog.size, h.store.state.dryLog.map { it.commentUuid }.toSet().size, "never the same candidate twice")
        assertTrue(h.store.state.dryLog.all { it.kind == AutomationKind.CommentLike && it.snippet.isNotEmpty() })
        assertEquals(emptyList(), h.store.state.commentLikes)
    }

    @Test
    fun theDryRunOfAPostQuestListsPostsAndKeepsTheGaps() = runTest {
        val h = Harness()
        h.settings = h.settings.copy(dryRun = true)
        h.postQuest(threshold = 30)

        h.run()

        assertEquals(emptyList(), h.api.liked)
        assertEquals(QuestAutomationLimits.DRY_RUN_LIMIT, h.store.state.dryLog.size)
        assertTrue(h.store.state.dryLog.all { it.kind == AutomationKind.Piorun && it.postSlug.isNotEmpty() })
        assertTrue(h.sleeps.all { it >= QuestAutomationLimits.MIN_GAP })
    }

    @Test
    fun theDryRunNeverStartsAQuest() = runTest {
        val h = Harness()
        h.settings = h.settings.copy(dryRun = true)
        h.api.quests = mutableListOf()

        h.engine.step()

        assertEquals(0, h.api.count("start"))
    }

    @Test
    fun switchingTheDryRunOffLikesWhatTheRehearsalListedBecauseItLeftNoTrace() = runTest {
        val h = Harness()
        h.settings = h.settings.copy(dryRun = true)
        h.commentQuest(threshold = 6)
        h.engine.step()
        val listed = h.store.state.dryLog.first().commentUuid

        h.settings = h.settings.copy(dryRun = false)
        h.clock.current += 2.minutes
        h.engine.step()

        assertEquals(listed, h.api.likedComments.first().second)
    }



    private fun Harness.at(iso: String) {
        clock.current = Instant.parse(iso)
    }

    @Test
    fun inTheQuietHoursNothingIsAskedOrSentAndTheWaitEndsWhenTheyDo() = runTest {
        val h = Harness()
        h.settings = h.settings.copy(quietHours = QuietHours.DEFAULT)
        h.at("2027-03-04T03:30:00Z")
        h.commentQuest()

        val step = h.engine.step()

        assertEquals(AutomationStep.Waiting(WaitReason.QuietHours, 3.hours + 30.minutes), step)
        assertEquals(emptyList(), h.api.calls)
        assertEquals(NoteCode.QuietHours, h.store.state.note?.code)
        assertEquals(h.clock.current + 3.hours + 30.minutes, h.store.state.note?.until)
    }

    @Test
    fun quietHoursAreMeasuredInTheLocalTime() = runTest {
        val h = Harness()
        h.settings = h.settings.copy(quietHours = QuietHours.DEFAULT)
        h.offset = 2.hours
        h.commentQuest()

        h.at("2027-03-04T22:00:00Z")
        assertIs<AutomationStep.Waiting>(h.engine.step())
        h.at("2027-03-05T04:59:00Z")
        assertEquals(WaitReason.QuietHours, (h.engine.step() as AutomationStep.Waiting).why)
        h.at("2027-03-05T05:00:00Z")
        h.api.quests = mutableListOf(runningQuest(name = "Zapiorunuj 30 komentarzy", threshold = 6, now = h.clock.current))
        assertIs<AutomationStep.Acted>(h.engine.step())
    }

    @Test
    fun quietHoursCanWrapOverMidnight() {
        val night = QuietHours(22, 6)
        assertTrue(night.contains(23) && night.contains(0) && night.contains(5))
        assertTrue(!night.contains(6) && !night.contains(12) && !night.contains(21))
        assertTrue(!QuietHours.OFF.contains(3))
        assertTrue(QuietHours.DEFAULT.contains(0) && QuietHours.DEFAULT.contains(6) && !QuietHours.DEFAULT.contains(7))
    }



    @Test
    fun oneFeedReadServesManyActions() = runTest {
        val h = Harness()
        h.postQuest(threshold = 10)

        h.run()

        assertEquals(10, h.api.liked.size)
        assertEquals(1, h.api.count("posts:"), "one read of the feed for ten likes")
    }

    @Test
    fun theQueueIsReadAgainAfterTenMinutes() = runTest {
        val h = Harness()
        h.postQuest(threshold = 20)

        h.engine.step()
        h.clock.current += QuestAutomationLimits.QUEUE_TTL + 1.minutes
        h.engine.step()

        assertEquals(2, h.api.count("posts:"))
    }

    @Test
    fun anExhaustedQueueIsRefilledBeforeItsTimeIsUp() = runTest {
        val h = Harness()
        h.api.posts = (1..2).map { AutomationPost("p$it", false, false, false) }.toMutableList()
        h.postQuest(threshold = 6)

        h.engine.step()
        h.clock.current += 2.minutes
        h.engine.step()
        val reads = h.api.count("posts:")
        h.clock.current += 2.minutes
        val third = h.engine.step()

        assertTrue(h.api.count("posts:") > reads, "the third action found the queue empty and read again")
        assertEquals(IdleReason.NoCandidates, (third as AutomationStep.Idle).why)
    }

    @Test
    fun feedReadsAreCappedPerHour() = runTest {
        val h = Harness()
        h.api.posts = mutableListOf()
        h.postQuest(threshold = 30)

        var last: AutomationStep? = null
        repeat(20) {
            last = h.engine.step()
            h.clock.current += 1.minutes
        }

        assertEquals(QuestAutomationLimits.MAX_READS_PER_HOUR, h.api.count("posts:"))
        assertEquals(WaitReason.ReadCap, (last as AutomationStep.Waiting).why)
    }



    @Test
    fun repeatedServerErrorsEndInAStopThatWaitsForTheOwner() = runTest {
        val h = Harness()
        h.postQuest()
        h.api.questsFailure = err(ApiError.Server(503))

        var step: AutomationStep = h.engine.step()
        var rounds = 1
        while (step is AutomationStep.Waiting && rounds < 20) {
            h.clock.current += step.retryIn
            step = h.engine.step()
            rounds++
        }

        assertEquals(AutomationStep.Stopped(StopReason.ServerErrors, null), step)
        assertEquals(QuestAutomationLimits.TRANSIENT_STOP_LIMIT, rounds)
        assertEquals(StopReason.ServerErrors, h.store.state.lastStop?.reason)
        assertNull(h.store.state.stoppedUntil, "no lock: the owner switches it on again")
    }

    @Test
    fun aRouteThatStaysClosedForAnHourIsAStop() = runTest {
        val route = SwitchableRoute(ready = false)
        val h = Harness(route = route)
        h.postQuest()

        assertEquals(WaitReason.RouteBlocked, (h.engine.step() as AutomationStep.Waiting).why)
        h.clock.current += 30.minutes
        assertEquals(WaitReason.RouteBlocked, (h.engine.step() as AutomationStep.Waiting).why)
        h.clock.current += 31.minutes
        val step = h.engine.step()

        assertEquals(AutomationStep.Stopped(StopReason.RouteClosed, null), step)
        assertEquals(emptyList(), h.api.calls)
    }

    @Test
    fun aRouteThatComesBackForgetsTheBlockedTime() = runTest {
        val route = SwitchableRoute(ready = false)
        val h = Harness(route = route)
        h.postQuest()
        h.engine.step()
        h.clock.current += 50.minutes
        route.ready = true
        h.engine.step()
        route.ready = false
        h.clock.current += 20.minutes

        assertEquals(WaitReason.RouteBlocked, (h.engine.step() as AutomationStep.Waiting).why)
    }



    @Test
    fun theNoteSaysWhatTheEngineIsDoing() = runTest {
        val h = Harness()
        h.commentQuest(threshold = 6)

        h.engine.step()
        assertEquals(AutomationNote(NoteCode.Probing, QuestTask.GivePiorunyToComments), h.store.state.note)
        h.clock.current += 90.seconds
        h.engine.step()
        assertEquals(AutomationNote(NoteCode.Working, QuestTask.GivePiorunyToComments), h.store.state.note)
    }

    @Test
    fun theDryRunNoteSaysItIsARehearsal() = runTest {
        val h = Harness()
        h.settings = h.settings.copy(dryRun = true)
        h.commentQuest()

        h.engine.step()

        assertEquals(NoteCode.DryRun, h.store.state.note?.code)
    }

    @Test
    fun theStatusLineShowsTheNoteTheNextActionAndAStickyStop() {
        val now = Instant.parse("2027-03-04T12:00:00Z")
        val working = AutomationState(note = AutomationNote(NoteCode.Working, QuestTask.GivePiorunyToComments), nextActionAt = now + 42.seconds)

        assertEquals(StatusLine(NoteCode.Working, QuestTask.GivePiorunyToComments, nextIn = 42.seconds), AutomationStatus.line(working, enabled = true, now = now))
        assertEquals(null, AutomationStatus.line(working, enabled = false, now = now), "off and nothing to tell: no line")
        val stopped = working.copy(lastStop = StopRecord(StopReason.NoProgress, now - 5.minutes))
        assertEquals(StatusLine(stop = StopReason.NoProgress), AutomationStatus.line(stopped, enabled = false, now = now))
        assertEquals(null, AutomationStatus.line(working.copy(lastStop = StopRecord(StopReason.Manual, now)), enabled = false, now = now))
        assertEquals(StatusLine(NoteCode.Starting), AutomationStatus.line(AutomationState(), enabled = true, now = now))
    }
}
