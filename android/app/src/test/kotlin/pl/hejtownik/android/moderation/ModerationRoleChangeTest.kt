package pl.hejtownik.android.moderation

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.profile.toViewerAccount
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.model.Account
import pl.hejtownik.core.api.Embedded
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.model.Report
import pl.hejtownik.core.repo.ModerationRepository
import pl.hejtownik.core.repo.ReportFilter
import pl.hejtownik.core.moderation.ActionLogSink
import pl.hejtownik.core.moderation.DecisionTarget
import pl.hejtownik.core.moderation.DeleteReason
import pl.hejtownik.core.moderation.ModerationAction
import pl.hejtownik.core.moderation.ModerationFlowState
import pl.hejtownik.core.moderation.ModerationOp
import pl.hejtownik.core.moderation.ModerationWrites
import pl.hejtownik.core.moderation.ReportDecision
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ModerationRoleChangeTest {
    private class FakeWrites(var answer: ApiResult<Unit> = ApiResult.Ok(Unit)) : ModerationWrites {
        override val available: Boolean get() = true
        var decides = 0
        override suspend fun decide(reportUuid: String, decision: ReportDecision): ApiResult<Unit> {
            decides++
            return answer
        }
        override suspend fun deleteContent(target: DecisionTarget, identifier: String, postSlug: String?, reason: DeleteReason, textForAuthor: String?) = answer
        override suspend fun restorePost(slug: String) = answer
        override suspend fun setPostFlags(slug: String, nsfw: Boolean?, community: String?, moderatorNote: String?) = answer
        override suspend fun warnUser(username: String, reason: String) = answer
    }

    private class RecordingSink : ActionLogSink {
        val ops = mutableListOf<ModerationOp>()
        override fun epoch(): Long = 0L
        override suspend fun done(op: ModerationOp, stamp: Long) {
            ops += op
        }
    }

    private val dispatcher = StandardTestDispatcher()
    private val messages = SnackbarController()
    private val sink = RecordingSink()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun viewerOf(role: String) = ViewerStore().also { it.setAccount(Account(username = "mod", roles = listOf(role)).toViewerAccount()) }
    private fun become(viewer: ViewerStore, role: String) = viewer.setAccount(Account(username = "mod", roles = listOf(role)).toViewerAccount())
    private fun model(viewer: ViewerStore, writes: ModerationWrites = FakeWrites()) =
        ContentModerationViewModel(viewer, writes, writesEnabled = true, log = sink, messages = messages)

    private val post = ModerationTarget(DecisionTarget.Post, "slug", "slug", "autor", false)
    private val deletedPost = ModerationTarget(DecisionTarget.Post, "slug", "slug", "autor", true)

    @Test
    fun aMenuThatShrinksShowsWhatIsLeftAndSaysNothing() = runTest(dispatcher) {
        val viewer = viewerOf("ROLE_MODERATOR")
        val vm = model(viewer)
        advanceUntilIdle()
        vm.open(post)
        val before = (vm.step.value as ContentModerationStep.Menu).actions
        assertTrue(ContentModerationChoice.Warn in before)
        become(viewer, "ROLE_MODERATOR_1")
        advanceUntilIdle()
        val after = (vm.step.value as ContentModerationStep.Menu).actions
        assertTrue(ContentModerationChoice.Warn !in after && ContentModerationChoice.Delete in after)
        assertNull(messages.current.value)
    }

    @Test
    fun anInputWhoseActionIsGoneClosesWithTheMessage() = runTest(dispatcher) {
        val viewer = viewerOf("ROLE_MODERATOR")
        val vm = model(viewer)
        advanceUntilIdle()
        vm.open(post)
        vm.choose(ContentModerationChoice.Warn)
        assertIs<ContentModerationStep.Input>(vm.step.value)
        become(viewer, "ROLE_MODERATOR_1")
        advanceUntilIdle()
        assertNull(vm.step.value)
        assertEquals(SnackbarText.ActionNoLongerAvailable, messages.current.value?.text)
    }

    @Test
    fun anInputThatIsStillAllowedStaysOpen() = runTest(dispatcher) {
        val viewer = viewerOf("ROLE_ADMIN")
        val vm = model(viewer)
        advanceUntilIdle()
        vm.open(post)
        vm.choose(ContentModerationChoice.Note)
        become(viewer, "ROLE_MODERATOR_1")
        advanceUntilIdle()
        assertIs<ContentModerationStep.Input>(vm.step.value)
        assertNull(messages.current.value)
    }

    @Test
    fun aConfirmationOfAnActionTheNewLevelCannotDoIsCancelledAndNothingIsSent() = runTest(dispatcher) {
        val viewer = viewerOf("ROLE_MODERATOR")
        val vm = model(viewer)
        advanceUntilIdle()
        vm.open(deletedPost)
        vm.choose(ContentModerationChoice.Restore)
        assertIs<ModerationFlowState.Confirming>(vm.flowState.value)
        become(viewer, "ROLE_MODERATOR_1")
        advanceUntilIdle()
        assertEquals(ModerationFlowState.Idle, vm.flowState.value)
        assertNull(vm.step.value)
        assertEquals(SnackbarText.ActionNoLongerAvailable, messages.current.value?.text)
        vm.confirm()
        advanceUntilIdle()
        assertTrue(sink.ops.isEmpty())
    }

    @Test
    fun aRaisedLevelChangesNothingOnAnOpenSheet() = runTest(dispatcher) {
        val viewer = viewerOf("ROLE_MODERATOR_1")
        val vm = model(viewer)
        advanceUntilIdle()
        vm.open(post)
        val before = (vm.step.value as ContentModerationStep.Menu).actions
        become(viewer, "ROLE_ADMIN")
        advanceUntilIdle()
        assertEquals(before, (vm.step.value as ContentModerationStep.Menu).actions)
        assertNull(messages.current.value)
    }

    @Test
    fun aVanishedRoleClosesTheSheetQuietly() = runTest(dispatcher) {
        val viewer = viewerOf("ROLE_MODERATOR")
        val vm = model(viewer)
        advanceUntilIdle()
        vm.open(post)
        viewer.revokeModerator()
        advanceUntilIdle()
        assertNull(vm.step.value)
        assertNull(messages.current.value, "the role-lost message belongs to the panel, not to this sheet")
    }

    @Test
    fun anAcceptedWriteIsRecordedOnceAndARefusedOneNeverIs() = runTest(dispatcher) {
        val writes = FakeWrites()
        val vm = model(viewerOf("ROLE_MODERATOR"), writes)
        advanceUntilIdle()
        vm.open(deletedPost)
        vm.choose(ContentModerationChoice.Restore)
        writes.answer = ApiResult.Err(ApiError.Forbidden)
        vm.confirm()
        advanceUntilIdle()
        assertTrue(sink.ops.isEmpty(), "a 403 records nothing")
        vm.acknowledge()
        vm.open(deletedPost)
        vm.choose(ContentModerationChoice.Restore)
        writes.answer = ApiResult.Ok(Unit)
        vm.confirm()
        vm.confirm()
        advanceUntilIdle()
        assertEquals(listOf<ModerationOp>(ModerationOp.Restore("slug")), sink.ops)
    }

    private class FakeModeration(private val reports: List<Report>) : ModerationRepository {
        override suspend fun reports(filter: ReportFilter, page: Int): ApiResult<Page<Report>> =
            ApiResult.Ok(Page(page = page, limit = 50, pages = 1, total = reports.size, embedded = Embedded(reports)))

        override suspend fun report(uuid: String): ApiResult<Report> = ApiResult.Err(ApiError.NotFound)
    }

    private suspend fun TestScope.groupModel(viewer: ViewerStore, writes: ModerationWrites): ReportGroupViewModel {
        val reports = listOf(Report(uuid = "r1", reason = "spam-flood", type = "post", identifier = "a", status = "pending"))
        val vm = ReportGroupViewModel("post", "a", FakeModeration(reports), viewer, writes, true, sink, messages)
        advanceUntilIdle()
        return vm
    }

    private fun ReportGroupViewModel.fillWarning() {
        openForm()
        editForm { it.copy(actions = setOf(ModerationAction.Warning), warning = "A warning text") }
        submitForm()
    }

    @Test
    fun aDecisionConfirmationAboveTheNewLevelIsCancelledAndNothingIsSent() = runTest(dispatcher) {
        val writes = FakeWrites()
        val viewer = viewerOf("ROLE_ADMIN")
        val vm = groupModel(viewer, writes)
        vm.fillWarning()
        assertIs<ModerationFlowState.Confirming>(vm.flowState.value)
        become(viewer, "ROLE_MODERATOR_1")
        advanceUntilIdle()
        assertEquals(ModerationFlowState.Idle, vm.flowState.value)
        assertNull(vm.state.value.form)
        assertEquals(SnackbarText.ActionNoLongerAvailable, messages.current.value?.text)
        vm.confirm()
        advanceUntilIdle()
        assertTrue(sink.ops.isEmpty())
        assertEquals(0, writes.decides)
    }

    @Test
    fun aDecisionFormWithAnActionTheNewLevelLacksClosesWithTheMessage() = runTest(dispatcher) {
        val viewer = viewerOf("ROLE_ADMIN")
        val vm = groupModel(viewer, FakeWrites())
        vm.openForm()
        vm.editForm { it.copy(actions = setOf(ModerationAction.Warning)) }
        become(viewer, "ROLE_MODERATOR_1")
        advanceUntilIdle()
        assertNull(vm.state.value.form)
        assertEquals(SnackbarText.ActionNoLongerAvailable, messages.current.value?.text)
    }

    @Test
    fun aDecisionFormTheNewLevelStillAllowsStaysOpen() = runTest(dispatcher) {
        val viewer = viewerOf("ROLE_ADMIN")
        val vm = groupModel(viewer, FakeWrites())
        vm.openForm()
        vm.editForm { it.copy(actions = setOf(ModerationAction.Deleted)) }
        become(viewer, "ROLE_MODERATOR_1")
        advanceUntilIdle()
        assertTrue(vm.state.value.form != null)
        assertNull(messages.current.value)
    }

    @Test
    fun aVanishedRoleClosesTheDecisionFormQuietly() = runTest(dispatcher) {
        val viewer = viewerOf("ROLE_MODERATOR")
        val vm = groupModel(viewer, FakeWrites())
        vm.openForm()
        viewer.revokeModerator()
        advanceUntilIdle()
        assertNull(vm.state.value.form)
        assertNull(messages.current.value)
    }
}
