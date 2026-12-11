package pl.hejtownik.android.newpost

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.community.CommunityPick
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.interact.FakeWriteRepository
import pl.hejtownik.android.interact.InteractionHarness
import pl.hejtownik.android.settings.InMemoryLocalSettings
import pl.hejtownik.android.settings.LocalSettings
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.repo.NewPoll
import pl.hejtownik.core.repo.NewPost
import pl.hejtownik.core.repo.PollProblem
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ComposePostPollTest {
    private val dispatcher = StandardTestDispatcher()
    private val repo = FakeWriteRepository()
    private val hydepark = CommunityPick("hydepark", "Hydepark", listOf("discussion", "link"))

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private suspend fun viewModel(handle: SavedStateHandle = SavedStateHandle()): ComposePostViewModel {
        val session = loggedInSession(dispatcher)
        val harness = InteractionHarness(dispatcher, repo, session)
        return ComposePostViewModel(
            posts = repo,
            sessionManager = session,
            interactions = harness.interactions,
            reader = object : PickedImageReader {
                override suspend fun read(uri: String): ImageReadResult = ImageReadResult.Unreadable
            },
            savedState = handle,
            localSettings = InMemoryLocalSettings(LocalSettings(defaultCommunity = hydepark)),
        )
    }

    private val ComposePostViewModel.current get() = state.value

    @Test
    fun aPollIsAddedWithTwoEmptyAnswersAndTakenAwayAgain() = runTest(dispatcher) {
        val vm = viewModel()
        assertNull(vm.current.poll)
        vm.onPollToggle(true)
        assertEquals(PollDraft("", listOf("", "")), vm.current.poll)
        assertTrue(!vm.current.hasDraft, "an empty poll is nothing to lose")
        vm.onPollToggle(false)
        assertNull(vm.current.poll)
    }

    @Test
    fun aPollWithTextIsPartOfWhatWouldBeLost() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onPollToggle(true)
        vm.onPollChange(PollDraft("Kawa?", listOf("", "")))
        assertTrue(vm.current.hasDraft)
    }

    @Test
    fun theWholePollGoesOutWithTheDiscussion() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onTextChange("Pytanie do Was")
        vm.onPollToggle(true)
        vm.onPollChange(PollDraft(" Kawa czy herbata? ", listOf("Kawa", "Herbata", "Woda")))
        vm.publish {}
        advanceUntilIdle()
        assertEquals(
            listOf<NewPost>(NewPost.Discussion("hydepark", "Pytanie do Was", poll = NewPoll(" Kawa czy herbata? ", listOf("Kawa", "Herbata", "Woda")))),
            repo.postCalls,
        )
    }

    @Test
    fun anIncompletePollSendsNothingAndSaysWhatIsMissing() = runTest(dispatcher) {
        val cases = mapOf(
            PollDraft("", listOf("a", "b")) to PollProblem.QuestionEmpty,
            PollDraft("q", listOf("a", "")) to PollProblem.OptionEmpty,
            PollDraft("q", listOf("a", "A")) to PollProblem.OptionsRepeat,
        )
        for ((draft, problem) in cases) {
            val vm = viewModel()
            vm.onTextChange("x")
            vm.onPollToggle(true)
            vm.onPollChange(draft)
            vm.publish {}
            advanceUntilIdle()
            assertEquals(mapOf(ComposeField.Poll to FieldProblem.PollInvalid(problem)), vm.current.fieldProblems, "$draft")
            assertEquals(Phase.Editing, vm.current.phase)
        }
        assertEquals(emptyList(), repo.postCalls)
    }

    @Test
    fun theProblemGoesAwayWhenThePollIsChanged() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onTextChange("x")
        vm.onPollToggle(true)
        vm.publish {}
        advanceUntilIdle()
        assertTrue(ComposeField.Poll in vm.current.fieldProblems)
        vm.onPollChange(PollDraft("q", listOf("a", "b")))
        assertTrue(ComposeField.Poll !in vm.current.fieldProblems)
    }

    @Test
    fun atMostTenAnswersAreKept() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onPollToggle(true)
        vm.onPollChange(PollDraft("q", List(14) { "o$it" }))
        assertEquals(10, vm.current.poll?.options?.size)
    }

    @Test
    fun aLinkPostNeverCarriesThePoll() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onPollToggle(true)
        vm.onPollChange(PollDraft("q", listOf("a", "b")))
        vm.onKindChange(PostKind.Link)
        assertTrue(!vm.current.offersPoll, "a link post has no poll section (and NewPost.Link has no poll to send)")
        vm.onKindChange(PostKind.Discussion)
        assertEquals(PollDraft("q", listOf("a", "b")), vm.current.poll, "switching back brings the poll back")
    }

    @Test
    fun thePollSurvivesProcessDeathAndIsGoneAfterASuccess() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val first = viewModel(handle)
        first.onTextChange("x")
        first.onPollToggle(true)
        first.onPollChange(PollDraft("q", listOf("a", "b", "c")))
        val again = viewModel(handle)
        assertEquals(PollDraft("q", listOf("a", "b", "c")), again.current.poll)
        again.publish {}
        advanceUntilIdle()
        assertNull(viewModel(handle).current.poll)
    }

    @Test
    fun theServersRefusalOfThePollIsShownNextToIt() = runTest(dispatcher) {
        val vm = viewModel()
        vm.onTextChange("x")
        vm.onPollToggle(true)
        vm.onPollChange(PollDraft("q", listOf("a", "b")))
        repo.results["createPost"] = ApiResult.Err(ApiError.Validation("Validation Failed", mapOf("poll.options" to listOf("Za mało"))))
        vm.publish {}
        advanceUntilIdle()
        assertEquals(FieldProblem.Server("Za mało"), vm.current.fieldProblems[ComposeField.Poll])
    }
}
