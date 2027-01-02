package pl.hejtownik.android.profileimages

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.detail.FakeCredentials
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.guestWhoCanLogIn
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.newpost.ImageReadResult
import pl.hejtownik.android.newpost.PickedImage
import pl.hejtownik.android.newpost.PickedImageReader
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.model.UploadedImage
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class ScriptedReader : PickedImageReader {
    val answers = mutableMapOf<String, ImageReadResult>()
    val reads = mutableListOf<String>()

    override suspend fun read(uri: String): ImageReadResult {
        reads += uri
        return answers[uri] ?: ImageReadResult.Ok(PickedImage(ByteArray(4) { 1 }, "photo.jpg", "image/jpeg"))
    }
}

private class ScriptedFitter : ProfileImageFitter {
    val calls = mutableListOf<Pair<ProfileImageKind, FitMode>>()
    var outcome: FitOutcome? = null

    override suspend fun fit(source: PickedImage, kind: ProfileImageKind, mode: FitMode): FitOutcome {
        calls += kind to mode
        return outcome ?: FitOutcome.Ok(FittedImage(ByteArray(2) { 9 }, "${kind.name.lowercase()}.jpg", "image/jpeg", kind.targetWidth, kind.targetHeight))
    }
}

private class ScriptedGateway : ProfileImagesGateway {
    val uploads = mutableListOf<Pair<ProfileImageKind, String>>()
    val applied = mutableListOf<Pair<ProfileImageKind, String>>()
    var refreshes = 0
    var uploadAnswer: ApiResult<UploadedImage> = ApiResult.Ok(UploadedImage(uuid = "up-1"))
    var applyAnswer: ApiResult<Unit> = ApiResult.Ok(Unit)
    var uploadGate: CompletableDeferred<Unit>? = null
    var applyGate: CompletableDeferred<Unit>? = null

    override suspend fun upload(kind: ProfileImageKind, image: FittedImage): ApiResult<UploadedImage> {
        uploads += kind to image.filename
        uploadGate?.await()
        return uploadAnswer
    }

    override suspend fun apply(kind: ProfileImageKind, uploadUuid: String): ApiResult<Unit> {
        applied += kind to uploadUuid
        applyGate?.await()
        return applyAnswer
    }

