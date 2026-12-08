package pl.hejtownik.android.image

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pl.hejtownik.android.newpost.ImageReadResult
import pl.hejtownik.android.newpost.PickedImage
import pl.hejtownik.android.newpost.PickedImageReader
import java.io.ByteArrayOutputStream
import java.io.IOException

const val MAX_PICKED_IMAGE_BYTES = 20 * 1024 * 1024

private const val MAX_FILENAME_LENGTH = 100

private val ExtensionByMime = mapOf(
    "image/jpeg" to "jpg",
    "image/jpg" to "jpg",
    "image/png" to "png",
    "image/webp" to "webp",
    "image/gif" to "gif",
    "image/heic" to "heic",
    "image/heif" to "heif",
    "image/avif" to "avif",
)

fun sniffImageMime(bytes: ByteArray): String? {
    fun at(offset: Int, text: String) = bytes.size >= offset + text.length && text.indices.all { bytes[offset + it] == text[it].code.toByte() }
    return when {
        bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte() -> "image/jpeg"
        bytes.size >= 8 && bytes[0] == 0x89.toByte() && at(1, "PNG") && bytes[4] == 0x0D.toByte() && bytes[5] == 0x0A.toByte() && bytes[6] == 0x1A.toByte() && bytes[7] == 0x0A.toByte() -> "image/png"
        at(0, "GIF87a") || at(0, "GIF89a") -> "image/gif"
        at(0, "RIFF") && at(8, "WEBP") -> "image/webp"
        else -> null
    }
}

fun uploadFilename(displayName: String?, mime: String, number: Int): String {
    val extension = ExtensionByMime[mime.trim().lowercase()]
    val base = displayName.orEmpty()
        .substringAfterLast('/')
        .substringAfterLast('\\')
        .filterNot { it.isISOControl() }
        .trim()
    val named = base.ifEmpty { "zdjecie-$number" }
    val withExtension = if ('.' in named.trimEnd('.').drop(1) || extension == null) named else "$named.$extension"
    if (withExtension.length <= MAX_FILENAME_LENGTH) return withExtension

    val dot = withExtension.lastIndexOf('.')
    val tail = if (dot > 0 && withExtension.length - dot <= 8) withExtension.substring(dot) else ""
    return withExtension.take(MAX_FILENAME_LENGTH - tail.length) + tail
}

class ContentResolverImageReader(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : PickedImageReader {

    private val resolver: ContentResolver = context.applicationContext.contentResolver
    private var counter = 0

    override suspend fun read(uri: String): ImageReadResult = withContext(ioDispatcher) {
        if (!isPickedImageModel(uri)) return@withContext ImageReadResult.Unreadable
        try {
            val parsed = Uri.parse(uri)
            val declared = resolver.getType(parsed)?.lowercase()
            if (declared != null && !declared.startsWith("image/")) return@withContext ImageReadResult.Unreadable
            val name = displayName(parsed)
            val bytes = resolver.openInputStream(parsed)?.use { input ->
                val buffer = ByteArrayOutputStream()
                val chunk = ByteArray(CHUNK)
                while (true) {
                    val count = input.read(chunk)
                    if (count < 0) break
                    if (buffer.size() + count > MAX_PICKED_IMAGE_BYTES) return@withContext ImageReadResult.TooLarge
                    buffer.write(chunk, 0, count)
                }
                buffer.toByteArray()
            } ?: return@withContext ImageReadResult.Unreadable
            if (bytes.isEmpty()) return@withContext ImageReadResult.Unreadable

            val mime = declared ?: sniffImageMime(bytes) ?: return@withContext ImageReadResult.Unreadable
            ImageReadResult.Ok(PickedImage(bytes = bytes, filename = uploadFilename(name, mime, ++counter), mime = mime))
        } catch (e: IOException) {
            ImageReadResult.Unreadable
        } catch (e: SecurityException) {
            ImageReadResult.Unreadable
        } catch (e: IllegalArgumentException) {
            ImageReadResult.Unreadable
        }
    }

    private fun displayName(uri: Uri): String? =
        try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        } catch (e: SecurityException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }

    private companion object {
        const val CHUNK = 64 * 1024
    }
}
