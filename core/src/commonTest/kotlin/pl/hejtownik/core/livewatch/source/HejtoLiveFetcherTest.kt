package pl.hejtownik.core.livewatch.source

import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.CoreLogger
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.LoginError
import pl.hejtownik.core.livewatch.FetchOutcome
import pl.hejtownik.core.livewatch.LiveCadence
import pl.hejtownik.core.livewatch.LiveSource
import pl.hejtownik.core.livewatch.VirtualClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class HejtoLiveFetcherTest {

    private class Rig(scope: TestScope, scan: LiveTextScan? = null, maxPages: Int = HejtoLiveFetcher.MAX_PAGES, var staff: Boolean = false, var gateOpen: Boolean = true) {
        val clock = VirtualClock(scope.testScheduler)
        val reads = ScriptedReads()
        val feed = LiveFeed()
        val log = mutableListOf<String>()
        val callTimes = mutableListOf<Pair<String, Instant>>()
        val fetcher = HejtoLiveFetcher(reads, feed, clock, scan, CoreLogger { log += it }, random = { 0.0 }, maxPages = maxPages, staffNames = { staff }, mayContinue = { gateOpen })

        init {
            clock.offset = 1.hours
            reads.onCall = { callTimes += it to clock.now() }
        }

        suspend fun fetch(source: LiveSource) = fetcher.fetch(source)
    }

    private fun newestFirst(range: IntRange) = range.reversed().map { post(it) }

    @Test
    fun withTheLevelGateClosedNothingIsReadAndNoRequestIsCounted() = runTest {
        val rig = Rig(this)
        rig.reads.permitted = false
        LiveSource.entries.forEach { assertEquals(FetchOutcome.Forbidden(requests = 0), rig.fetch(it)) }
        assertTrue(rig.reads.calls.isEmpty())
    }

    @Test
    fun theFirstReadIsABaselineWithTheBiggerPageAndNoNews() = runTest {
        val rig = Rig(this)
        rig.reads.posts += ok(newestFirst(1..3), limit = 30)
        assertEquals(FetchOutcome.Success(newItems = 0, requests = 1), rig.fetch(LiveSource.Posts))
        assertEquals(30, rig.reads.calls.single().limit)
        assertEquals(listOf("p3", "p2", "p1"), rig.feed.posts.value.items.map { it.uuid })
    }

    @Test
    fun laterReadsAskForTheSmallPageAndCountOnlyWhatIsNew() = runTest {
        val rig = Rig(this)
        rig.reads.posts += ok(newestFirst(1..3), limit = 30)
        rig.fetch(LiveSource.Posts)
        rig.reads.posts += ok(newestFirst(2..5), limit = 10)
        assertEquals(FetchOutcome.Success(newItems = 2, requests = 1), rig.fetch(LiveSource.Posts))
        assertEquals(10, rig.reads.calls.last().limit)
        assertEquals(listOf("p5", "p4", "p3", "p2", "p1"), rig.feed.posts.value.items.map { it.uuid })
    }

    @Test
    fun aPageThatIsOnlyReSortedOrRepeatedIsNotNews() = runTest {
        val rig = Rig(this)
        rig.reads.posts += ok(listOf(post(2), post(1)))
        rig.fetch(LiveSource.Posts)
        rig.reads.posts += ok(listOf(post(1), post(2), post(2)))
        assertEquals(0, (rig.fetch(LiveSource.Posts) as FetchOutcome.Success).newItems)
        assertEquals(2, rig.feed.posts.value.items.size)
    }

    @Test
    fun aNewItemWithTheSameTimestampAsTheNewestIsNotDropped() = runTest {
        val rig = Rig(this)
        rig.reads.posts += ok(listOf(post(2), post(1)))
        rig.fetch(LiveSource.Posts)
        rig.reads.posts += ok(listOf(post(9, createdAt = at(2)), post(2), post(1)))
        assertEquals(1, (rig.fetch(LiveSource.Posts) as FetchOutcome.Success).newItems)
        assertTrue(rig.feed.posts.value.items.any { it.uuid == "p9" })
    }

    @Test
    fun anOlderItemThatSlidIntoThePageAfterADeletionIsNotNews() = runTest {
        val rig = Rig(this)
        val recent = (1..5).reversed().map { post(it, createdAt = at(1000 + it)) }
        rig.reads.posts += ok(recent)
        rig.fetch(LiveSource.Posts)
        rig.reads.posts += ok(recent + post(0, createdAt = at(10)))
        assertEquals(0, (rig.fetch(LiveSource.Posts) as FetchOutcome.Success).newItems)
        assertFalse(rig.feed.posts.value.items.any { it.uuid == "p0" })
    }

    @Test
    fun aFullPageOfNewItemsReadsTheNextPageSpacedAndReportsBothRequests() = runTest {
        val rig = Rig(this)
        rig.reads.posts += ok(newestFirst(1..3), limit = 30)
        rig.fetch(LiveSource.Posts)
        rig.reads.posts += ok(newestFirst(4..13), limit = 10)
        rig.reads.posts += ok(newestFirst(1..3), limit = 10, page = 2)
        val outcome = rig.fetch(LiveSource.Posts)
        assertEquals(FetchOutcome.Success(newItems = 10, requests = 2), outcome)
        assertEquals(listOf(1, 2), rig.reads.calls.takeLast(2).map { it.page })
        val (first, second) = rig.callTimes.takeLast(2).map { it.second }
        assertTrue(second - first >= LiveCadence.minSpacing, "${second - first}")
        assertEquals(0, rig.feed.posts.value.gaps)
    }

    @Test
    fun whenEveryPageAllowedIsStillAllNewTheBatchCarriesAGapAndALowerBound() = runTest {
        val rig = Rig(this)
        rig.reads.posts += ok(newestFirst(1..3), limit = 30)
        rig.fetch(LiveSource.Posts)
        rig.reads.posts += ok(newestFirst(24..33), total = 103, limit = 10)
        rig.reads.posts += ok(newestFirst(14..23), total = 103, limit = 10, page = 2)
        rig.reads.posts += ok(newestFirst(4..13), total = 103, limit = 10, page = 3)
        val outcome = rig.fetch(LiveSource.Posts)
        assertEquals(FetchOutcome.Success(newItems = 30, requests = 3), outcome)
        val state = rig.feed.posts.value
        assertEquals(1, state.gaps)
        assertEquals(70, state.missedAtLeast)
        assertEquals(3, rig.reads.calls.takeLast(3).size)
    }

    @Test
    fun aGapWithACappedTotalStillSaysAtLeastOneWasMissed() = runTest {
        val rig = Rig(this, maxPages = 1)
        rig.reads.posts += ok(newestFirst(1..3), total = 1000, limit = 30)
        rig.fetch(LiveSource.Posts)
        rig.reads.posts += ok(newestFirst(4..13), total = 1000, limit = 10)
        assertEquals(FetchOutcome.Success(newItems = 10, requests = 1), rig.fetch(LiveSource.Posts))
        assertEquals(1, rig.feed.posts.value.missedAtLeast)
    }

    @Test
    fun aShortPageOfNewItemsIsNotAGap() = runTest {
        val rig = Rig(this)
        rig.reads.posts += ok(newestFirst(1..3), limit = 30)
        rig.fetch(LiveSource.Posts)
        rig.reads.posts += ok(newestFirst(4..8), limit = 10)
        assertEquals(FetchOutcome.Success(newItems = 5, requests = 1), rig.fetch(LiveSource.Posts))
        assertEquals(0, rig.feed.posts.value.gaps)
    }

    @Test
    fun aServerThatCapsThePageBelowTheAskedLimitIsStillSeenAsFull() = runTest {
        val rig = Rig(this)
        rig.reads.posts += ok(newestFirst(1..3), limit = 30)
        rig.fetch(LiveSource.Posts)
        rig.reads.posts += ok(newestFirst(4..8), limit = 5)
        rig.reads.posts += ok(newestFirst(1..3), limit = 5, page = 2)
        assertEquals(FetchOutcome.Success(newItems = 5, requests = 2), rig.fetch(LiveSource.Posts))
    }

    @Test
    fun aFailureOnTheSecondPageDropsTheWholeTickAndTheNextOneReadsItAgain() = runTest {
        val rig = Rig(this)
        rig.reads.posts += ok(newestFirst(1..3), limit = 30)
        rig.fetch(LiveSource.Posts)
        rig.reads.posts += ok(newestFirst(4..13), limit = 10)
        rig.reads.posts += err(ApiError.Server(503))
        assertEquals(FetchOutcome.Unavailable(offline = false, requests = 2), rig.fetch(LiveSource.Posts))
        assertEquals(3, rig.feed.posts.value.items.size)
        rig.reads.posts += ok(newestFirst(4..13), limit = 10)
        rig.reads.posts += ok(newestFirst(1..3), limit = 10, page = 2)
        assertEquals(FetchOutcome.Success(newItems = 10, requests = 2), rig.fetch(LiveSource.Posts))
    }

    @Test
    fun aLevelLostBetweenTwoPagesStopsBeforeTheSecondRequestAndCountsOnlyTheFirst() = runTest {
        val rig = Rig(this)
        rig.reads.posts += ok(newestFirst(1..3), limit = 30)
        rig.fetch(LiveSource.Posts)
        rig.reads.posts += ok(newestFirst(4..13), limit = 10)
        rig.reads.onCall = { rig.reads.permitted = false }
        assertEquals(FetchOutcome.Forbidden(requests = 1), rig.fetch(LiveSource.Posts))
        assertEquals(2, rig.reads.calls.size)
        rig.reads.permitted = true
        rig.reads.onCall = {}
        rig.reads.resolved += ok(listOf(report(1, "resolved", decidedAt = at(1))))
        rig.reads.onCall = { rig.reads.permitted = false }
        assertEquals(FetchOutcome.Forbidden(requests = 1), rig.fetch(LiveSource.Decisions))
        assertFalse("rejected" in rig.reads.names)
    }

    @Test
    fun aScreenThatStopsBetweenTwoPagesSendsNoFurtherPageAndTheBatchCarriesAGap() = runTest {
        val rig = Rig(this)
        rig.reads.posts += ok(newestFirst(1..3), limit = 30)
        rig.fetch(LiveSource.Posts)
        rig.reads.posts += ok(newestFirst(24..33), total = 103, limit = 10)
        rig.reads.onCall = { rig.gateOpen = false }
        val outcome = rig.fetch(LiveSource.Posts)
        assertEquals(FetchOutcome.Success(newItems = 10, requests = 1), outcome)
        assertEquals(2, rig.reads.calls.size)
        assertEquals(1, rig.feed.posts.value.gaps)
    }

    @Test
    fun aScreenThatStopsBetweenTheTwoDecisionListsAsksNoSecondListAndDropsTheTick() = runTest {
        val rig = Rig(this)
        rig.reads.resolved += ok(listOf(report(2, "resolved", decidedAt = at(20))), limit = 20)
        rig.reads.onCall = { rig.gateOpen = false }
        assertEquals(FetchOutcome.Unavailable(offline = false, requests = 1), rig.fetch(LiveSource.Decisions))
        assertEquals(listOf("resolved"), rig.reads.names)
        assertEquals(emptyList(), rig.feed.decisions.value.items)
    }

    @Test
    fun aBurstOfFortyCommentsIsAllReadOnceAndNoneTwice() = runTest {
        val rig = Rig(this)
        rig.reads.comments += ok(listOf(comment(1)), limit = 30)
        rig.fetch(LiveSource.Comments)
        rig.reads.comments += ok((12..41).reversed().map { comment(it) }, limit = 30)
        rig.reads.comments += ok((1..11).reversed().map { comment(it) }, limit = 30, page = 2)
        assertEquals(FetchOutcome.Success(newItems = 40, requests = 2), rig.fetch(LiveSource.Comments))
        assertEquals(41, rig.feed.comments.value.items.size)
        assertEquals(41, rig.feed.comments.value.items.map { it.uuid }.toSet().size)
    }

    @Test
    fun commentsKeepThePostTheyAreUnder() = runTest {
        val rig = Rig(this)
        rig.reads.comments += ok(listOf(comment(1)))
        rig.fetch(LiveSource.Comments)
        assertEquals("post-1", rig.feed.comments.value.items.single().postSlug)
    }

    @Test
    fun reportsAreASnapshotAndOnlyUnseenOnesAreNews() = runTest {
        val rig = Rig(this)
        rig.reads.pending += ok((1..3).reversed().map { report(it) }, total = 14, limit = 20)
        assertEquals(FetchOutcome.Success(newItems = 0, requests = 1), rig.fetch(LiveSource.Reports))
        assertEquals(20, rig.reads.calls.last().limit)
        assertEquals(14, rig.feed.reports.value.total)
        rig.reads.pending += ok((2..5).reversed().map { report(it) }, total = 16, limit = 10)
        assertEquals(FetchOutcome.Success(newItems = 2, requests = 1), rig.fetch(LiveSource.Reports))
        assertEquals(10, rig.reads.calls.last().limit)
        assertEquals(listOf("r5", "r4", "r3", "r2"), rig.feed.reports.value.items.map { it.uuid })
        assertEquals(16, rig.feed.counters.value.getValue(LiveCounter.PendingReports).value)
    }

    @Test
    fun decisionsAreTwoSpacedRequestsAndEmitOnlyWhenBothAnswered() = runTest {
        val rig = Rig(this)
        rig.reads.resolved += ok(listOf(report(2, "resolved", decidedAt = at(20))), limit = 20)
        rig.reads.rejected += ok(listOf(report(1, "rejected", decidedAt = at(10))), limit = 20)
        assertEquals(FetchOutcome.Success(newItems = 0, requests = 2), rig.fetch(LiveSource.Decisions))
        val (a, b) = rig.callTimes.map { it.second }
        assertTrue(b - a >= LiveCadence.minSpacing)
        assertEquals(listOf("r2", "r1"), rig.feed.decisions.value.items.map { it.uuid })
        assertEquals(listOf(false, true), rig.feed.decisions.value.items.map { it.rejected })

        rig.reads.resolved += ok(listOf(report(3, "resolved", decidedAt = at(30))), limit = 20)
        rig.reads.rejected += err(ApiError.Server(500))
        assertEquals(FetchOutcome.Unavailable(offline = false, requests = 2), rig.fetch(LiveSource.Decisions))
        assertEquals(2, rig.feed.decisions.value.items.size)
    }

    @Test
    fun aDecisionKeepsWhenItWasFiledAndWhoDecidedItFromTheActionOfItsKindForAnAdminOnly() = runTest {
        val rig = Rig(this, staff = true)
        val actions = listOf(
            pl.hejtownik.core.model.ReportAction(author = pl.hejtownik.core.model.UserSummary("pierwszy"), type = "comment", actions = listOf("moderator-note")),
            pl.hejtownik.core.model.ReportAction(author = pl.hejtownik.core.model.UserSummary("decydujacy"), type = "resolved", actions = listOf("deleted")),
        )
        rig.reads.resolved += ok(listOf(report(2, "resolved", createdAt = at(5), decidedAt = at(20)).copy(actions = actions)), limit = 20)
        rig.reads.rejected += ok(listOf(report(1, "rejected", createdAt = at(1), decidedAt = at(10))), limit = 20)
        rig.fetch(LiveSource.Decisions)

        val byId = rig.feed.decisions.value.items.associateBy { it.uuid }
        assertEquals("decydujacy", byId.getValue("r2").moderator)
        assertEquals(at(5), byId.getValue("r2").reportedAt)
        assertEquals(null, byId.getValue("r1").moderator, "no action, nobody to name")
        assertEquals(at(1), byId.getValue("r1").reportedAt)
        assertTrue("decydujacy" !in byId.getValue("r2").toString())
    }

    @Test
    fun noNameOfWhoDecidedIsHeldForAnyoneButAnAdmin() = runTest {
        val rig = Rig(this)
        val actions = listOf(pl.hejtownik.core.model.ReportAction(author = pl.hejtownik.core.model.UserSummary("decydujacy"), type = "resolved", actions = listOf("deleted")))
        rig.reads.resolved += ok(listOf(report(2, "resolved", createdAt = at(5), decidedAt = at(20)).copy(actions = actions)), limit = 20)
        rig.reads.rejected += ok(emptyList<pl.hejtownik.core.model.Report>(), limit = 20)
        rig.fetch(LiveSource.Decisions)

        val held = rig.feed.decisions.value.items.single()
        assertEquals(null, held.moderator, "a session below admin never reads the name")
        assertEquals(at(5), held.reportedAt)
        assertEquals(listOf("deleted"), held.actions)


        rig.staff = true
        rig.reads.resolved += ok(listOf(report(3, "resolved", createdAt = at(6), decidedAt = at(30)).copy(actions = actions)), limit = 20)
        rig.reads.rejected += ok(emptyList<pl.hejtownik.core.model.Report>(), limit = 20)
        rig.fetch(LiveSource.Decisions)
        assertEquals("decydujacy", rig.feed.decisions.value.items.first { it.uuid == "r3" }.moderator)
        rig.staff = false
        rig.reads.resolved += ok(listOf(report(4, "resolved", createdAt = at(7), decidedAt = at(40)).copy(actions = actions)), limit = 20)
        rig.reads.rejected += ok(emptyList<pl.hejtownik.core.model.Report>(), limit = 20)
        rig.fetch(LiveSource.Decisions)
        assertEquals(null, rig.feed.decisions.value.items.first { it.uuid == "r4" }.moderator)
    }

    @Test
    fun clippedTextsLoseControlAndBidiControlCharacters() {
        assertEquals("abc", LiveClip.line("a\u0000b\u202Ec", 10))
        assertEquals("a b", LiveClip.line("a\n\t b", 10), "white space still collapses to one space")
        assertEquals("ab", LiveClip.line("a\u2066b\u200F", 10))
        assertEquals("tytul", LiveClip.line("\u202Etytul", 10), "an unterminated override is gone")
    }

    @Test
    fun aRefusalOfTheFirstDecisionListNeverAsksTheSecond() = runTest {
        val rig = Rig(this)
        rig.reads.resolved += err(ApiError.Forbidden)
        assertEquals(FetchOutcome.Forbidden(requests = 1), rig.fetch(LiveSource.Decisions))
        assertEquals(listOf("resolved"), rig.reads.names)
    }

    @Test
    fun theCountersGoToTheFeedAndTheCapIsMarked() = runTest {
        val rig = Rig(this)
        rig.reads.totals += ApiResult.Ok(5)
        rig.reads.totals += ApiResult.Ok(1000)
        rig.reads.totals += ApiResult.Ok(88_000)
        assertEquals(FetchOutcome.Success(newItems = 0, requests = 1), rig.fetch(LiveSource.ReportsBot))
        assertEquals(FetchOutcome.Success(newItems = 0, requests = 1), rig.fetch(LiveSource.Posts24h))
        assertEquals(FetchOutcome.Success(newItems = 0, requests = 1), rig.fetch(LiveSource.UsersTotal))
        val counters = rig.feed.counters.value
        assertEquals(5, counters.getValue(LiveCounter.BotPendingReports).value)
        assertFalse(counters.getValue(LiveCounter.BotPendingReports).capped)
        assertTrue(counters.getValue(LiveCounter.Posts24h).capped)
        assertEquals(88_000, counters.getValue(LiveCounter.UsersTotal).value)
    }

    @Test
    fun everyApiErrorBecomesTheRightOutcomeWithOneRequest() = runTest {
        val table: List<Pair<ApiError, FetchOutcome>> = listOf(
            ApiError.Unauthorized to FetchOutcome.Unauthorized(requests = 1),
            ApiError.Forbidden to FetchOutcome.Forbidden(requests = 1),
            ApiError.RateLimited(12.seconds) to FetchOutcome.RateLimited(12.seconds, requests = 1),
            ApiError.Challenge to FetchOutcome.RateLimited(5.minutes, requests = 1),
            ApiError.Server(503) to FetchOutcome.Unavailable(offline = false, requests = 1),
            ApiError.Network(RuntimeException("x")) to FetchOutcome.Unavailable(offline = true, requests = 1),
            ApiError.Decoding("/reports", "bad") to FetchOutcome.BadShape(requests = 1),
            ApiError.Validation("400") to FetchOutcome.BadShape(requests = 1),
            ApiError.NotFound to FetchOutcome.BadShape(requests = 1),
            ApiError.LoginFailed(LoginError.Network(RuntimeException("x"))) to FetchOutcome.Unauthorized(requests = 1),
        )
        for ((error, expected) in table) {
            val rig = Rig(this)
            rig.reads.pending += err(error)
            rig.reads.posts += err(error)
            rig.reads.totals += err(error)
            assertEquals(expected, rig.fetch(LiveSource.Reports), "reports $error")
            assertEquals(expected, rig.fetch(LiveSource.Posts), "posts $error")
            assertEquals(expected, rig.fetch(LiveSource.UsersTotal), "users $error")
        }
    }

    @Test
    fun aFailedReadLeavesTheCursorAloneSoTheBaselineStillComesLater() = runTest {
        val rig = Rig(this)
        rig.reads.posts += err(ApiError.Unauthorized)
        rig.fetch(LiveSource.Posts)
        rig.reads.posts += ok(newestFirst(1..3), limit = 30)
        assertEquals(FetchOutcome.Success(newItems = 0, requests = 1), rig.fetch(LiveSource.Posts))
        assertEquals(30, rig.reads.calls.last().limit)
    }

    @Test
    fun resetStartsTheStreamsOverWithABaseline() = runTest {
        val rig = Rig(this)
        rig.reads.posts += ok(newestFirst(1..3))
        rig.fetch(LiveSource.Posts)
        rig.fetcher.reset()
        rig.reads.posts += ok(newestFirst(1..3))
        assertEquals(0, (rig.fetch(LiveSource.Posts) as FetchOutcome.Success).newItems)
        assertEquals(30, rig.reads.calls.last().limit)
    }

    @Test
    fun theScanSeesEveryEmittedItemOnceWithClippedTextAndAThrowingScanDoesNotStopTheFetch() = runTest {
        val scanned = mutableListOf<Triple<String, String, String>>()
        var failFirst = true
        val rig = Rig(this, scan = { item, text ->
            scanned += Triple(item.key, text.title, text.body)
            if (failFirst) {
                failFirst = false
                throw IllegalStateException("boom")
            }
        })
        val long = "a".repeat(10_000)
        rig.reads.posts += ok(listOf(post(2, body = long), post(1)), limit = 30)
        assertEquals(FetchOutcome.Success(newItems = 0, requests = 1), rig.fetch(LiveSource.Posts))
        assertEquals(listOf("post:p2", "post:p1"), scanned.map { it.first })
        assertEquals(LiveClip.MAX_SCAN_CHARS, scanned.first().third.length)
        assertEquals("Tytul 2", scanned.first().second)
        rig.reads.posts += ok(listOf(post(3), post(2), post(1)), limit = 10)
        rig.fetch(LiveSource.Posts)
        assertEquals(listOf("post:p2", "post:p1", "post:p3"), scanned.map { it.first })
        rig.reads.comments += ok(listOf(comment(1, body = "tekst")))
        rig.fetch(LiveSource.Comments)
        assertEquals(Triple("comment:c1", "", "tekst"), scanned.last())
    }

    @Test
    fun storedRecordsAreClippedAndNoLogLineHoldsContent() = runTest {
        val rig = Rig(this)
        val secret = "SECRET_MARKER"
        val loud = secret + "x".repeat(500)
        rig.reads.posts += ok(listOf(post(1, title = loud, body = loud)))
        rig.reads.comments += ok(listOf(comment(1, body = loud)))
        rig.reads.pending += ok(listOf(report(1)))
        rig.fetch(LiveSource.Posts)
        rig.fetch(LiveSource.Comments)
        rig.fetch(LiveSource.Reports)
        val stored = rig.feed.posts.value.items.single()
        assertEquals(LiveClip.MAX_TITLE, stored.title.length)
        assertTrue(stored.excerpt.length <= LiveClip.MAX_EXCERPT)
        assertEquals(LiveClip.MAX_EXCERPT, rig.feed.comments.value.items.single().excerpt.length)
        assertTrue(rig.log.isNotEmpty())
        assertTrue(rig.log.none { secret in it || "autor" in it || "post-1" in it }, rig.log.toString())
    }

    @Test
    fun theClipCollapsesWhiteSpaceAndNeverCutsASurrogatePairInHalf() {
        assertEquals("a b c", LiveClip.line("  a \n\t b   c  ", 50))
        val emoji = "x" + "\uD83D\uDE00"
        assertEquals("x", LiveClip.line(emoji, 2))
        assertEquals("", LiveClip.line(null, 5))
        assertEquals("abc", LiveClip.raw("abcdef", 3))
    }

    @Test
    fun theFlagsOfAPostAndACommentAreCarried() = runTest {
        val rig = Rig(this)
        rig.reads.posts += ok(listOf(post(1).copy(explicitLanguage = true, nsfw = true, status = "deleted")))
        rig.fetch(LiveSource.Posts)
        val flags = rig.feed.posts.value.items.single().flags
        assertTrue(flags.explicitLanguage && flags.nsfw && flags.deleted)
        assertFalse(flags.controversial)
        assertIs<LivePost>(rig.feed.posts.value.items.single())
    }

    @Test
    fun aFutureDatedItemIsShownAtMostFiveMinutesAheadAndDoesNotHideLaterNews() = runTest {
        val rig = Rig(this)
        val now = rig.clock.now()
        rig.reads.posts += ok(listOf(post(1, createdAt = FAR_FUTURE), post(2, createdAt = now - 1.minutes)))
        rig.fetch(LiveSource.Posts)
        assertEquals(now + 5.minutes, rig.feed.posts.value.items.first().at)
        rig.reads.posts += ok(listOf(post(3, createdAt = now), post(1, createdAt = FAR_FUTURE), post(2, createdAt = now - 1.minutes)))
        assertEquals(1, (rig.fetch(LiveSource.Posts) as FetchOutcome.Success).newItems)
    }

    @Test
    fun aDecisionWithoutADecisionTimeIsNotDroppedAsOlder() = runTest {
        val rig = Rig(this)
        rig.reads.resolved += ok(listOf(report(1, "resolved", decidedAt = at(1000))))
        rig.reads.rejected += ok(emptyList<pl.hejtownik.core.model.Report>())
        rig.fetch(LiveSource.Decisions)
        rig.reads.resolved += ok(listOf(report(2, "resolved", createdAt = at(5), decidedAt = null), report(1, "resolved", decidedAt = at(1000))))
        rig.reads.rejected += ok(emptyList<pl.hejtownik.core.model.Report>())
        assertEquals(1, (rig.fetch(LiveSource.Decisions) as FetchOutcome.Success).newItems)
    }

    @Test
    fun a401OnASecondarySourceRightAfterTheBaseSucceededIsARefusalOfThatSource() = runTest {
        val rig = Rig(this)
        rig.reads.pending += ok(listOf(report(1)))
        rig.fetch(LiveSource.Reports)
        rig.reads.comments += err(ApiError.Unauthorized)
        rig.reads.totals += err(ApiError.Unauthorized)
        assertEquals(FetchOutcome.Forbidden(requests = 1), rig.fetch(LiveSource.Comments))
        assertEquals(FetchOutcome.Forbidden(requests = 1), rig.fetch(LiveSource.UsersTotal))
    }

    @Test
    fun a401OnASecondarySourceWithoutARecentBaseSuccessGoesToTheScheduler() = runTest {
        val rig = Rig(this)
        rig.reads.comments += err(ApiError.Unauthorized)
        assertEquals(FetchOutcome.Unauthorized(requests = 1), rig.fetch(LiveSource.Comments))
        rig.reads.pending += ok(listOf(report(1)))
        rig.fetch(LiveSource.Reports)
        rig.clock.offset += 2.minutes
        rig.reads.comments += err(ApiError.Unauthorized)
        assertEquals(FetchOutcome.Unauthorized(requests = 1), rig.fetch(LiveSource.Comments))
    }

    @Test
    fun a401OnTheBaseSourceIsUnauthorizedAndClearsTheRecentSuccess() = runTest {
        val rig = Rig(this)
        rig.reads.pending += ok(listOf(report(1)))
        rig.fetch(LiveSource.Reports)
        rig.reads.pending += err(ApiError.Unauthorized)
        assertEquals(FetchOutcome.Unauthorized(requests = 1), rig.fetch(LiveSource.Reports))
        rig.reads.comments += err(ApiError.Unauthorized)
        assertEquals(FetchOutcome.Unauthorized(requests = 1), rig.fetch(LiveSource.Comments))
        rig.reads.pending += ok(listOf(report(1)))
        rig.fetch(LiveSource.Reports)
        rig.fetcher.reset()
        rig.reads.comments += err(ApiError.Unauthorized)
        assertEquals(FetchOutcome.Unauthorized(requests = 1), rig.fetch(LiveSource.Comments))
    }

    @Test
    fun onlyAPageOfItemsIsLookedAtWhateverTheServerSends() = runTest {
        val rig = Rig(this)
        rig.reads.posts += ok((1..20_000).map { post(it) }, total = 20_000, limit = 30)
        assertEquals(FetchOutcome.Success(newItems = 0, requests = 1), rig.fetch(LiveSource.Posts))
        assertEquals(30, rig.feed.posts.value.items.size)
        rig.reads.comments += ok((1..20_000).map { comment(it) }, total = 20_000, limit = 30)
        rig.fetch(LiveSource.Comments)
        assertEquals(30, rig.feed.comments.value.items.size)
        rig.reads.pending += ok((1..20_000).map { report(it) }, total = 20_000, limit = 20)
        rig.fetch(LiveSource.Reports)
        assertEquals(20, rig.feed.reports.value.items.size)
    }

    @Test
    fun everyKeptStringIsBoundedAndAnItemWithoutAnIdIsSkippedAndCounted() = runTest {
        val rig = Rig(this)
        val huge = "h".repeat(100_000)
        val big = post(1).copy(author = pl.hejtownik.core.model.UserSummary(huge))
            .copy(tags = (1..50).map { pl.hejtownik.core.model.TagRef(huge) }, community = pl.hejtownik.core.model.CommunityRef(huge, huge))
        rig.reads.posts += ok(listOf(big, post(2).copy(uuid = " "), post(3).copy(uuid = "")))
        rig.fetch(LiveSource.Posts)
        val stored = rig.feed.posts.value.items.single()
        assertEquals(LiveClip.MAX_NAME, stored.author.length)
        assertEquals(LiveClip.MAX_ID, stored.community!!.length)
        assertEquals(LiveClip.MAX_TAGS, stored.tags.size)
        assertTrue(stored.tags.all { it.length == LiveClip.MAX_NAME })
        assertEquals(2L, rig.fetcher.skippedItems)
        assertTrue(rig.log.last().endsWith("skipped=2"), rig.log.last())

        val hugeReport = report(1).copy(reason = huge, type = huge)
        rig.reads.pending += ok(listOf(hugeReport, report(2).copy(uuid = "")))
        rig.fetch(LiveSource.Reports)
        val kept = rig.feed.reports.value.items.single()
        assertEquals(LiveClip.MAX_REASON, kept.reason!!.length)
        assertEquals(LiveClip.MAX_TYPE, kept.targetType!!.length)

        val manyActions = report(5, "resolved", decidedAt = at(5)).copy(
            reason = huge,
            actions = listOf(pl.hejtownik.core.model.ReportAction(actions = (1..100).map { "a$it" + huge })),
        )
        rig.reads.resolved += ok(listOf(manyActions))
        rig.reads.rejected += ok(emptyList<pl.hejtownik.core.model.Report>())
        rig.fetch(LiveSource.Decisions)
        val decision = rig.feed.decisions.value.items.single()
        assertEquals(LiveClip.MAX_ACTIONS, decision.actions.size)
        assertTrue(decision.actions.all { it.length <= LiveClip.MAX_NAME })
        assertEquals(LiveClip.MAX_REASON, decision.reason!!.length)
    }

    @Test
    fun theCursorIsCommittedOnlyAfterTheSinkTookTheBatch() = runTest {
        val clock = VirtualClock(testScheduler).also { it.offset = 1.hours }
        val reads = ScriptedReads()
        val feed = LiveFeed()
        var failOnce = true
        val flaky = object : LiveFeedSink by feed {
            override fun posts(batch: LiveBatch<LivePost>) {
                if (failOnce) {
                    failOnce = false
                    throw IllegalStateException("sink down")
                }
                feed.posts(batch)
            }
        }
        val fetcher = HejtoLiveFetcher(reads, flaky, clock, random = { 0.0 })
        reads.posts += ok(newestFirst(1..3), limit = 30)
        try {
            fetcher.fetch(LiveSource.Posts)
        } catch (_: IllegalStateException) {
        }
        reads.posts += ok(newestFirst(1..3), limit = 30)
        assertEquals(FetchOutcome.Success(newItems = 0, requests = 1), fetcher.fetch(LiveSource.Posts))
        assertEquals(30, reads.calls.last().limit)
        assertEquals(3, feed.posts.value.items.size)
    }

    private companion object {
        val FAR_FUTURE: Instant = Instant.parse("2099-01-01T00:00:00Z")
    }

    @Test
    fun anIdentifierUsedAsATargetIsNeverCutAndOneThatCannotFitIsSkippedAndCounted() = runTest {
        val rig = Rig(this)
        val medium = "m".repeat(LiveClip.MAX_ID - 1)
        val tooLong = "t".repeat(300)
        rig.reads.posts += ok(listOf(post(1).copy(slug = medium, uuid = medium), post(2).copy(slug = tooLong), post(3).copy(uuid = tooLong)))
        rig.fetch(LiveSource.Posts)
        val post = rig.feed.posts.value.items.single()
        assertEquals(medium, post.slug)
        assertEquals(medium, post.uuid)
        assertEquals(2L, rig.fetcher.skippedItems)

        val eightyOne = "c".repeat(81)
        rig.reads.comments += ok(listOf(comment(1).copy(postSlug = eightyOne), comment(2).copy(postSlug = tooLong)))
        rig.fetch(LiveSource.Comments)
        assertEquals(eightyOne, rig.feed.comments.value.items.single().postSlug)

        rig.reads.pending += ok(listOf(report(1).copy(identifier = "i".repeat(LiveClip.MAX_IDENTIFIER)), report(2).copy(identifier = tooLong)))
        rig.fetch(LiveSource.Reports)
        assertEquals("i".repeat(LiveClip.MAX_IDENTIFIER), rig.feed.reports.value.items.single().identifier)
        assertEquals(4L, rig.fetcher.skippedItems)
    }

    @Test
    fun aPostFlaggedAfterItWasShownIsUpdatedInPlaceAndIsNotNews() = runTest {
        val rig = Rig(this)
        rig.reads.posts += ok(listOf(post(3), post(2), post(1)))
        rig.fetch(LiveSource.Posts)
        val order = rig.feed.posts.value.items.map { it.uuid }
        rig.reads.posts += ok(
            listOf(
                post(3),
                post(2).copy(pendingReports = pl.hejtownik.core.model.PendingReports(pending = 2), explicitLanguage = true),
                post(1).copy(status = "deleted"),
            ),
        )
        assertEquals(FetchOutcome.Success(newItems = 0, requests = 1), rig.fetch(LiveSource.Posts))
        val items = rig.feed.posts.value.items
        assertEquals(order, items.map { it.uuid })
        assertEquals(2, items[1].flags.pendingReports)
        assertTrue(items[1].flags.explicitLanguage)
        assertTrue(items[2].flags.deleted)
        assertFalse(items[0].flags.deleted)
    }

    @Test
    fun aCommentReportedOrDeletedAfterItWasShownIsUpdatedInPlace() = runTest {
        val rig = Rig(this)
        rig.reads.comments += ok(listOf(comment(2), comment(1)))
        rig.fetch(LiveSource.Comments)
        rig.reads.comments += ok(listOf(comment(2).copy(status = "deleted"), comment(1).copy(pendingReports = pl.hejtownik.core.model.PendingReports(pending = 1))))
        assertEquals(0, (rig.fetch(LiveSource.Comments) as FetchOutcome.Success).newItems)
        val items = rig.feed.comments.value.items
        assertEquals(listOf("c2", "c1"), items.map { it.uuid })
        assertTrue(items[0].flags.deleted)
        assertEquals(1, items[1].flags.pendingReports)
    }

    @Test
    fun aRefreshedItemThatLeftTheFeedIsNotAddedBack() {
        val small = LiveFeed(postCapacity = 1)
        small.posts(LiveBatch(listOf(post(2).toLive(at(1000))), at(100), baseline = true))
        small.posts(LiveBatch(emptyList(), at(101), refreshed = listOf(post(1).copy(status = "deleted").toLive(at(1000)))))
        assertEquals(listOf("p2"), small.posts.value.items.map { it.uuid })
    }
}