    override suspend fun refreshAccount() {
        refreshes++
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileImagesViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val reader = ScriptedReader()
    private val fitter = ScriptedFitter()
    private val gateway = ScriptedGateway()
    private var logins = 0
    private val requireLogin: () -> Unit = { logins++ }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private suspend fun viewModel(session: SessionManager? = null) =
        ProfileImagesViewModel(reader, fitter, gateway, session ?: loggedInSession(dispatcher))

    private val uri = "content://media/picker/0/1"

    @Test
    fun itStartsEmptyOnTheAvatarCroppedWithNothingToConfirm() = runTest(dispatcher) {
        val state = viewModel().state.value
        assertEquals(ProfileImageKind.Avatar, state.kind)
        assertEquals(FitMode.Crop, state.mode)
        assertEquals(ProfileImageStage.Idle, state.stage)
        assertNull(state.preview)
        assertFalse(state.canConfirm)
    }

    @Test
    fun aPickedPictureIsFittedAndShownButNeverSentByItself() = runTest(dispatcher) {
        val vm = viewModel()
        vm.pick(uri)
        advanceUntilIdle()

        val state = vm.state.value
        assertEquals(ProfileImageStage.Preview, state.stage)
        assertEquals(listOf(ProfileImageKind.Avatar to FitMode.Crop), fitter.calls)
        assertEquals(512, state.preview?.width)
        assertTrue(state.canConfirm)
        assertEquals(emptyList(), gateway.uploads)
        assertEquals(emptyList(), gateway.applied)
    }

    @Test
    fun theReadingShowsItsOwnStageWhileThePhoneReadsThePicture() = runTest(dispatcher) {
        val vm = viewModel()
        vm.pick(uri)
        assertEquals(ProfileImageStage.Reading, vm.state.value.stage)
        advanceUntilIdle()
        assertEquals(ProfileImageStage.Preview, vm.state.value.stage)
    }

    @Test
    fun aKindTheSiteDoesNotTakeIsRefusedBeforeAnyWork() = runTest(dispatcher) {
        for (mime in listOf("image/heic", "image/heif", "image/avif", "image/svg+xml", "image/bmp")) {
            reader.answers[uri] = ImageReadResult.Ok(PickedImage(ByteArray(4), "a", mime))
            val vm = viewModel()
            vm.pick(uri)
            advanceUntilIdle()
            assertEquals(ProfileImageFailure.UnsupportedType, vm.state.value.problem?.failure, mime)
            assertEquals(ProfileImageStage.Idle, vm.state.value.stage, mime)
        }
        assertEquals(emptyList(), fitter.calls)
    }

    @Test
    fun aPictureThatCannotBeReadOrIsTooBigIsNamedAsSuch() = runTest(dispatcher) {
        reader.answers[uri] = ImageReadResult.Unreadable
        val a = viewModel()
        a.pick(uri)
        advanceUntilIdle()
        assertEquals(ProfileImageFailure.Unreadable, a.state.value.problem?.failure)

        reader.answers[uri] = ImageReadResult.TooLarge
        val b = viewModel()
        b.pick(uri)
        advanceUntilIdle()
        assertEquals(ProfileImageFailure.TooLarge, b.state.value.problem?.failure)
    }

    @Test
    fun aPictureTheFitterCannotDecodeIsUnreadable() = runTest(dispatcher) {
        fitter.outcome = FitOutcome.Unreadable
        val vm = viewModel()
        vm.pick(uri)
        advanceUntilIdle()
        assertEquals(ProfileImageFailure.Unreadable, vm.state.value.problem?.failure)
        assertEquals(ProfileImageStage.Idle, vm.state.value.stage)
        assertNull(vm.state.value.preview)
    }

    @Test
    fun changingTheWayOfFittingOrThePictureKindFitsTheSamePictureAgainWithoutReadingItAgain() = runTest(dispatcher) {
        val vm = viewModel()
        vm.pick(uri)
        advanceUntilIdle()

        vm.selectMode(FitMode.Whole)
        advanceUntilIdle()
        vm.selectKind(ProfileImageKind.Userbar)
        advanceUntilIdle()

        assertEquals(listOf(uri), reader.reads)
        assertEquals(
            listOf(
                ProfileImageKind.Avatar to FitMode.Crop,
                ProfileImageKind.Avatar to FitMode.Whole,
                ProfileImageKind.Userbar to FitMode.Whole,
            ),
            fitter.calls,
        )
        assertEquals(1000, vm.state.value.preview?.width)
    }

    @Test
    fun choosingAKindWithoutAPictureOnlySwitchesTheKind() = runTest(dispatcher) {
        val vm = viewModel()
        vm.selectKind(ProfileImageKind.Banner)
        advanceUntilIdle()
        assertEquals(ProfileImageKind.Banner, vm.state.value.kind)
        assertEquals(emptyList(), fitter.calls)
    }

    @Test
    fun confirmingUploadsForTheKindThenSetsThePictureThenRefreshesTheAccount() = runTest(dispatcher) {
        val vm = viewModel()
        vm.selectKind(ProfileImageKind.Banner)
        vm.pick(uri)
        advanceUntilIdle()

        vm.confirm(requireLogin)
        advanceUntilIdle()

        assertEquals(listOf(ProfileImageKind.Banner to "banner.jpg"), gateway.uploads)
        assertEquals(listOf(ProfileImageKind.Banner to "up-1"), gateway.applied)
        assertEquals(1, gateway.refreshes)
        assertEquals(ProfileImageStage.Saved, vm.state.value.stage)
        assertNull(vm.state.value.problem)
        assertEquals(0, logins)
    }

    @Test
    fun afterASaveThePictureCannotBeSentAgainUntilAnotherIsPicked() = runTest(dispatcher) {
        val vm = viewModel()
        vm.pick(uri)
        advanceUntilIdle()
        vm.confirm(requireLogin)
        advanceUntilIdle()

        vm.confirm(requireLogin)
        advanceUntilIdle()

        assertEquals(1, gateway.uploads.size)
        assertFalse(vm.state.value.canConfirm)
    }

    @Test
    fun aGuestIsSentToTheLoginAndNothingIsUploaded() = runTest(dispatcher) {
        val vm = viewModel(guestSession(dispatcher))
        vm.pick(uri)
        advanceUntilIdle()

        vm.confirm(requireLogin)
        advanceUntilIdle()

        assertEquals(1, logins)
        assertEquals(emptyList(), gateway.uploads)
        assertEquals(ProfileImageStage.Preview, vm.state.value.stage)
    }

    @Test
    fun confirmingWithoutAPictureDoesNothing() = runTest(dispatcher) {
        val vm = viewModel()
        vm.confirm(requireLogin)
        advanceUntilIdle()
        assertEquals(emptyList(), gateway.uploads)
        assertEquals(0, logins)
    }

    @Test
    fun aSecondTapWhileTheUploadIsOutSendsNothingMore() = runTest(dispatcher) {
        gateway.uploadGate = CompletableDeferred()
        val vm = viewModel()
        vm.pick(uri)
        advanceUntilIdle()

        vm.confirm(requireLogin)
        advanceUntilIdle()
        assertEquals(ProfileImageStage.Uploading, vm.state.value.stage)
        vm.confirm(requireLogin)
        gateway.uploadGate?.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, gateway.uploads.size)
        assertEquals(1, gateway.applied.size)
    }

