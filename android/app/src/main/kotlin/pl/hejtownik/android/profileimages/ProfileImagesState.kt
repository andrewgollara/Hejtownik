package pl.hejtownik.android.profileimages

enum class ProfileImageStage { Idle, Reading, Preview, Uploading, Saved }

enum class ProfileImageFailure {
    UnsupportedType,
    Unreadable,
    TooLarge,
    Network,
    Server,
    Rejected,
    RateLimited,
    Unconfirmed,
    SessionExpired,
}

class ProfileImageProblem(val failure: ProfileImageFailure, val detail: String? = null) {
    override fun toString(): String = "ProfileImageProblem($failure)"
}

data class ProfileImagesState(
    val kind: ProfileImageKind = ProfileImageKind.Avatar,
    val mode: FitMode = FitMode.Crop,
    val stage: ProfileImageStage = ProfileImageStage.Idle,
    val preview: FittedImage? = null,
    val problem: ProfileImageProblem? = null,
) {
    val canConfirm: Boolean get() = stage == ProfileImageStage.Preview && preview != null
    val busy: Boolean get() = stage == ProfileImageStage.Reading || stage == ProfileImageStage.Uploading
}
