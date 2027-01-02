package pl.hejtownik.android.newpost

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.community.CommunityPick
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.editor.InMemoryDraftPersistence
import pl.hejtownik.android.editor.POST_DRAFT_KEY
import pl.hejtownik.android.editor.postDraftKey
import pl.hejtownik.android.editor.postEditDraftKey
import pl.hejtownik.android.feed.testPost
import pl.hejtownik.android.interact.FailureReason
import pl.hejtownik.android.interact.FakeWriteRepository
import pl.hejtownik.android.interact.InteractionHarness
import pl.hejtownik.android.interact.OwnChange
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.owncontent.EditProblem
import pl.hejtownik.android.settings.InMemoryLocalSettings
import pl.hejtownik.android.settings.LocalSettings
import pl.hejtownik.android.ui.StringSource
import pl.hejtownik.android.ui.render
import pl.hejtownik.android.R
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.model.ImageRef
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.model.PostType
import pl.hejtownik.core.model.UploadedImage
import pl.hejtownik.core.repo.NewPost
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ComposePostEditTest {

    private val dispatcher = StandardTestDispatcher()
    private val repo = FakeWriteRepository()
    private val store = InMemoryDraftPersistence()
    private var loginRequests = 0
    private val requireLogin: () -> Unit = { loginRequests++ }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val pictures = listOf(
        ImageRef(urls = mapOf("500x500" to "https://cdn.hejto.pl/a.jpg"), uuid = "img-a", type = "image", position = 1),
        ImageRef(urls = mapOf("500x500" to "https://cdn.hejto.pl/b.jpg"), uuid = "img-b", type = "image", position = 2),
    )

    private val stored = "Hej [@ala](/uzytkownik/ala) o [#kot](/tag/kot)"

    private fun discussion(nsfw: Boolean = false): Post =
        testPost("moj", content = stored, contentPlain = "Hej @ala o #kot", tags = listOf("kot"), images = pictures, nsfw = nsfw)

    private fun link(): Post = testPost(
        "moj", title = "Tytuł znaleziska", content = "opis", contentPlain = "opis", tags = emptyList(), type = PostType.Link,
        link = "https://a.pl/x", images = pictures.take(1),
    )

    private class Fixture(val viewModel: ComposePostViewModel, val harness: InteractionHarness)

    private suspend fun fixture(handle: SavedStateHandle = SavedStateHandle(), slug: String? = "moj", guest: Boolean = false): Fixture {
        val session = if (guest) guestSession(dispatcher) else loggedInSession(dispatcher)
        val harness = InteractionHarness(dispatcher, repo, session)
        val viewModel = ComposePostViewModel(
            posts = repo,
            sessionManager = session,
            interactions = harness.interactions,
            reader = object : PickedImageReader {
                override suspend fun read(uri: String): ImageReadResult =
                    ImageReadResult.Ok(PickedImage(bytes = ByteArray(3), filename = "$uri.jpg", mime = "image/jpeg"))
            },
            savedState = handle,
            localSettings = InMemoryLocalSettings(LocalSettings(defaultCommunity = CommunityPick("inna", "Inna", listOf("discussion", "link")))),
            persist = store,
            editSlug = slug,
        )
        return Fixture(viewModel, harness)
    }

    private suspend fun kotlinx.coroutines.test.TestScope.opened(post: Post = discussion(), handle: SavedStateHandle = SavedStateHandle()): Fixture {
        repo.postAnswer = ApiResult.Ok(post)
        return fixture(handle).also { advanceUntilIdle() }
    }

    private val ComposePostViewModel.current get() = state.value



    @Test
    fun theEditorOpensFilledWithTheTextTheOptionsAndThePicturesOfThePost() = runTest(dispatcher) {
        val state = opened(discussion(nsfw = true)).viewModel.current
        assertEquals(Phase.Editing, state.phase)
        assertEquals("moj", state.editSlug)
        assertEquals("Hej @ala o #kot", state.text, "only the mention and hashtag wrappers are shown as typed")
        assertTrue(state.nsfw)
        assertEquals(PostKind.Discussion, state.kind)
        assertEquals(listOf("img-a", "img-b"), state.images.map { (it.status as AttachmentStatus.Uploaded).uuid })
        assertEquals("hydepark", state.community?.slug)
        assertFalse(state.hasDraft, "an untouched edit has nothing to lose")
        assertFalse(state.canPublish, "and nothing to save")
    }

    @Test
    fun aLinkPostOpensWithItsTitleAndItsCoverPicture() = runTest(dispatcher) {
        val state = opened(link()).viewModel.current
        assertEquals(PostKind.Link, state.kind)
        assertEquals("Tytuł znaleziska", state.title)
        assertEquals("https://a.pl/x", state.link)
        assertEquals("opis", state.text)
        assertEquals(1, state.images.size)
    }

    @Test
    fun whileThePostIsLoadingTheScreenIsBusyButCanBeLeft() = runTest(dispatcher) {
        repo.postAnswer = ApiResult.Ok(discussion())
        val viewModel = fixture().viewModel
        assertEquals(Phase.Loading, viewModel.current.phase)
        viewModel.onTextChange("nic z tego")
        assertEquals("", viewModel.current.text, "nothing is edited before the post is there")
        viewModel.events.test {
            viewModel.requestClose()
            assertEquals(ComposePostEvent.Close, awaitItem())
        }
    }

    @Test
    fun aPostThatCannotBeLoadedSaysWhyAndLoadsAgainOnRetry() = runTest(dispatcher) {
        repo.postAnswer = ApiResult.Err(ApiError.Network(IOException()))
        val viewModel = fixture().viewModel
        advanceUntilIdle()
        assertEquals(EditProblem.Network, viewModel.current.loadProblem)
        assertEquals(Phase.Loading, viewModel.current.phase)
        repo.postAnswer = ApiResult.Ok(discussion())
        viewModel.retryLoad()
        advanceUntilIdle()
        assertNull(viewModel.current.loadProblem)
        assertEquals(Phase.Editing, viewModel.current.phase)
        assertEquals("Hej @ala o #kot", viewModel.current.text)
    }

    @Test
    fun aPostTheAppCannotRewriteIsNotOpened() = runTest(dispatcher) {
        val state = opened(testPost("moj", type = PostType.Offer)).viewModel.current
        assertEquals(EditProblem.NotAllowed, state.loadProblem)
        assertEquals(Phase.Loading, state.phase)
    }



    @Test
    fun aChangeIsSentAsAnEditWithTheNewTextTheSwitchAndTheChangedPictures() = runTest(dispatcher) {
        val fixture = opened()
        val viewModel = fixture.viewModel
        viewModel.onTextChange("Hej @ala o #kot i #pies  ")
        viewModel.onNsfwChange(true)
        viewModel.removeImage(viewModel.current.images.first().id)
        viewModel.addImages(listOf("content://picker/1"))
        repo.uploadScript += ApiResult.Ok(UploadedImage(uuid = "img-new"))
        assertTrue(viewModel.current.canPublish)
        viewModel.events.test {
            viewModel.publish(requireLogin)
            advanceUntilIdle()
            assertEquals(ComposePostEvent.Close, awaitItem())
        }
        assertEquals(
            listOf<Pair<String, NewPost>>(
                "moj" to NewPost.Discussion("hydepark", "Hej [@ala](/uzytkownik/ala) o [#kot](/tag/kot) i #pies", listOf("img-b", "img-new"), nsfw = true),
            ),
            repo.editedPosts,
        )
        assertEquals(emptyList(), repo.postCalls, "an edit never creates a post")
        assertEquals(SnackbarText.OwnContentChanged(OwnChange.PostEdited, "moj"), fixture.harness.messages.current.value?.text)
    }

    @Test
    fun aLinkPostKeepsItsAddressAndSendsTheNewTitle() = runTest(dispatcher) {
        val viewModel = opened(link()).viewModel
        viewModel.onTitleChange("Nowy tytuł")
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(NewPost.Link("hydepark", "Nowy tytuł", "https://a.pl/x", "opis", listOf("img-a")), repo.editedPosts.single().second)
    }

    @Test
    fun aTagTakenOutOfTheTextIsRemovedButOneTheTextNeverNamedIsKept() = runTest(dispatcher) {
        val post = testPost("moj", content = "tekst o [#kot](/tag/kot)", tags = listOf("kot", "pies"))
        val viewModel = opened(post).viewModel
        viewModel.onTextChange("tekst bez tagów")
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals("tekst bez tagów\n\n[#pies](/tag/pies)", (repo.editedPosts.single().second as NewPost.Discussion).content)
    }

    @Test
    fun anEditedPostCanBeEmptiedOfPicturesButNotOfText() = runTest(dispatcher) {
        val viewModel = opened().viewModel
        viewModel.onTextChange("   ")
        assertFalse(viewModel.current.canPublish)
        viewModel.onTextChange("Hej")
        viewModel.current.images.forEach { viewModel.removeImage(it.id) }
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(emptyList(), (repo.editedPosts.single().second as NewPost.Discussion).imageUuids)
    }

    @Test
    fun aFailedSaveKeepsTheEditorOpenWithTheTextAndSaysWhy() = runTest(dispatcher) {
        val viewModel = opened().viewModel
        viewModel.onTextChange("Moja poprawka")
        repo.results["editPost"] = ApiResult.Err(ApiError.Forbidden)
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(Phase.Editing, viewModel.current.phase)
        assertEquals("Moja poprawka", viewModel.current.text)
        assertEquals(PublishError.Failed(FailureReason.Forbidden), viewModel.current.error)
        assertEquals(0, loginRequests, "a 403 never ends a session")
        viewModel.onTextChange("Moja poprawka 2")
        assertNull(viewModel.current.error)
        repo.results.remove("editPost")
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(2, repo.editedPosts.size, "the same screen can try again")
    }

    @Test
    fun aPostThatIsGoneIsAFailureNotAMissingCommunity() = runTest(dispatcher) {
        val viewModel = opened().viewModel
        viewModel.onTextChange("Poprawka")
        repo.results["editPost"] = ApiResult.Err(ApiError.NotFound)
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(PublishError.Failed(FailureReason.Other), viewModel.current.error)
        assertTrue(viewModel.current.fieldProblems.isEmpty())
    }

    @Test
    fun anEndedSessionGoesToTheLoginAndKeepsTheText() = runTest(dispatcher) {
        val viewModel = opened().viewModel
        viewModel.onTextChange("Poprawka")
        repo.results["editPost"] = ApiResult.Err(ApiError.Unauthorized)
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(1, loginRequests)
        assertEquals("Poprawka", viewModel.current.text)
        assertEquals(Phase.Editing, viewModel.current.phase)
    }

    private val markdown = "Hej [@ala](/uzytkownik/ala), **ważne**: [link](https://a.pl/x)\n\n- jeden\n- dwa\n\n1. raz\n2. dwa\n\n> cytat\n\n```\nblok kodu\n```\n\n`kod` [\\#kot](https://www.hejto.pl/tag/kot)"

    @Test
    fun theStoredMarkdownComesBackByteForByteWhenOnlyTheSwitchChanged() = runTest(dispatcher) {
        val viewModel = opened(testPost("moj", content = markdown, contentPlain = "plain", tags = listOf("kot"))).viewModel
        viewModel.onNsfwChange(true)
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(NewPost.Discussion("hydepark", markdown, nsfw = true), repo.editedPosts.single().second)
    }

    @Test
    fun aLinkPostWithoutAPictureCanBeSavedAfterATypoFix() = runTest(dispatcher) {
        val post = testPost("moj", title = "Tytuł", content = "opsi", contentPlain = "opsi", tags = emptyList(), type = PostType.Link, link = "https://a.pl/x")
        val viewModel = opened(post).viewModel
        viewModel.onTextChange("opis")
        assertTrue(viewModel.current.canPublish)
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(emptyList(), viewModel.current.fieldProblems.keys.toList())
        assertEquals(NewPost.Link("hydepark", "Tytuł", "https://a.pl/x", "opis", emptyList()), repo.editedPosts.single().second)
    }

    @Test
    fun aLinkPostThatHadAPictureStillNeedsOne() = runTest(dispatcher) {
        val viewModel = opened(link()).viewModel
        viewModel.onTextChange("opis 2")
        viewModel.removeImage(viewModel.current.images.single().id)
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(setOf(ComposeField.Images), viewModel.current.fieldProblems.keys)
        assertEquals(emptyList(), repo.editedPosts)
    }

    @Test
    fun aNetworkFailureOnSaveKeepsTheTextAndSaysSoInTheWordsOfASave() = runTest(dispatcher) {
        val viewModel = opened().viewModel
        viewModel.onTextChange("Moja poprawka")
        repo.results["editPost"] = ApiResult.Err(ApiError.Network(IOException()))
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals("Moja poprawka", viewModel.current.text)
        val error = assertIs<PublishError.Failed>(viewModel.current.error)
        assertEquals(FailureReason.Network, error.reason)
        assertEquals(R.string.compose_edit_error_network.toString(), error.render(StringSource { id, _ -> id.toString() }, editing = true))
    }

    @Test
    fun aGuestIsSentToTheLoginAndNothingIsSaved() = runTest(dispatcher) {
        repo.postAnswer = ApiResult.Ok(discussion())
        val viewModel = fixture(guest = true).also { advanceUntilIdle() }.viewModel
        viewModel.onTextChange("Poprawka")
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(1, loginRequests)
        assertEquals(emptyList(), repo.editedPosts)
        assertEquals("Poprawka", viewModel.current.text)
    }

    @Test
    fun theAddressOfALinkPostCannotBeChangedInTheEditor() = runTest(dispatcher) {
        val viewModel = opened(link()).viewModel
        viewModel.onLinkChange("https://inny.pl")
        assertEquals("https://a.pl/x", viewModel.current.link)
        assertFalse(viewModel.current.hasDraft)
    }

    @Test
    fun aRevertedEditLeavesNoDraftBehindSoAChangedPostOpensAsItIsOnTheServer() = runTest(dispatcher) {
        val first = opened().viewModel
        first.onTextChange("Poprawka")
        first.onTextChange("Hej @ala o #kot")
        assertNull(store.load(postEditDraftKey("moj")), "a text equal to the post is no draft")
        first.onTextChange("Znowu coś")
        first.onTextChange("Hej @ala o #kot")
        first.events.test {
            first.requestClose()
            assertEquals(ComposePostEvent.Close, awaitItem())
        }
        assertNull(store.load(postEditDraftKey("moj")))

        val changedOnTheServer = testPost("moj", content = "Nowy tekst z serwera", tags = emptyList(), images = pictures)
        val reopened = opened(changedOnTheServer).viewModel
        assertEquals("Nowy tekst z serwera", reopened.current.text)
        assertFalse(reopened.current.canPublish)
    }



    @Test
    fun leavingWithoutChangesClosesAtOnce() = runTest(dispatcher) {
        val viewModel = opened().viewModel
        viewModel.events.test {
            viewModel.requestClose()
            assertEquals(ComposePostEvent.Close, awaitItem())
        }
        assertFalse(viewModel.current.confirmingDiscard)
    }

    @Test
    fun aChangeThatIsTakenBackIsNotAChange() = runTest(dispatcher) {
        val viewModel = opened().viewModel
        viewModel.onTextChange("inaczej")
        assertTrue(viewModel.current.hasDraft)
        viewModel.onTextChange("Hej @ala o #kot")
        assertFalse(viewModel.current.hasDraft)
    }

    @Test
    fun leavingWithChangesAsksOnceAndDiscardingForgetsTheEditDraftOnly() = runTest(dispatcher) {
        store.save(POST_DRAFT_KEY, "mój nowy wpis")
        val viewModel = opened().viewModel
        viewModel.onTextChange("Poprawka")
        viewModel.addImages(listOf("content://picker/1"))
        assertTrue(viewModel.current.hasDraft)
        viewModel.events.test {
            viewModel.requestClose()
            assertTrue(viewModel.current.confirmingDiscard)
            expectNoEvents()
            viewModel.keepEditing()
            assertFalse(viewModel.current.confirmingDiscard)
            assertEquals("Poprawka", viewModel.current.text)
            viewModel.requestClose()
            viewModel.discard()
            assertEquals(ComposePostEvent.Close, awaitItem())
        }
        assertNull(store.load(postEditDraftKey("moj")))
        assertEquals("mój nowy wpis", store.load(POST_DRAFT_KEY), "the draft of a new post is not touched")
        assertEquals(emptyList(), repo.editedPosts)
    }



    @Test
    fun theEditDraftComesBackAfterTheScreenIsRecreated() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val first = opened(handle = handle).viewModel
        first.onTextChange("Poprawka w trakcie")
        first.onNsfwChange(true)
        first.removeImage(first.current.images.first().id)

        repo.postReads = 0
        val reborn = fixture(handle).also { advanceUntilIdle() }.viewModel
        assertEquals("Poprawka w trakcie", reborn.current.text)
        assertTrue(reborn.current.nsfw)
        assertEquals(listOf("img-b"), reborn.current.images.map { (it.status as AttachmentStatus.Uploaded).uuid }, "a removed picture stays removed")
        assertTrue(reborn.current.hasDraft)
    }

    @Test
    fun theEditDraftComesBackAfterTheAppWasClosedAndLivesUnderItsOwnKey() = runTest(dispatcher) {
        store.save(POST_DRAFT_KEY, "mój nowy wpis")
        opened().viewModel.onTextChange("Poprawka na dysku")
        assertEquals("Poprawka na dysku", store.load(postEditDraftKey("moj")))
        assertEquals("mój nowy wpis", store.load(POST_DRAFT_KEY), "the new post's draft is neither overwritten nor mixed in")

        val reopened = opened().viewModel
        assertEquals("Poprawka na dysku", reopened.current.text)

        val other = fixture(slug = "inny").also { repo.postAnswer = ApiResult.Ok(testPost("inny", content = "inny tekst")); advanceUntilIdle() }.viewModel
        assertEquals("inny tekst", other.current.text, "the draft of one post is not offered for another")
    }

    @Test
    fun theDraftOfANewPostIsNotShownInTheEditorAndASuccessClearsOnlyTheEditDraft() = runTest(dispatcher) {
        store.save(POST_DRAFT_KEY, "mój nowy wpis")
        val viewModel = opened().viewModel
        assertEquals("Hej @ala o #kot", viewModel.current.text)
        viewModel.onTextChange("Poprawka")
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertNull(store.load(postEditDraftKey("moj")))
        assertEquals("mój nowy wpis", store.load(POST_DRAFT_KEY))
    }

    @Test
    fun creatingAPostStillWorksWithoutAnEditSlug() = runTest(dispatcher) {
        val viewModel = fixture(slug = null).viewModel
        assertNull(viewModel.current.editSlug)
        assertEquals(Phase.Editing, viewModel.current.phase)
        viewModel.onCommunityPicked(CommunityPick("hydepark", "Hydepark", listOf("discussion")))
        viewModel.onTextChange("Nowy wpis")
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertIs<NewPost.Discussion>(repo.postCalls.single())
        assertEquals(emptyList(), repo.editedPosts)
        assertEquals(0, repo.postReads, "a new post asks for nothing")
        assertNull(store.load(postDraftKey("1")), "a published post's draft is gone")
    }
}