    @Test
    fun aFailedUploadKeepsThePreviewAndARetrySendsItAgain() = runTest(dispatcher) {
        gateway.uploadAnswer = ApiResult.Err(ApiError.Network(java.io.IOException("x")))
        val vm = viewModel()
        vm.pick(uri)
        advanceUntilIdle()

        vm.confirm(requireLogin)
        advanceUntilIdle()

        assertEquals(ProfileImageFailure.Network, vm.state.value.problem?.failure)
        assertEquals(ProfileImageStage.Preview, vm.state.value.stage)
        assertEquals(emptyList(), gateway.applied)
        assertEquals(0, gateway.refreshes)

        gateway.uploadAnswer = ApiResult.Ok(UploadedImage(uuid = "up-2"))
        vm.confirm(requireLogin)
        advanceUntilIdle()
        assertEquals(2, gateway.uploads.size)
        assertEquals(listOf(ProfileImageKind.Avatar to "up-2"), gateway.applied)
        assertNull(vm.state.value.problem)
        assertEquals(ProfileImageStage.Saved, vm.state.value.stage)
    }

    @Test
    fun aRefusedChangeIsRetriedWithoutUploadingThePictureTwice() = runTest(dispatcher) {
        gateway.applyAnswer = ApiResult.Err(ApiError.Server(503))
        val vm = viewModel()
        vm.pick(uri)
        advanceUntilIdle()
        vm.confirm(requireLogin)
        advanceUntilIdle()
        assertEquals(ProfileImageFailure.Server, vm.state.value.problem?.failure)

        gateway.applyAnswer = ApiResult.Ok(Unit)
        vm.confirm(requireLogin)
        advanceUntilIdle()

        assertEquals(1, gateway.uploads.size)
        assertEquals(2, gateway.applied.size)
        assertEquals(ProfileImageStage.Saved, vm.state.value.stage)
    }

