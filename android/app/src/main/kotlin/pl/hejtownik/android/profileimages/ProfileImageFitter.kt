package pl.hejtownik.android.profileimages

import pl.hejtownik.android.newpost.PickedImage

class FittedImage(val bytes: ByteArray, val filename: String, val mime: String, val width: Int, val height: Int) {
    override fun toString(): String = "FittedImage(${width}x$height, $mime)"
}

sealed interface FitOutcome {
    class Ok(val image: FittedImage) : FitOutcome

    data object Unreadable : FitOutcome
}

interface ProfileImageFitter {
    suspend fun fit(source: PickedImage, kind: ProfileImageKind, mode: FitMode): FitOutcome
}
