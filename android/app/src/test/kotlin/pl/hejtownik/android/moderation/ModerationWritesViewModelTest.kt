package pl.hejtownik.android.moderation

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.profile.toViewerAccount
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Embedded
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.model.Account
import pl.hejtownik.core.model.Report
import pl.hejtownik.core.model.ReportStatus
import pl.hejtownik.core.moderation.DecisionTarget
import pl.hejtownik.core.moderation.DecisionType
import pl.hejtownik.core.moderation.DeleteReason
import pl.hejtownik.core.moderation.FailureOutcome
import pl.hejtownik.core.moderation.ModerationAction
import pl.hejtownik.core.moderation.ModerationFlowState
import pl.hejtownik.core.moderation.ModerationWrites
import pl.hejtownik.core.moderation.ReportDecision
import pl.hejtownik.core.repo.ModerationRepository
import pl.hejtownik.core.repo.ReportFilter
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ModerationWritesViewModelTest {
    private class FakeWrites(var answer: ApiResult<Unit> = ApiResult.Ok(Unit)) : ModerationWrites {
        val calls = mutableListOf<String>()
        override val available: Boolean get() = true
        override suspend fun decide(reportUuid: String, decision: ReportDecision): ApiResult<Unit> = answer.also { calls += "decide:$reportUuid" }
        override suspend fun deleteContent(target: DecisionTarget, identifier: String, postSlug: String?, reason: DeleteReason, textForAuthor: String?): ApiResult<Unit> =
            answer.also { calls += "delete:$target:$identifier:$postSlug" }
        override suspend fun restorePost(slug: String): ApiResult<Unit> = answer.also { calls += "restore:$slug" }
        override suspend fun setPostFlags(slug: String, nsfw: Boolean?, community: String?, moderatorNote: String?): ApiResult<Unit> =
            answer.also { calls += "flags:$slug:$nsfw:$community:$moderatorNote" }
        override suspend fun warnUser(username: String, reason: String): ApiResult<Unit> = answer.also { calls += "warn:$username" }
    }

    private class FakeModeration(val reports: List<Report>) : ModerationRepository {
        override suspend fun reports(filter: ReportFilter, page: Int): ApiResult<Page<Report>> =
            ApiResult.Ok(Page(page = page, limit = 50, pages = 1, total = reports.size, embedded = Embedded(reports)))

        override suspend fun report(uuid: String): ApiResult<Report> = ApiResult.Err(ApiError.NotFound)
    }

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun viewer(vararg roles: String) = ViewerStore().also { it.setAccount(Account(username = "mod", roles = roles.toList()).toViewerAccount()) }

    private fun pending(uuid: String, type: String = "post", id: String = "a") = Report(uuid = uuid, reason = "spam-flood", type = type, identifier = id, status = "pending")

    private fun postTarget(deleted: Boolean = false) = ModerationTarget(DecisionTarget.Post, "slug", "slug", "autor", deleted)
    private fun commentTarget() = ModerationTarget(DecisionTarget.Comment, "c-1", "slug", "autor", false)

    @Test
    fun noMenuForANormalUserOrWithTheSwitchOff() {
        val writes = FakeWrites()
        assertFalse(ContentModerationViewModel(viewer("ROLE_USER"), writes, writesEnabled = true).offered(postTarget()))
        assertFalse(ContentModerationViewModel(viewer("ROLE_MODERATOR"), writes, writesEnabled = false).offered(postTarget()))
        assertTrue(ContentModerationViewModel(viewer("ROLE_MODERATOR_1"), writes, writesEnabled = true).offered(postTarget()))
    }

    @Test
    fun theMenuFollowsTheRole() {
        val junior = ContentModerationViewModel(viewer("ROLE_MODERATOR_1"), FakeWrites(), true)
        junior.open(postTarget())
        val juniorMenu = (junior.step.value as ContentModerationStep.Menu).actions
        assertTrue(ContentModerationChoice.Delete in juniorMenu && ContentModerationChoice.ChangeCommunity in juniorMenu)
        assertFalse(ContentModerationChoice.Warn in juniorMenu || ContentModerationChoice.Restore in juniorMenu)
        val senior = ContentModerationViewModel(viewer("ROLE_MODERATOR"), FakeWrites(), true)
        senior.open(postTarget(deleted = true))
        assertEquals(listOf(ContentModerationChoice.Restore), (senior.step.value as ContentModerationStep.Menu).actions)
        val onComment = ContentModerationViewModel(viewer("ROLE_MODERATOR"), FakeWrites(), true)
        onComment.open(commentTarget())
        assertEquals(setOf(ContentModerationChoice.Delete, ContentModerationChoice.Warn), (onComment.step.value as ContentModerationStep.Menu).actions.toSet())
    }

    @Test
    fun deleteNeedsAReasonThenAConfirmationWithASecondTap() = runTest(dispatcher) {
        val writes = FakeWrites()
        val vm = ContentModerationViewModel(viewer("ROLE_MODERATOR_1"), writes, true)
        vm.open(commentTarget())
        vm.choose(ContentModerationChoice.Delete)
        vm.submitInput()
        assertTrue((vm.step.value as ContentModerationStep.Input).invalid)
        assertEquals(ModerationFlowState.Idle, vm.flowState.value)
        vm.edit(reason = DeleteReason.Spam)
        vm.submitInput()
        val confirming = vm.flowState.value as ModerationFlowState.Confirming
        assertFalse(confirming.armed)
        vm.confirm()
        advanceUntilIdle()
        assertTrue(writes.calls.isEmpty(), "the first tap only arms the second")
        vm.confirm()
        vm.confirm()
        advanceUntilIdle()
        assertEquals(listOf("delete:Comment:c-1:slug"), writes.calls)
        assertEquals(ModerationFlowState.Done, vm.flowState.value)
        assertTrue(vm.acknowledge())
        assertNull(vm.step.value)
    }

    @Test
    fun warnNeedsThreeCharactersAndTheSeniorRole() = runTest(dispatcher) {
        val writes = FakeWrites()
        val vm = ContentModerationViewModel(viewer("ROLE_MODERATOR"), writes, true)
        vm.open(postTarget())
        vm.choose(ContentModerationChoice.Warn)
        vm.edit(text = "ab")
        vm.submitInput()
        assertTrue((vm.step.value as ContentModerationStep.Input).invalid)
        vm.edit(text = "abc")
        vm.submitInput()
        vm.confirm()
        advanceUntilIdle()
        assertEquals(listOf("warn:autor"), writes.calls)
    }

    @Test
    fun restoreAndNsfwGoThroughTheConfirmationToo() = runTest(dispatcher) {
        val writes = FakeWrites()
        val vm = ContentModerationViewModel(viewer("ROLE_MODERATOR"), writes, true)
        vm.open(postTarget(deleted = true))
        vm.choose(ContentModerationChoice.Restore)
        assertTrue(vm.flowState.value is ModerationFlowState.Confirming)
        advanceUntilIdle()
        assertTrue(writes.calls.isEmpty(), "nothing is sent before the confirming tap")
        vm.cancelConfirmation()
        assertEquals(ModerationFlowState.Idle, vm.flowState.value)
        vm.open(postTarget())
        vm.choose(ContentModerationChoice.MarkNsfw)
        vm.confirm()
        advanceUntilIdle()
        assertEquals(listOf("flags:slug:true:null:null"), writes.calls)
    }

    @Test
    fun aForbiddenAnswerIsNothingDoneAndNeverRevokesTheRole() = runTest(dispatcher) {
        val store = viewer("ROLE_MODERATOR")
        val writes = FakeWrites(ApiResult.Err(ApiError.Forbidden))
        val vm = ContentModerationViewModel(store, writes, true)
        vm.open(postTarget())
        vm.choose(ContentModerationChoice.Warn)
        vm.edit(text = "uwaga")
        vm.submitInput()
        vm.confirm()
        advanceUntilIdle()
        assertEquals(ModerationFlowState.Failed(FailureOutcome.Forbidden), vm.flowState.value)
        assertTrue(store.moderatorLevel.value.isModerator, "a refused write must not hide the moderator features or end the session")
        assertFalse(vm.acknowledge())
    }

    private suspend fun groupVm(level: String, writes: FakeWrites, enabled: Boolean = true, reports: List<Report> = listOf(pending("r1"), pending("r2"))): ReportGroupViewModel {
        val vm = ReportGroupViewModel("post", "a", FakeModeration(reports), viewer(level), writes, enabled)
        dispatcher.scheduler.advanceUntilIdle()
        return vm
    }

    @Test
    fun decideIsOfferedOnlyToAModeratorWithPendingReportsAndTheSwitch() = runTest(dispatcher) {
        assertTrue(groupVm("ROLE_MODERATOR_1", FakeWrites()).let { it.canDecide(it.state.value) })
        assertFalse(groupVm("ROLE_USER", FakeWrites()).let { it.canDecide(it.state.value) })
        assertFalse(groupVm("ROLE_MODERATOR_1", FakeWrites(), enabled = false).let { it.canDecide(it.state.value) })
        val decided = listOf(Report(uuid = "x", type = "post", identifier = "a", status = "resolved"))
        assertFalse(groupVm("ROLE_MODERATOR_1", FakeWrites(), reports = decided).let { it.canDecide(it.state.value) })
    }

    @Test
    fun anInvalidFormShowsProblemsAndSendsNothing() = runTest(dispatcher) {
        val writes = FakeWrites()
        val vm = groupVm("ROLE_MODERATOR_1", writes)
        vm.openForm()
        vm.editForm { it.copy(actions = setOf(ModerationAction.Deleted)) }
        vm.submitForm()
        assertTrue(vm.state.value.problems.isNotEmpty())
        assertEquals(ModerationFlowState.Idle, vm.flowState.value)
        assertTrue(writes.calls.isEmpty())
    }

    @Test
    fun aValidDecisionNeedsTheConfirmationAndSettlesOnlyAfterIt() = runTest(dispatcher) {
        val writes = FakeWrites()
        val vm = groupVm("ROLE_MODERATOR_1", writes)
        vm.openForm()
        vm.editForm { it.copy(type = DecisionType.Resolved, actions = setOf(ModerationAction.Deleted), deleteReason = DeleteReason.Spam) }
        vm.submitForm()
        val confirming = vm.flowState.value as ModerationFlowState.Confirming
        assertFalse(confirming.armed, "deleting needs a deliberate second tap")
        vm.confirm()
        advanceUntilIdle()
        assertTrue(writes.calls.isEmpty())
        vm.confirm()
        vm.confirm()
        advanceUntilIdle()
        assertEquals(listOf("decide:r1"), writes.calls)
        vm.acknowledge()
        advanceUntilIdle()
        assertNull(vm.state.value.form)
    }

    @Test
    fun aRejectionKeepsOnlyObserveAndAFailureKeepsTheFormOpen() = runTest(dispatcher) {
        val writes = FakeWrites(ApiResult.Err(ApiError.Server(500)))
        val vm = groupVm("ROLE_MODERATOR_1", writes)
        vm.openForm()
        vm.editForm { it.copy(type = DecisionType.Rejected, actions = setOf(ModerationAction.Deleted, ModerationAction.AccountObserved), deleteReason = DeleteReason.Spam) }
        vm.submitForm()
        vm.confirm()
        advanceUntilIdle()
        assertEquals(ModerationFlowState.Failed(FailureOutcome.Other), vm.flowState.value)
        vm.acknowledge()
        assertTrue(vm.state.value.form != null, "nothing was done: the form stays for a second look")
    }
}
