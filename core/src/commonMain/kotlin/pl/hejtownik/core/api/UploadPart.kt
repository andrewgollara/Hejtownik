package pl.hejtownik.core.api

import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders

class UploadPart(
    val fieldName: String,
    val filename: String,
    val contentType: ContentType,
    val bytes: ByteArray,
) {
    override fun toString(): String = "UploadPart(field=$fieldName, ${bytes.size} bytes)"

    internal fun toContent(): MultiPartFormDataContent = MultiPartFormDataContent(
        formData {
            append(
                key = fieldName,
                value = bytes,
                headers = Headers.build {
                    append(HttpHeaders.ContentType, contentType.toString())
                    append(HttpHeaders.ContentDisposition, "filename=\"${safeFilename(filename)}\"")
                },
            )
        },
    )

    internal companion object {
        const val MAX_FILENAME_CHARS = 100

        fun safeFilename(raw: String): String {
            val cleaned = raw
                .map { if (it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '.' || it == '-' || it == '_') it else '_' }
                .joinToString("")
                .replace(Regex("\\.{2,}"), "_")
                .trimStart('.')
                .take(MAX_FILENAME_CHARS)
            return cleaned.takeIf { it.isNotBlank() && it.any { c -> c != '_' } } ?: "upload"
        }
    }
}