    @Test
    fun aKeptUploadIsForgottenWhenThePictureOrItsFittingChanges() = runTest(dispatcher) {
        gateway.applyAnswer = ApiResult.Err(ApiError.Server(503))
        val vm = viewModel()
        vm.pick(uri)
        advanceUntilIdle()
        vm.confirm(requireLogin)
        advanceUntilIdle()

        vm.selectMode(FitMode.Whole)
        advanceUntilIdle()
        gateway.applyAnswer = ApiResult.Ok(Unit)
        vm.confirm(requireLogin)
        advanceUntilIdle()

        assertEquals(2, gateway.uploads.size)
    }

    @Test
    fun theTextTheServerGivesForARefusalIsShownAsItIs() = runTest(dispatcher) {
        gateway.uploadAnswer = ApiResult.Err(ApiError.Validation("Obraz jest za duży"))
        val vm = viewModel()
        vm.pick(uri)
        advanceUntilIdle()
        vm.confirm(requireLogin)
        advanceUntilIdle()

        val problem = vm.state.value.problem
        assertEquals(ProfileImageFailure.Rejected, problem?.failure)
        assertEquals("Obraz jest za duży", problem?.detail)
    }

    @Test
    fun aForbiddenAnswerCarriesTheServersText() = runTest(dispatcher) {
        gateway.uploadAnswer = ApiResult.Err(ApiError.Forbidden, detail = "Konto zablokowane")
        val vm = viewModel()
        vm.pick(uri)
        advanceUntilIdle()
        vm.confirm(requireLogin)
        advanceUntilIdle()
        assertEquals("Konto zablokowane", vm.state.value.problem?.detail)
    }

    @Test
    fun anExpiredSessionSendsTheViewerToTheLoginAndKeepsThePicture() = runTest(dispatcher) {
        gateway.uploadAnswer = ApiResult.Err(ApiError.Unauthorized)
        val vm = viewModel()
        vm.pick(uri)
        advanceUntilIdle()
        vm.confirm(requireLogin)
        advanceUntilIdle()

        assertEquals(ProfileImageFailure.SessionExpired, vm.state.value.problem?.failure)
        assertEquals(1, logins)
        assertEquals(ProfileImageStage.Preview, vm.state.value.stage)
    }

    @Test
    fun tooManyRequestsAndAnUnreadableAnswerHaveTheirOwnWords() = runTest(dispatcher) {
        gateway.uploadAnswer = ApiResult.Err(ApiError.RateLimited(null))
        val a = viewModel()
        a.pick(uri)
        advanceUntilIdle()
        a.confirm(requireLogin)
        advanceUntilIdle()
        assertEquals(ProfileImageFailure.RateLimited, a.state.value.problem?.failure)

        gateway.uploadAnswer = ApiResult.Err(ApiError.Decoding("/uploads", "x"))
        val b = viewModel()
        b.pick(uri)
        advanceUntilIdle()
        b.confirm(requireLogin)
        advanceUntilIdle()
        assertEquals(ProfileImageFailure.Unconfirmed, b.state.value.problem?.failure)
    }

    @Test
    fun discardingForgetsThePictureAndThePreview() = runTest(dispatcher) {
        val vm = viewModel()
        vm.pick(uri)
        advanceUntilIdle()
        vm.discard()

        assertEquals(ProfileImageStage.Idle, vm.state.value.stage)
        assertNull(vm.state.value.preview)
        vm.confirm(requireLogin)
        advanceUntilIdle()
        assertEquals(emptyList(), gateway.uploads)
    }

    @Test
    fun theProblemGoesAwayWhenDismissedOrAnotherPictureIsPicked() = runTest(dispatcher) {
        reader.answers[uri] = ImageReadResult.Unreadable
        val vm = viewModel()
        vm.pick(uri)
        advanceUntilIdle()
        assertTrue(vm.state.value.problem != null)
        vm.dismissProblem()
        assertNull(vm.state.value.problem)

        vm.pick(uri)
        advanceUntilIdle()
        reader.answers.remove(uri)
        vm.pick(uri)
        advanceUntilIdle()
        assertNull(vm.state.value.problem)
    }

