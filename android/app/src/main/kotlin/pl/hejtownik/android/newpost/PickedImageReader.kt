package pl.hejtownik.android.newpost

class PickedImage(val bytes: ByteArray, val filename: String, val mime: String)

sealed interface ImageReadResult {
    class Ok(val image: PickedImage) : ImageReadResult

    data object Unreadable : ImageReadResult

    data object TooLarge : ImageReadResult
}

interface PickedImageReader {
    suspend fun read(uri: String): ImageReadResult
}
