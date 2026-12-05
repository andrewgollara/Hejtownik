package pl.hejtownik.android.messages

import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.model.UploadedImage

fun interface ImageUploader {
    suspend fun upload(bytes: ByteArray, filename: String, mime: String): ApiResult<UploadedImage>
}
