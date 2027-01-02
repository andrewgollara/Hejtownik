package pl.hejtownik.core.moderation

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SecretStore
import pl.hejtownik.core.model.ModeratorLevel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class ActionLogTest {

    private class MemorySecrets : SecretStore {
        val values = mutableMapOf<String, String>()
        override suspend fun read(key: String): String? = values[key]
        override suspend fun write(key: String, value: String) { values[key] = value }
        override suspend fun remove(key: String) { values.remove(key) }
    }

    private class TestClock(var at: Instant = Instant.fromEpochMilliseconds(1_800_000_000_000)) : Clock {
        override fun now(): Instant = at
    }

    private val clock = TestClock()
    private val secrets = MemorySecrets()
    private var salts = 0
    private fun log(capacity: Int = ActionLog.DEFAULT_CAPACITY, store: SecretStore = secrets) =
        ActionLog(store, clock, capacity = capacity, newSalt = { "salt0000${salts++}" })

    private val delete = ModerationOp.Delete(DecisionTarget.Comment, "comment-uuid-1", "the-post-slug", "SomeUser", DeleteReason.Spam, "your text is secret")
    private val warn = ModerationOp.Warn("SomeUser", "a warning that names things")

    @Test
    fun anAcceptedOpIsOneEntryWithAKindATargetTypeAndAHash() = runTest {
        val log = log()
        log.done(delete)
        val entry = log.entries.value.single()
        assertEquals(LoggedAction.Deleted, entry.action)
        assertEquals(LoggedTarget.Comment, entry.target)
        assertEquals(LoggedResult.Done, entry.result)
        assertEquals(clock.now(), entry.at)
        assertEquals(8, entry.targetHash.length)
        assertTrue(entry.targetHash.all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun theSameTargetHasTheSameHashAndAnotherHasAnotherOne() = runTest {
        val log = log()
        log.done(warn)
        log.done(ModerationOp.Warn("someuser ", "another warning"))
        log.done(ModerationOp.Warn("someone-else", "x".repeat(5)))
        val (third, second, first) = log.entries.value
        assertEquals(first.targetHash, second.targetHash, "case and spaces do not make another person")
        assertNotEquals(first.targetHash, third.targetHash)
    }

    @Test
    fun nothingButKindsAndAHashIsEverStored() = runTest {
        val log = log()
        log.done(delete)
        log.done(warn)
        log.done(ModerationOp.Flags("another-slug", nsfw = true, community = "community-slug", moderatorNote = "a note about a person"))
        val stored = secrets.values.getValue(ActionLog.KEY)
        for (secret in listOf("SomeUser", "someuser", "comment-uuid-1", "the-post-slug", "your text is secret", "a warning that names things", "another-slug", "community-slug", "a note about a person")) {
            assertFalse(secret in stored, "the stored log must not contain: $secret")
            assertFalse(secret.lowercase() in stored.lowercase(), "nor its lower case: $secret")
        }
        assertFalse(delete.toString().contains("comment-uuid-1") && stored.contains("comment-uuid-1"))
    }

    @Test
    fun aDecisionIsOneEntryPerActionAndARejectionSaysSo() = runTest {
        val log = log()
        val draft = ReportDecisionDraft(
            DecisionType.Resolved, linkedSetOf(ModerationAction.Deleted, ModerationAction.Ban), deleteReason = DeleteReason.Spam, ban = BanDraft(BanDuration.Days7, "reason"),
        )
        val decision = checkNotNull(ReportDecision.createOrNull(draft, DecisionTarget.Post, ModeratorLevel.Moderator))
        log.done(ModerationOp.Decide("report-uuid", decision, emptyList()))
        assertEquals(listOf(LoggedAction.Deleted, LoggedAction.Ban), log.entries.value.map { it.action })
        assertEquals(1, log.entries.value.map { it.targetHash }.toSet().size)
        assertTrue(log.entries.value.all { it.target == LoggedTarget.Post })
        val rejected = checkNotNull(ReportDecision.createOrNull(ReportDecisionDraft(DecisionType.Rejected), DecisionTarget.Comment, ModeratorLevel.Moderator1))
        log.done(ModerationOp.Decide("another-report", rejected, emptyList()))
        assertEquals(LoggedAction.Rejected, log.entries.value.first().action)
        assertEquals(LoggedTarget.Comment, log.entries.value.first().target)
    }

    @Test
    fun anOpWithNothingToSayAddsNothing() = runTest {
        val log = log()
        log.done(ModerationOp.Flags("slug", null, null, null))
        assertTrue(log.entries.value.isEmpty())
        assertNull(secrets.values[ActionLog.KEY])
    }

    @Test
    fun entriesOlderThanThirtyDaysAreDroppedOnWriteAndOnRead() = runTest {
        val log = log()
        log.done(warn)
        clock.at += 29.days + 23.hours
        log.refresh()
        assertEquals(1, log.entries.value.size)
        clock.at += 2.hours
        log.refresh()
        assertTrue(log.entries.value.isEmpty())
        assertEquals(0, ActionLog.decode(secrets.values[ActionLog.KEY]).second.size, "the stored copy is pruned too")
        log.done(warn)
        clock.at += 31.days
        log.done(delete)
        assertEquals(listOf(LoggedAction.Deleted), log.entries.value.map { it.action }, "a write prunes as well")
    }

    @Test
    fun theLogIsBoundedAndTheOldestGoFirst() = runTest {
        val log = log(capacity = 3)
        repeat(5) {
            clock.at += 1.hours
            log.done(ModerationOp.Warn("user$it", "reason"))
        }
        assertEquals(3, log.entries.value.size)
        assertEquals(listOf(clock.now(), clock.now() - 1.hours, clock.now() - 2.hours), log.entries.value.map { it.at })
    }

    @Test
    fun theLogSurvivesARestartAndClearForgetsEverythingAndTheSalt() = runTest {
        val first = log()
        first.done(warn)
        val hash = first.entries.value.single().targetHash
        val second = log()
        second.refresh()
        assertEquals(hash, second.entries.value.single().targetHash, "the salt is kept with the entries")
        second.clear()
        assertTrue(second.entries.value.isEmpty())
        assertNull(secrets.values[ActionLog.KEY])
        second.done(warn)
        assertNotEquals(hash, second.entries.value.single().targetHash, "a cleared log starts with a new salt")
        val third = log()
        third.clear()
        third.refresh()
        assertTrue(third.entries.value.isEmpty(), "a clear before the first read is not undone by the stored value")
    }

    @Test
    fun aDamagedStoredValueReadsAsAnEmptyLogAndLeavesTheGoodLinesAlone() = runTest {
        secrets.values[ActionLog.KEY] = "garbage"
        val log = log()
        log.refresh()
        assertTrue(log.entries.value.isEmpty())
        val ms = clock.now().toEpochMilliseconds()
        secrets.values[ActionLog.KEY] = "v1\nabcdef0123\n$ms|warning|user|0a1b2c3d|done\nnot a line\n$ms|nonsense|user|0a1b2c3d|done\n$ms|deleted|post|SomeUser1|done"
        val other = log()
        other.refresh()
        assertEquals(listOf(LoggedAction.Warning), other.entries.value.map { it.action }, "only the well-formed line with a hash survives")
    }

    @Test
    fun aStoreThatCannotWriteLeavesTheLogInMemory() = runTest {
        val broken = object : SecretStore {
            override suspend fun read(key: String): String? = null
            override suspend fun write(key: String, value: String) = Unit
            override suspend fun remove(key: String) = Unit
        }
        val log = log(store = broken)
        log.done(warn)
        assertEquals(1, log.entries.value.size)
    }



    private class FakeWrites(var answer: ApiResult<Unit> = ApiResult.Ok(Unit)) : ModerationWrites {
        override val available: Boolean = true
        override suspend fun decide(reportUuid: String, decision: ReportDecision) = answer
        override suspend fun deleteContent(target: DecisionTarget, identifier: String, postSlug: String?, reason: DeleteReason, textForAuthor: String?) = answer
        override suspend fun restorePost(slug: String) = answer
        override suspend fun setPostFlags(slug: String, nsfw: Boolean?, community: String?, moderatorNote: String?) = answer
        override suspend fun warnUser(username: String, reason: String) = answer
    }

    @Test
    fun theFlowRecordsAfterTheServerAcceptedAndNeverBefore() = runTest {
        val log = log()
        val writes = FakeWrites()
        val flow = ModerationFlow(backgroundScope, writes, { ModeratorLevel.Moderator }, enabled = true, log = log)
        flow.request(delete)
        runCurrent()
        assertTrue(log.entries.value.isEmpty(), "a request alone records nothing")
        flow.confirm()
        runCurrent()
        assertTrue(log.entries.value.isEmpty(), "the first tap only arms")
        flow.confirm()
        runCurrent()
        assertEquals(ModerationFlowState.Done, flow.state.value)
        assertEquals(listOf(LoggedAction.Deleted), log.entries.value.map { it.action })
    }

    @Test
    fun aCancelAFailureARefusalAndAnUnavailableWriteRecordNothing() = runTest {
        val log = log()
        val writes = FakeWrites(ApiResult.Err(ApiError.Forbidden))
        val flow = ModerationFlow(backgroundScope, writes, { ModeratorLevel.Moderator }, enabled = true, log = log)
        flow.request(warn)
        flow.cancel()
        flow.request(warn)
        flow.confirm()
        runCurrent()
        assertEquals(ModerationFlowState.Failed(FailureOutcome.Forbidden), flow.state.value)
        flow.acknowledge()
        writes.answer = ApiResult.Err(ApiError.Network(RuntimeException("x")))
        flow.request(warn)
        flow.confirm()
        runCurrent()
        flow.acknowledge()
        val junior = ModerationFlow(backgroundScope, FakeWrites(), { ModeratorLevel.Moderator1 }, enabled = true, log = log)
        junior.request(warn)
        val off = ModerationFlow(backgroundScope, FakeWrites(), { ModeratorLevel.Admin }, enabled = false, log = log)
        off.request(warn)
        runCurrent()
        assertTrue(log.entries.value.isEmpty())
    }

    private fun decide(vararg actions: ModerationAction, target: DecisionTarget = DecisionTarget.Post): ModerationOp.Decide {
        val draft = ReportDecisionDraft(
            DecisionType.Resolved, linkedSetOf(*actions), warning = "a warning", deleteReason = DeleteReason.Spam, ban = BanDraft(BanDuration.Days7, "reason"),
        )
        return ModerationOp.Decide("report-uuid", checkNotNull(ReportDecision.createOrNull(draft, target, ModeratorLevel.Admin)), emptyList())
    }

    @Test
    fun aDecisionNeedsTheLevelItsActionsNeed() {
        assertEquals(ModeratorLevel.Moderator1, decide(ModerationAction.Deleted, ModerationAction.Ban).minLevel)
        assertEquals(ModeratorLevel.Admin, decide(ModerationAction.Warning).minLevel)
        assertEquals(ModeratorLevel.Admin, decide(ModerationAction.Deleted, ModerationAction.Warning).minLevel)
        assertEquals(ModeratorLevel.Moderator, decide(ModerationAction.ProfileCleared, target = DecisionTarget.User).minLevel)
        assertEquals(ModeratorLevel.Moderator, decide(ModerationAction.AccountLocked, target = DecisionTarget.User).minLevel)
    }

    @Test
    fun aDowngradeBetweenRequestAndConfirmSendsNothingForADecisionAboveTheNewLevel() = runTest {
        val log = log()
        val writes = FakeWrites()
        var sent = 0
        val counting = object : ModerationWrites by writes {
            override suspend fun decide(reportUuid: String, decision: ReportDecision): ApiResult<Unit> {
                sent++
                return ApiResult.Ok(Unit)
            }
        }
        var level = ModeratorLevel.Admin
        val flow = ModerationFlow(backgroundScope, counting, { level }, enabled = true, log = log)
        flow.request(decide(ModerationAction.Warning))
        level = ModeratorLevel.Moderator1
        flow.confirm()
        runCurrent()
        assertEquals(ModerationFlowState.Failed(FailureOutcome.NotAllowed), flow.state.value)
        assertEquals(0, sent)
        assertTrue(log.entries.value.isEmpty())
        flow.acknowledge()
        flow.request(decide(ModerationAction.Deleted))
        flow.confirm()
        flow.confirm()
        runCurrent()
        assertEquals(1, sent, "what the lower level may still do goes through")
    }

    @Test
    fun oneSubmitIsOneRecordHoweverManyTaps() = runTest {
        val log = log()
        val flow = ModerationFlow(backgroundScope, FakeWrites(), { ModeratorLevel.Moderator }, enabled = true, log = log)
        flow.request(warn)
        repeat(4) { flow.confirm() }
        runCurrent()
        assertEquals(1, log.entries.value.size)
    }

    @Test
    fun aLogThatFailsNeverChangesTheResult() = runTest {
        val failing = object : ActionLogSink {
            override fun epoch(): Long = 0L
            override suspend fun done(op: ModerationOp, stamp: Long) = error("boom")
        }
        val flow = ModerationFlow(backgroundScope, FakeWrites(), { ModeratorLevel.Moderator }, enabled = true, log = failing)
        flow.request(warn)
        flow.confirm()
        runCurrent()
        assertEquals(ModerationFlowState.Done, flow.state.value)
    }

    @Test
    fun aWriteThatFinishesAfterTheLogWasEmptiedIsNotRecorded() = runTest {
        val log = log()
        val gate = CompletableDeferred<Unit>()
        val slow = object : ModerationWrites by FakeWrites() {
            override suspend fun warnUser(username: String, reason: String): ApiResult<Unit> {
                gate.await()
                return ApiResult.Ok(Unit)
            }
        }
        val flow = ModerationFlow(backgroundScope, slow, { ModeratorLevel.Moderator }, enabled = true, log = log)
        flow.request(warn)
        flow.confirm()
        runCurrent()
        assertTrue(flow.state.value is ModerationFlowState.Submitting)
        log.clear()
        gate.complete(Unit)
        runCurrent()
        assertEquals(ModerationFlowState.Done, flow.state.value, "the write itself still ended as it did")
        assertTrue(log.entries.value.isEmpty(), "another session's entry never lands in the emptied log")
        assertNull(secrets.values[ActionLog.KEY])
        flow.acknowledge()
        flow.request(warn)
        flow.confirm()
        runCurrent()
        assertEquals(1, log.entries.value.size, "a write sent after the clear is recorded as usual")
    }

    @Test
    fun aReadThatIsCancelledLeavesTheLogUnopenedAndTheStoredEntriesSafe() = runTest {
        val first = log()
        first.done(warn)
        val stored = secrets.values.getValue(ActionLog.KEY)
        val hangs = CompletableDeferred<Unit>()
        var hang = true
        val slowStore = object : SecretStore {
            override suspend fun read(key: String): String? {
                if (hang) hangs.await()
                return secrets.read(key)
            }
            override suspend fun write(key: String, value: String) = secrets.write(key, value)
            override suspend fun remove(key: String) = secrets.remove(key)
        }
        val second = log(store = slowStore)
        val reading = launch { second.refresh() }
        runCurrent()
        reading.cancelAndJoin()
        hang = false
        second.done(ModerationOp.Warn("someone-else", "reason"))
        val kept = ActionLog.decode(secrets.values.getValue(ActionLog.KEY))
        assertEquals(2, kept.second.size, "the earlier entry was read, not overwritten")
        assertEquals(ActionLog.decode(stored).first, kept.first, "and the stored salt is still the one in use")
        assertEquals(shortHash(kept.first, "someone-else"), second.entries.value.first().targetHash)
    }
}
