package pl.hejtownik.android.profileimages

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.android.newpost.ImageReadResult
import pl.hejtownik.android.newpost.PickedImage
import pl.hejtownik.android.newpost.PickedImageReader
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.android.useractions.loggedInNames

private val LocalMessages = setOf(
    "the uploaded image has no id",
    "only image files can be uploaded",
    "the image is empty",
    "request path rejected",
)

private val AcceptedTypes = setOf("image/jpeg", "image/jpg", "image/png", "image/webp", "image/gif")

class ProfileImagesViewModel(
    private val reader: PickedImageReader,
    private val fitter: ProfileImageFitter,
    private val gateway: ProfileImagesGateway,
    private val sessionManager: SessionManager,
) : ViewModel() {

    private val _state = MutableStateFlow(ProfileImagesState())
    val state: StateFlow<ProfileImagesState> = _state.asStateFlow()

    private var source: PickedImage? = null
    private var keptUpload: String? = null
    private var work: Job? = null

    init {
        viewModelScope.launch { sessionManager.loggedInNames().drop(1).collect { forgetEverything() } }
    }

    fun pick(uri: String) {
        if (_state.value.busy) return
        work?.cancel()
        keptUpload = null
        _state.update { it.copy(stage = ProfileImageStage.Reading, problem = null, preview = null) }
        work = viewModelScope.launch {
            when (val read = reader.read(uri)) {
                ImageReadResult.Unreadable -> fail(ProfileImageFailure.Unreadable)
                ImageReadResult.TooLarge -> fail(ProfileImageFailure.TooLarge)
                is ImageReadResult.Ok -> {
                    if (read.image.mime.trim().lowercase() !in AcceptedTypes) {
                        fail(ProfileImageFailure.UnsupportedType)
                    } else {
                        source = read.image
                        fitAgain()
                    }
                }
            }
        }
    }

    fun selectKind(kind: ProfileImageKind) {
        if (_state.value.busy || kind == _state.value.kind) return
        _state.update { it.copy(kind = kind, problem = null) }
        refit()
    }

    fun selectMode(mode: FitMode) {
        if (_state.value.busy || mode == _state.value.mode) return
        _state.update { it.copy(mode = mode, problem = null) }
        refit()
    }

    fun confirm(onRequireLogin: () -> Unit) {
        val current = _state.value
        val image = current.preview
        if (!current.canConfirm || image == null) return
        if (sessionManager.state.value !is SessionState.LoggedIn) {
            onRequireLogin()
            return
        }
        val kind = current.kind
        val askedAs = currentName()
        _state.update { it.copy(stage = ProfileImageStage.Uploading, problem = null) }
        work = viewModelScope.launch {
            val uuid = keptUpload ?: when (val uploaded = gateway.upload(kind, image)) {
                is ApiResult.Ok -> uploaded.value.uuid.trim().takeIf { it.isNotEmpty() }
                    ?: return@launch showProblem(ProfileImageProblem(ProfileImageFailure.Unconfirmed), onRequireLogin)
                is ApiResult.Err -> return@launch showProblem(problemFor(uploaded), onRequireLogin)
            }
            if (currentName() != askedAs) return@launch
            keptUpload = uuid
            withContext(NonCancellable) {
                val changed = gateway.apply(kind, uuid)
                val sameAccount = currentName() == askedAs
                when {
                    changed is ApiResult.Ok && sameAccount -> {
                        source = null
                        keptUpload = null
                        _state.update { it.copy(stage = ProfileImageStage.Saved, problem = null) }
                    }
                    changed is ApiResult.Err && sameAccount -> showProblem(problemFor(changed), onRequireLogin)
                }
                if (changed is ApiResult.Ok) gateway.refreshAccount()
            }
        }
    }

    fun discard() {
        if (_state.value.stage == ProfileImageStage.Uploading) return
        work?.cancel()
        source = null
        keptUpload = null
        _state.update { it.copy(stage = ProfileImageStage.Idle, preview = null, problem = null) }
    }

    fun dismissProblem() = _state.update { it.copy(problem = null) }

    private fun refit() {
        if (source == null) return
        keptUpload = null
        work?.cancel()
        _state.update { it.copy(stage = ProfileImageStage.Reading, preview = null) }
        work = viewModelScope.launch { fitAgain() }
    }

    private suspend fun fitAgain() {
        val picked = source ?: return
        val current = _state.value
        when (val fitted = fitter.fit(picked, current.kind, current.mode)) {
            is FitOutcome.Ok -> _state.update { it.copy(stage = ProfileImageStage.Preview, preview = fitted.image, problem = null) }
            FitOutcome.Unreadable -> {
                source = null
                fail(ProfileImageFailure.Unreadable)
            }
        }
    }

    private fun fail(failure: ProfileImageFailure, detail: String? = null) {
        _state.update { it.copy(stage = ProfileImageStage.Idle, preview = null, problem = ProfileImageProblem(failure, detail)) }
    }

    private fun currentName(): String? = (sessionManager.state.value as? SessionState.LoggedIn)?.username

    private fun forgetEverything() {
        work?.cancel()
        source = null
        keptUpload = null
        _state.update { it.copy(stage = ProfileImageStage.Idle, preview = null, problem = null) }
    }

    private fun problemFor(result: ApiResult.Err): ProfileImageProblem = when (val error = result.error) {
        is ApiError.Network -> ProfileImageProblem(ProfileImageFailure.Network)
        is ApiError.Server -> ProfileImageProblem(ProfileImageFailure.Server, result.detail)
        is ApiError.Decoding -> ProfileImageProblem(ProfileImageFailure.Unconfirmed)
        is ApiError.RateLimited -> ProfileImageProblem(ProfileImageFailure.RateLimited)
        ApiError.Unauthorized -> ProfileImageProblem(ProfileImageFailure.SessionExpired)
        is ApiError.Validation -> ProfileImageProblem(ProfileImageFailure.Rejected, error.detail.takeIf { it !in LocalMessages })
        else -> ProfileImageProblem(ProfileImageFailure.Rejected, result.detail)
    }

    private fun showProblem(problem: ProfileImageProblem, onRequireLogin: () -> Unit) {
        _state.update { it.copy(stage = ProfileImageStage.Preview, problem = problem) }
        if (problem.failure == ProfileImageFailure.SessionExpired) onRequireLogin()
    }
}