    @Test
    fun thePrintedStateNeverHoldsThePictureBytes() = runTest(dispatcher) {
        val vm = viewModel()
        vm.pick(uri)
        advanceUntilIdle()
        val text = vm.state.value.toString()
        assertTrue("512" in text, text)
        assertFalse("[B@" in text, text)
    }

    @Test
    fun aBlankIdFromTheServerIsNeverKeptOrApplied() = runTest(dispatcher) {
        gateway.uploadAnswer = ApiResult.Ok(UploadedImage(uuid = "   "))
        val vm = viewModel()
        vm.pick(uri)
        advanceUntilIdle()
        vm.confirm(requireLogin)
        advanceUntilIdle()

        assertEquals(ProfileImageFailure.Unconfirmed, vm.state.value.problem?.failure)
        assertEquals(emptyList(), gateway.applied)

        gateway.uploadAnswer = ApiResult.Ok(UploadedImage(uuid = " up-3 "))
        vm.confirm(requireLogin)
        advanceUntilIdle()
        assertEquals(2, gateway.uploads.size)
        assertEquals(listOf(ProfileImageKind.Avatar to "up-3"), gateway.applied)
    }

    @Test
    fun leavingTheAccountDropsThePictureThePreviewAndTheKeptUpload() = runTest(dispatcher) {
        val session = guestWhoCanLogIn(dispatcher)
        session.login(FakeCredentials)
        val vm = viewModel(session)
        advanceUntilIdle()
        gateway.applyAnswer = ApiResult.Err(ApiError.Server(503))
        vm.pick(uri)
        advanceUntilIdle()
        vm.confirm(requireLogin)
        advanceUntilIdle()
        assertEquals(1, gateway.uploads.size)

        session.logout()
        advanceUntilIdle()
        assertEquals(ProfileImageStage.Idle, vm.state.value.stage)
        assertNull(vm.state.value.preview)
        assertNull(vm.state.value.problem)

        session.login(FakeCredentials)
        advanceUntilIdle()
        gateway.applyAnswer = ApiResult.Ok(Unit)
        vm.confirm(requireLogin)
        advanceUntilIdle()
        assertEquals(1, gateway.uploads.size)
        assertEquals(1, gateway.applied.size)

        vm.pick(uri)
        advanceUntilIdle()
        vm.confirm(requireLogin)
        advanceUntilIdle()
        assertEquals(2, gateway.uploads.size)
    }

    @Test
    fun theChangeAndTheRefreshAreFinishedEvenWhenTheAccountLeavesMeanwhile() = runTest(dispatcher) {
        val session = guestWhoCanLogIn(dispatcher)
        session.login(FakeCredentials)
        val vm = viewModel(session)
        advanceUntilIdle()
        gateway.applyGate = CompletableDeferred()
        vm.pick(uri)
        advanceUntilIdle()
        vm.confirm(requireLogin)
        advanceUntilIdle()
        assertEquals(1, gateway.applied.size)

        session.logout()
        advanceUntilIdle()
        gateway.applyGate?.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, gateway.refreshes)
        assertEquals(ProfileImageStage.Idle, vm.state.value.stage)
    }

    @Test
    fun aTextTheAppWroteItselfIsNeverShownAsTheServersWords() = runTest(dispatcher) {
        for (local in listOf("the uploaded image has no id", "only image files can be uploaded", "the image is empty", "request path rejected")) {
            gateway.uploadAnswer = ApiResult.Err(ApiError.Validation(local))
            val vm = viewModel()
            vm.pick(uri)
            advanceUntilIdle()
            vm.confirm(requireLogin)
            advanceUntilIdle()
            assertEquals(ProfileImageFailure.Rejected, vm.state.value.problem?.failure, local)
            assertNull(vm.state.value.problem?.detail, local)
        }
    }
}
