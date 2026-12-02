package pl.hejtownik.android.newpost

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.community.CommunityPick
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.interact.FailureReason
import pl.hejtownik.android.interact.FakeWriteRepository
import pl.hejtownik.android.interact.InteractionHarness
import pl.hejtownik.android.settings.InMemoryLocalSettings
import pl.hejtownik.android.settings.LocalSettings
import pl.hejtownik.android.settings.LocalSettingsStore
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.model.UploadedImage
import pl.hejtownik.core.repo.NewPost
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ComposePostCommunityTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val repo = FakeWriteRepository()
    private var loginRequests = 0
    private val requireLogin: () -> Unit = { loginRequests++ }

    private val hydepark = CommunityPick("hydepark", "Hydepark", listOf("discussion", "link", "article"))
    private val okazje = CommunityPick("okazje", "Okazje", listOf("discussion"))

    private class Fixture(val viewModel: ComposePostViewModel, val settings: LocalSettingsStore)

    private class NoPictures : PickedImageReader {
        override suspend fun read(uri: String): ImageReadResult = ImageReadResult.Ok(PickedImage(bytes = ByteArray(3), filename = "p.jpg", mime = "image/jpeg"))
    }

    private fun fixture(
        session: SessionManager,
        handle: SavedStateHandle = SavedStateHandle(),
        settings: LocalSettingsStore = InMemoryLocalSettings(LocalSettings(defaultCommunity = hydepark)),
    ): Fixture {
        val harness = InteractionHarness(dispatcher, repo, session)
        val viewModel = ComposePostViewModel(
            posts = repo,
            sessionManager = session,
            interactions = harness.interactions,
            reader = NoPictures(),
            savedState = handle,
            localSettings = settings,
        )
        return Fixture(viewModel, settings)
    }

    private val ComposePostViewModel.current get() = state.value

    @Test
    fun theDefaultCommunityIsPreselected() = runTest(dispatcher) {
        assertEquals(hydepark, fixture(loggedInSession(dispatcher)).viewModel.current.community)
    }

    @Test
    fun withoutADefaultTheLastUsedCommunityIsPreselected() = runTest(dispatcher) {
        val settings = InMemoryLocalSettings(LocalSettings(recentCommunities = listOf(okazje, hydepark)))
        assertEquals(okazje, fixture(loggedInSession(dispatcher), settings = settings).viewModel.current.community)
    }

    @Test
    fun theDefaultWinsOverTheLastUsed() = runTest(dispatcher) {
        val settings = InMemoryLocalSettings(LocalSettings(defaultCommunity = hydepark, recentCommunities = listOf(okazje)))
        assertEquals(hydepark, fixture(loggedInSession(dispatcher), settings = settings).viewModel.current.community)
    }

    @Test
    fun withNeitherTheCommunityIsEmptyAndPublishingSaysSoNextToTheFieldAndSendsNothing() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher), settings = InMemoryLocalSettings()).viewModel
        assertNull(viewModel.current.community)
        viewModel.onTextChange("Wpis bez społeczności")
        assertTrue(viewModel.current.canPublish, "the tap explains what is missing instead of a silent disabled button")
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(mapOf(ComposeField.Community to FieldProblem.Required), viewModel.current.fieldProblems)
        assertEquals(emptyList(), repo.postCalls)
        assertEquals(emptyList(), repo.uploadCalls)
        assertEquals(Phase.Editing, viewModel.current.phase)

        viewModel.onCommunityPicked(okazje)
        assertEquals(emptyMap(), viewModel.current.fieldProblems)
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(listOf<NewPost>(NewPost.Discussion(community = "okazje", content = "Wpis bez społeczności")), repo.postCalls)
    }

    @Test
    fun aGuestWithoutACommunityIsStillSentToTheLogin() = runTest(dispatcher) {
        val viewModel = fixture(guestSession(dispatcher), settings = InMemoryLocalSettings()).viewModel
        viewModel.onTextChange("x")
        viewModel.publish(requireLogin)
        assertEquals(1, loginRequests)
        assertEquals(emptyMap(), viewModel.current.fieldProblems)
    }

    @Test
    fun theChosenCommunityIsPartOfTheDraftAndBeatsTheDefaultAfterProcessDeath() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        fixture(loggedInSession(dispatcher), handle).viewModel.onCommunityPicked(okazje)
        assertEquals(okazje, fixture(loggedInSession(dispatcher), handle).viewModel.current.community)
    }

    @Test
    fun aPublishedPostMakesItsCommunityTheLastUsedOneAndLeavesTheDefaultAlone() = runTest(dispatcher) {
        val fixture = fixture(loggedInSession(dispatcher))
        fixture.viewModel.onCommunityPicked(okazje)
        fixture.viewModel.onTextChange("Promocja")
        fixture.viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(listOf(okazje), fixture.settings.settings.value.recentCommunities)
        assertEquals(hydepark, fixture.settings.settings.value.defaultCommunity)
    }

    @Test
    fun aFailedPostDoesNotChangeTheLastUsedCommunity() = runTest(dispatcher) {
        val fixture = fixture(loggedInSession(dispatcher))
        repo.results["createPost"] = ApiResult.Err(ApiError.Server(500))
        fixture.viewModel.onTextChange("x")
        fixture.viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(emptyList(), fixture.settings.settings.value.recentCommunities)
    }

    @Test
    fun discardingBringsTheDefaultCommunityBack() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        viewModel.onCommunityPicked(okazje)
        viewModel.onTextChange("x")
        viewModel.discard()
        assertEquals(hydepark, viewModel.current.community)
        assertFalse(viewModel.current.hasDraft)
    }

    @Test
    fun aPreselectedCommunityAloneIsNotADraftToLose() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        assertFalse(viewModel.current.hasDraft)
        viewModel.events.test {
            viewModel.requestClose()
            assertEquals(ComposePostEvent.Close, awaitItem())
        }
    }

    private fun ComposePostViewModel.fillLink(title: String = "Nowy Kotlin", link: String = "https://kotlinlang.org/", text: String = "Opis znaleziska") {
        onKindChange(PostKind.Link)
        onTitleChange(title)
        onLinkChange(link)
        onTextChange(text)

        addImages(listOf("content://picker/1"))
    }

    @Test
    fun aLinkPostIsSentWithTitleAddressAndDescriptionTrimmed() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        viewModel.fillLink(title = "  Nowy Kotlin ", link = " https://kotlinlang.org/ ", text = " Opis ")
        viewModel.onNsfwChange(true)
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(
            listOf<NewPost>(NewPost.Link(community = "hydepark", title = "Nowy Kotlin", link = "https://kotlinlang.org/", content = "Opis", imageUuids = listOf("uploaded"), nsfw = true)),
            repo.postCalls,
        )
    }

    @Test
    fun theKindTheTitleAndTheAddressArePartOfTheDraft() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        fixture(loggedInSession(dispatcher), handle).viewModel.fillLink()
        val reborn = fixture(loggedInSession(dispatcher), handle).viewModel.current
        assertEquals(PostKind.Link, reborn.kind)
        assertEquals("Nowy Kotlin", reborn.title)
        assertEquals("https://kotlinlang.org/", reborn.link)
    }

    @Test
    fun aLinkPostNeedsATitleAnAddressAndADescriptionAndSaysWhichIsMissing() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        viewModel.onKindChange(PostKind.Link)
        viewModel.onLinkChange("to nie adres")
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(
            mapOf(
                ComposeField.Text to FieldProblem.Required,
                ComposeField.Title to FieldProblem.Required,
                ComposeField.Link to FieldProblem.InvalidUrl,
                ComposeField.Images to FieldProblem.Required,
            ),
            viewModel.current.fieldProblems,
        )
        assertEquals(emptyList(), repo.postCalls)

        viewModel.onTitleChange("Tytuł")
        assertEquals(setOf(ComposeField.Text, ComposeField.Link, ComposeField.Images), viewModel.current.fieldProblems.keys)
        viewModel.addImages(listOf("content://picker/1"))
        assertEquals(setOf(ComposeField.Text, ComposeField.Link), viewModel.current.fieldProblems.keys)
    }

    @Test
    fun theTitleHasALengthRange() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        viewModel.fillLink(title = "ab")
        viewModel.publish(requireLogin)
        assertEquals(FieldProblem.TitleTooShort, viewModel.current.fieldProblems[ComposeField.Title])
        viewModel.onTitleChange("a".repeat(ComposePostViewModel.MAX_TITLE_LENGTH + 1))
        viewModel.publish(requireLogin)
        assertEquals(FieldProblem.TitleTooLong, viewModel.current.fieldProblems[ComposeField.Title])
        viewModel.onTitleChange("abc")
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(1, repo.postCalls.size)
    }

    @Test
    fun aLinkPostWithoutItsCoverPictureIsNotSentAndSaysSoNextToThePictures() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        viewModel.fillLink()
        viewModel.removeImage(viewModel.current.images.single().id)
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(mapOf(ComposeField.Images to FieldProblem.Required), viewModel.current.fieldProblems)
        assertEquals(emptyList(), repo.postCalls)
        assertEquals(emptyList(), repo.uploadCalls)

        viewModel.onKindChange(PostKind.Discussion)
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(1, repo.postCalls.size)
    }

    @Test
    fun aCommunityThatTakesNoLinkPostsIsRefusedForOneAndFineForADiscussion() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        viewModel.fillLink()

        viewModel.onCommunityPicked(okazje)
        viewModel.publish(requireLogin)
        assertEquals(mapOf(ComposeField.Community to FieldProblem.KindNotAccepted), viewModel.current.fieldProblems)
        assertEquals(emptyList(), repo.postCalls)
        viewModel.onKindChange(PostKind.Discussion)
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(listOf("okazje"), repo.postCalls.map { it.community })
    }

    @Test
    fun switchingToAZnaleziskoDropsAPreselectedCommunityThatTakesNoLinksAndSwitchingBackBringsItBack() = runTest(dispatcher) {
        val settings = InMemoryLocalSettings(LocalSettings(defaultCommunity = okazje))
        val handle = SavedStateHandle()
        val viewModel = fixture(loggedInSession(dispatcher), handle, settings).viewModel
        assertEquals(okazje, viewModel.current.community)

        viewModel.onKindChange(PostKind.Link)
        assertNull(viewModel.current.community, "an empty chip instead of a failure at the publish")
        assertEquals(okazje, viewModel.current.droppedCommunity, "the screen says why")
        assertNull(handle.get<String>(ComposePostViewModel.KEY_COMMUNITY))
        assertEquals(okazje, settings.settings.value.defaultCommunity, "the default itself is not touched")

        viewModel.onKindChange(PostKind.Discussion)
        assertEquals(okazje, viewModel.current.community)
        assertNull(viewModel.current.droppedCommunity)

        viewModel.onKindChange(PostKind.Link)
        viewModel.onCommunityPicked(hydepark)
        assertNull(viewModel.current.droppedCommunity)
        viewModel.onKindChange(PostKind.Discussion)
        assertEquals(hydepark, viewModel.current.community)
    }

    @Test
    fun aDraftOfAZnaleziskoDoesNotPreselectACommunityThatTakesNoLinks() = runTest(dispatcher) {
        val settings = InMemoryLocalSettings(LocalSettings(recentCommunities = listOf(okazje)))
        val handle = SavedStateHandle()
        fixture(loggedInSession(dispatcher), handle, settings).viewModel.onKindChange(PostKind.Link)
        val reborn = fixture(loggedInSession(dispatcher), handle, settings).viewModel.current
        assertEquals(PostKind.Link, reborn.kind)
        assertNull(reborn.community)
        assertEquals(okazje, reborn.droppedCommunity)
    }

    @Test
    fun aNotFoundAnswerIsTheCommunityAndOffersToForgetADefaultThatIsGone() = runTest(dispatcher) {
        val settings = InMemoryLocalSettings(LocalSettings(defaultCommunity = hydepark, recentCommunities = listOf(hydepark, okazje)))
        val handle = SavedStateHandle()
        val viewModel = fixture(loggedInSession(dispatcher), handle, settings).viewModel
        repo.results["createPost"] = ApiResult.Err(ApiError.NotFound)
        viewModel.onTextChange("Hej")
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(mapOf(ComposeField.Community to FieldProblem.CommunityNotFound), viewModel.current.fieldProblems)
        assertNull(viewModel.current.error)
        assertTrue(viewModel.current.offerToForgetCommunity)
        assertEquals("Hej", viewModel.current.text, "the draft stays")

        viewModel.forgetCommunity()
        assertNull(viewModel.current.community)
        assertFalse(viewModel.current.offerToForgetCommunity)
        assertEquals(emptyMap(), viewModel.current.fieldProblems)
        assertNull(settings.settings.value.defaultCommunity)
        assertEquals(listOf(okazje), settings.settings.value.recentCommunities)
        assertNull(settings.settings.value.communityToPreselect()?.takeIf { it.slug == "hydepark" })
    }

    @Test
    fun aRefusalOfTheCommunityFieldOffersToForgetOnlyWhenTheCommunityIsRemembered() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher), settings = InMemoryLocalSettings()).viewModel
        viewModel.onCommunityPicked(okazje)
        repo.results["createPost"] = ApiResult.Err(ApiError.Validation("x", mapOf("community" to listOf("Zła"))))
        viewModel.onTextChange("Hej")
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(FieldProblem.Server("Zła"), viewModel.current.fieldProblems[ComposeField.Community])
        assertFalse(viewModel.current.offerToForgetCommunity, "a community picked just now is not remembered yet")

        val remembered = fixture(loggedInSession(dispatcher)).viewModel
        remembered.onTextChange("Hej")
        remembered.publish(requireLogin)
        advanceUntilIdle()
        assertTrue(remembered.current.offerToForgetCommunity)
    }

    @Test
    fun aForbiddenOrServerErrorShowsTheServersBoundedWordsInTheBanner() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        val nasty = "Brak dostępu do społeczności\n" + Char(7) + "x".repeat(2_000)
        repo.results["createPost"] = ApiResult.Err(ApiError.Forbidden, nasty)
        viewModel.onTextChange("Hej")
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        val forbidden = viewModel.current.error as PublishError.Failed
        assertEquals(FailureReason.Forbidden, forbidden.reason)
        assertTrue(forbidden.detail.startsWith("Brak dostępu do społeczności"))
        assertTrue(forbidden.detail.length <= PublishError.MAX_DETAIL_LENGTH + 1)
        assertTrue(forbidden.detail.none { it.isISOControl() })

        repo.results["createPost"] = ApiResult.Err(ApiError.Server(500), "Database is down")
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(PublishError.Failed(FailureReason.Server, "Database is down"), viewModel.current.error)

        repo.results["createPost"] = ApiResult.Err(ApiError.Server(502))
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(PublishError.Failed(FailureReason.Server, ""), viewModel.current.error)
    }

    @Test
    fun aLinkPostHasOnePictureAndSwitchingBackGivesTheRoomBack() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        viewModel.addImages(listOf("content://picker/1", "content://picker/2", "content://picker/3"))
        viewModel.onKindChange(PostKind.Link)
        assertEquals(listOf("content://picker/1"), viewModel.current.images.map { it.uri }, "the first one stays")
        assertFalse(viewModel.current.canAttachMore)
        viewModel.addImages(listOf("content://picker/9"))
        assertEquals(1, viewModel.current.images.size)
        viewModel.onKindChange(PostKind.Discussion)
        assertTrue(viewModel.current.canAttachMore)
        assertEquals(ComposePostViewModel.MAX_IMAGES, viewModel.current.maxImages)
    }

    @Test
    fun aLinkPostSendsItsCoverPicture() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        repo.uploadScript += ApiResult.Ok(UploadedImage(uuid = "cover-1"))
        viewModel.fillLink()
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(listOf("cover-1"), repo.postCalls.single().imageUuids)
    }

    @Test
    fun theServersFieldMessagesAreShownNextToTheirFieldsAndNothingIsSwallowed() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        repo.results["createPost"] = ApiResult.Err(
            ApiError.Validation(
                "Validation Failed",
                mapOf(
                    "community" to listOf("Społeczność jest wymagana"),
                    "title" to listOf("Za krótki", "Zajęty"),
                    "link" to listOf("Zły adres"),
                    "content" to listOf("Pusta"),
                    "images[0].uuid" to listOf("Nieznane zdjęcie"),
                ),
            ),
        )
        viewModel.fillLink()
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(
            mapOf(
                ComposeField.Community to FieldProblem.Server("Społeczność jest wymagana"),
                ComposeField.Title to FieldProblem.Server("Za krótki Zajęty"),
                ComposeField.Link to FieldProblem.Server("Zły adres"),
                ComposeField.Text to FieldProblem.Server("Pusta"),
                ComposeField.Images to FieldProblem.Server("Nieznane zdjęcie"),
            ),
            viewModel.current.fieldProblems,
        )
        assertNull(viewModel.current.error, "the generic message adds nothing when every field has its own")
        assertEquals(Phase.Editing, viewModel.current.phase)
        assertEquals("Nowy Kotlin", viewModel.current.title, "the draft is untouched")

        viewModel.onCommunityPicked(okazje)
        assertFalse(ComposeField.Community in viewModel.current.fieldProblems)
        assertTrue(ComposeField.Title in viewModel.current.fieldProblems)
    }

    @Test
    fun aMessageForAnUnknownFieldOrTheWholeFormIsTheBannerAboveTheForm() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        repo.results["createPost"] = ApiResult.Err(
            ApiError.Validation("x", mapOf("" to listOf("Limit wpisów na dziś"), "nsfw" to listOf("Źle"), "title" to listOf("T"))),
        )
        viewModel.onTextChange("Hej")
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(PublishError.Rejected("Limit wpisów na dziś Źle"), viewModel.current.error)
        assertEquals(mapOf(ComposeField.Title to FieldProblem.Server("T")), viewModel.current.fieldProblems)
    }

    @Test
    fun aRefusalWithoutFieldsStaysABannerWithTheServersWords() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        repo.results["createPost"] = ApiResult.Err(ApiError.Validation("Bad Request"))
        viewModel.onTextChange("Hej")
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(PublishError.Rejected("Bad Request"), viewModel.current.error)
        assertEquals(emptyMap(), viewModel.current.fieldProblems)
    }

    @Test
    fun aForbiddenAnswerIsTheNoPermissionBanner() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        repo.results["createPost"] = ApiResult.Err(ApiError.Forbidden)
        viewModel.onTextChange("Hej")
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(PublishError.Failed(FailureReason.Forbidden), viewModel.current.error)
    }

    @Test
    fun aSecondTapWhilePublishingSendsNothingMore() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        repo.gates["createPost"] = CompletableDeferred()
        viewModel.fillLink()
        viewModel.publish(requireLogin)
        viewModel.publish(requireLogin)
        viewModel.publish(requireLogin)
        runCurrent()
        assertEquals(1, repo.postCalls.size)
        repo.gates["createPost"]!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, repo.postCalls.size)
    }
}
