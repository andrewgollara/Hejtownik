package pl.hejtownik.core.moderation

import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.model.ModeratorLevel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ModerationActionsTest {

    private val observe = ReportDecisionDraft(DecisionType.Resolved, setOf(ModerationAction.AccountObserved))

    @Test
    fun actionSetsPerTargetAndRole() {
        assertEquals(emptySet(), allowedActions(DecisionTarget.Post, ModeratorLevel.User))
        val junior = allowedActions(DecisionTarget.Post, ModeratorLevel.Moderator1)
        assertTrue(ModerationAction.Deleted in junior && ModerationAction.CommunityChanged in junior)
        assertFalse(ModerationAction.Warning in junior)
        assertTrue(ModerationAction.Warning in allowedActions(DecisionTarget.Post, ModeratorLevel.Admin))
        assertTrue(ModerationAction.Warning in allowedActions(DecisionTarget.Comment, ModeratorLevel.Admin))
        assertFalse(ModerationAction.TagsFixed in allowedActions(DecisionTarget.Comment, ModeratorLevel.Admin))
        assertEquals(setOf(ModerationAction.Ban, ModerationAction.AccountObserved), allowedActions(DecisionTarget.User, ModeratorLevel.Moderator1))
        val senior = allowedActions(DecisionTarget.User, ModeratorLevel.Moderator)
        assertTrue(ModerationAction.ProfileCleared in senior && ModerationAction.AccountLocked in senior)
    }

    @Test
    fun validationFollowsTheWebTool() {
        fun problems(d: ReportDecisionDraft, t: DecisionTarget = DecisionTarget.Post, l: ModeratorLevel = ModeratorLevel.Admin) = validateDecision(d, t, l)
        assertTrue(problems(observe).isEmpty())
        assertEquals(listOf(DecisionProblem.ResolvedNeedsAnAction), problems(ReportDecisionDraft(DecisionType.Resolved)))
        assertTrue(problems(ReportDecisionDraft(DecisionType.Rejected)).isEmpty())
        assertEquals(
            listOf(DecisionProblem.RejectionMayOnlyObserve),
            problems(ReportDecisionDraft(DecisionType.Rejected, setOf(ModerationAction.Deleted))),
        )
        val del = ReportDecisionDraft(DecisionType.Resolved, setOf(ModerationAction.Deleted))
        assertEquals(listOf(DecisionProblem.DeleteNeedsReason), problems(del))
        assertTrue(problems(del.copy(deleteReason = DeleteReason.Spam)).isEmpty())
        assertTrue(DecisionProblem.DeleteExcludesPostEdits in problems(del.copy(deleteReason = DeleteReason.Spam, actions = setOf(ModerationAction.Deleted, ModerationAction.Flagged))))
        val tags = ReportDecisionDraft(DecisionType.Resolved, setOf(ModerationAction.TagsFixed), tags = listOf("ok_tag", "x"))
        assertEquals(listOf(DecisionProblem.TagInvalid), problems(tags))
        assertEquals(listOf(DecisionProblem.TagCount), problems(tags.copy(tags = emptyList())))
        assertEquals(listOf(DecisionProblem.TagCount), problems(tags.copy(tags = List(11) { "tag$it" })))
        val warn = ReportDecisionDraft(DecisionType.Resolved, setOf(ModerationAction.Warning), warning = "ab")
        assertEquals(listOf(DecisionProblem.WarningLength), problems(warn))
        assertTrue(problems(warn.copy(warning = "abc")).isEmpty())
        assertEquals(listOf(DecisionProblem.WarningLength), problems(warn.copy(warning = "x".repeat(1001))))
        val ban = ReportDecisionDraft(DecisionType.Resolved, setOf(ModerationAction.Ban))
        assertEquals(listOf(DecisionProblem.BanMissing), problems(ban))
        assertEquals(listOf(DecisionProblem.BanReasonLength), problems(ban.copy(ban = BanDraft(BanDuration.Days7, "x"))))
        assertEquals(listOf(DecisionProblem.BanNoteLength), problems(ban.copy(ban = BanDraft(BanDuration.Days7, "reason", "n".repeat(2001)))))
        assertTrue(problems(ban.copy(ban = BanDraft(BanDuration.Days7, "reason"))).isEmpty())
        val note = ReportDecisionDraft(DecisionType.Resolved, setOf(ModerationAction.ModeratorNote), moderatorNote = "")
        assertEquals(listOf(DecisionProblem.NoteLength), problems(note))

        assertEquals(
            listOf(DecisionProblem.NotAllowed(ModerationAction.Warning)),
            problems(warn.copy(warning = "abcd"), l = ModeratorLevel.Moderator1),
        )
        assertEquals(DecisionProblem.NotAllowed(ModerationAction.Deleted), problems(del, DecisionTarget.User).first())
    }

    @Test
    fun effectsListEveryConsequenceInOrder() {
        val draft = ReportDecisionDraft(
            DecisionType.Resolved,
            linkedSetOf(ModerationAction.Deleted, ModerationAction.Ban),
            deleteReason = DeleteReason.Harassment,
            ban = BanDraft(BanDuration.Days7, "reason"),
        )
        val decision = assertNotNull(ReportDecision.createOrNull(draft, DecisionTarget.Comment, ModeratorLevel.Moderator1))
        val effects = decision.effects("someone", reportCount = 3)
        assertEquals(
            listOf(
                Effect.DeletesContent(DecisionTarget.Comment, DeleteReason.Harassment, irreversible = true),
                Effect.BansUser("someone", BanDuration.Days7),
                Effect.ResolvesReports(3, resolved = true),
            ),
            effects,
        )
        assertTrue(decision.needsConfirmation)
        assertTrue(effects.filter { it.irreversible }.size == 2, "a ban and a comment deletion cannot be undone")
        val single = decision.effects("someone", 3).last() as Effect.ResolvesReports
        assertEquals(3, single.count)
        val notAll = ReportDecision.createOrNull(draft.copy(applyToSameResource = false), DecisionTarget.Comment, ModeratorLevel.Moderator1)!!
        assertEquals(1, (notAll.effects("someone", 3).last() as Effect.ResolvesReports).count)
        assertNull(ReportDecision.createOrNull(draft.copy(deleteReason = null), DecisionTarget.Comment, ModeratorLevel.Moderator1))
    }

    @Test
    fun contentActionsPerRole() {
        assertEquals(emptySet(), allowedContentActions(DecisionTarget.Post, ModeratorLevel.User, false))
        assertEquals(
            setOf(ContentAction.Delete, ContentAction.SetNsfw, ContentAction.ChangeCommunity, ContentAction.ModeratorNote),
            allowedContentActions(DecisionTarget.Post, ModeratorLevel.Moderator1, false),
        )
        assertTrue(ContentAction.WarnAuthor in allowedContentActions(DecisionTarget.Post, ModeratorLevel.Moderator, false))
        assertEquals(setOf(ContentAction.RestorePost), allowedContentActions(DecisionTarget.Post, ModeratorLevel.Moderator, true))
        assertEquals(emptySet(), allowedContentActions(DecisionTarget.Post, ModeratorLevel.Moderator1, true), "restore needs ROLE_MODERATOR")
        assertEquals(setOf(ContentAction.Delete), allowedContentActions(DecisionTarget.Comment, ModeratorLevel.Moderator1, false))
    }

    private class FakeWrites(override val available: Boolean = true, var answer: ApiResult<Unit> = ApiResult.Ok(Unit)) : ModerationWrites {
        val calls = mutableListOf<String>()
        override suspend fun decide(reportUuid: String, decision: ReportDecision): ApiResult<Unit> = answer.also { calls += "decide" }
        override suspend fun deleteContent(target: DecisionTarget, identifier: String, postSlug: String?, reason: DeleteReason, textForAuthor: String?): ApiResult<Unit> =
            answer.also { calls += "delete" }
        override suspend fun restorePost(slug: String): ApiResult<Unit> = answer.also { calls += "restore" }
        override suspend fun setPostFlags(slug: String, nsfw: Boolean?, community: String?, moderatorNote: String?): ApiResult<Unit> = answer.also { calls += "flags" }
        override suspend fun warnUser(username: String, reason: String): ApiResult<Unit> = answer.also { calls += "warn" }
    }

    private val delete = ModerationOp.Delete(DecisionTarget.Post, "slug", null, "author", DeleteReason.Spam, "text")

    @Test
    fun nothingIsSentWithoutConfirmationAndDeleteNeedsTwoTaps() = runTest {
        val writes = FakeWrites()
        val flow = ModerationFlow(backgroundScope, writes, { ModeratorLevel.Moderator1 }, enabled = true)
        flow.request(delete)
        assertEquals(ModerationFlowState.Confirming(delete, armed = false), flow.state.value)
        runCurrent()
        assertTrue(writes.calls.isEmpty())
        flow.confirm()
        assertEquals(ModerationFlowState.Confirming(delete, armed = true), flow.state.value, "the first tap only arms")
        runCurrent()
        assertTrue(writes.calls.isEmpty())
        flow.confirm()
        runCurrent()
        assertEquals(listOf("delete"), writes.calls)
        assertEquals(ModerationFlowState.Done, flow.state.value)
    }

    @Test
    fun cancelSendsNothingAndDoubleSubmitIsGuarded() = runTest {
        val writes = FakeWrites()
        val flow = ModerationFlow(backgroundScope, writes, { ModeratorLevel.Moderator }, enabled = true)
        flow.request(delete)
        flow.cancel()
        assertEquals(ModerationFlowState.Idle, flow.state.value)
        flow.request(delete)
        flow.confirm()
        flow.confirm()
        flow.confirm()
        flow.confirm()
        runCurrent()
        assertEquals(listOf("delete"), writes.calls, "one submit however many taps")
        flow.request(delete)
        assertEquals(ModerationFlowState.Done, flow.state.value, "a request during a result is ignored until acknowledged")
        flow.acknowledge()
        assertEquals(ModerationFlowState.Idle, flow.state.value)
    }

    @Test
    fun aReversibleOpNeedsOnlyOneConfirmingTap() = runTest {
        val writes = FakeWrites()
        val flow = ModerationFlow(backgroundScope, writes, { ModeratorLevel.Moderator }, enabled = true)
        flow.request(ModerationOp.Restore("slug"))
        assertEquals(true, (flow.state.value as ModerationFlowState.Confirming).armed)
        flow.confirm()
        runCurrent()
        assertEquals(listOf("restore"), writes.calls)
    }

    @Test
    fun disabledSwitchUnavailableWritesAndRoleNeverReachTheWrites() = runTest {
        val writes = FakeWrites()
        val off = ModerationFlow(backgroundScope, writes, { ModeratorLevel.Admin }, enabled = false)
        off.request(delete)
        assertEquals(ModerationFlowState.Failed(FailureOutcome.Unavailable), off.state.value)
        val unavailable = ModerationFlow(backgroundScope, FakeWrites(available = false), { ModeratorLevel.Admin }, enabled = true)
        unavailable.request(delete)
        assertEquals(ModerationFlowState.Failed(FailureOutcome.Unavailable), unavailable.state.value)
        val user = ModerationFlow(backgroundScope, writes, { ModeratorLevel.User }, enabled = true)
        user.request(delete)
        assertEquals(ModerationFlowState.Failed(FailureOutcome.NotAllowed), user.state.value)
        val junior = ModerationFlow(backgroundScope, writes, { ModeratorLevel.Moderator1 }, enabled = true)
        junior.request(ModerationOp.Restore("s"))
        assertEquals(ModerationFlowState.Failed(FailureOutcome.NotAllowed), junior.state.value)
        runCurrent()
        assertTrue(writes.calls.isEmpty())
    }

    @Test
    fun aRoleThatVanishesWhileTheSheetIsOpenCancelsTheSubmit() = runTest {
        val writes = FakeWrites()
        var level = ModeratorLevel.Moderator1
        val flow = ModerationFlow(backgroundScope, writes, { level }, enabled = true)
        flow.request(delete)
        flow.confirm()
        level = ModeratorLevel.User
        flow.confirm()
        runCurrent()
        assertEquals(ModerationFlowState.Failed(FailureOutcome.NotAllowed), flow.state.value)
        assertTrue(writes.calls.isEmpty())
    }

    @Test
    fun errorsAreShownAsWhatHappened() = runTest {
        suspend fun outcome(error: ApiError): ModerationFlowState {
            val writes = FakeWrites(answer = ApiResult.Err(error))
            val flow = ModerationFlow(backgroundScope, writes, { ModeratorLevel.Moderator }, enabled = true)
            flow.request(ModerationOp.Warn("user", "reason"))
            flow.confirm()
            runCurrent()
            return flow.state.value
        }
        assertEquals(ModerationFlowState.Failed(FailureOutcome.Forbidden), outcome(ApiError.Forbidden))
        assertEquals(ModerationFlowState.Failed(FailureOutcome.Locked), outcome(ApiError.Locked))
        assertEquals(ModerationFlowState.Failed(FailureOutcome.NotFound), outcome(ApiError.NotFound))
        assertEquals(ModerationFlowState.Failed(FailureOutcome.Rejected), outcome(ApiError.Validation("x")))
        assertEquals(ModerationFlowState.Failed(FailureOutcome.Other), outcome(ApiError.Server(500)))
    }

    @Test
    fun theOnlyImplementationSendsNothing() = runTest {
        assertFalse(UnavailableModerationWrites.available)
        assertIs<ApiResult.Err>(UnavailableModerationWrites.restorePost("s"))
        assertIs<ApiResult.Err>(UnavailableModerationWrites.warnUser("u", "reason"))
    }

    @Test
    fun opsNeverPrintTheirTexts() {
        assertFalse(delete.toString().contains("text") && delete.toString().contains("author"))
        assertFalse(ModerationOp.Warn("u", "very secret reason").toString().contains("secret"))
        assertFalse(BanDraft(BanDuration.Days7, "secret reason").toString().contains("secret"))
    }
}
