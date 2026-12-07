package pl.hejtownik.android.mediasave

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import pl.hejtownik.android.image.isHttpsImageModel
import pl.hejtownik.core.link.isHejtoHttpsUrl
import pl.hejtownik.core.link.isPublicHttpsImage
import java.io.IOException
import java.io.OutputStream

const val IMAGE_SAVE_MAX_BYTES: Long = 25L * 1024 * 1024

const val VIDEO_SAVE_MAX_BYTES: Long = 150L * 1024 * 1024

enum class MediaKind { Image, Video }

class SaveRequest internal constructor(val url: String, val kind: MediaKind)

fun saveRequestOrNull(url: String, kind: MediaKind): SaveRequest? =
    if (isHttpsImageModel(url) && isHejtoHttpsUrl(url) && isPublicHttpsImage(url)) SaveRequest(url, kind) else null

private val ImageTypes = mapOf(
    "image/jpeg" to "jpg", "image/jpg" to "jpg", "image/png" to "png", "image/gif" to "gif", "image/webp" to "webp", "image/avif" to "avif",
)
private val VideoTypes = mapOf("video/mp4" to "mp4", "video/webm" to "webm", "video/quicktime" to "mov")
private val ExtensionTypes = mapOf(
    "jpg" to "image/jpeg", "jpeg" to "image/jpeg", "png" to "image/png", "gif" to "image/gif", "webp" to "image/webp", "avif" to "image/avif",
    "mp4" to "video/mp4", "webm" to "video/webm", "mov" to "video/quicktime",
)

private fun typesOf(kind: MediaKind) = if (kind == MediaKind.Image) ImageTypes else VideoTypes

internal fun savableMime(kind: MediaKind, contentType: String?, url: String): String? {
    val declared = contentType?.substringBefore(';')?.trim()?.lowercase()
    if (declared != null && declared in typesOf(kind)) return if (declared == "image/jpg") "image/jpeg" else declared
    if (declared != null && declared != "application/octet-stream" && declared != "binary/octet-stream") return null
    val extension = url.substringBefore('#').substringBefore('?').substringAfterLast('/').substringAfterLast('.', "").lowercase()
    return ExtensionTypes[extension]?.takeIf { it in typesOf(kind) }
}

fun mediaFileName(url: String, mime: String): String {
    val segment = url.substringBefore('#').substringBefore('?').substringAfterLast('/')
    val id = segment.substringBeforeLast('.').filter { it.isLetterOrDigit() && it.code < 128 || it == '_' || it == '-' }.take(80)
    val extension = (ImageTypes + VideoTypes)[mime] ?: "bin"
    return if (id.isEmpty()) "hejto.$extension" else "hejto-$id.$extension"
}

enum class MediaFetchProblem { Network, NotFound, Refused, TooLarge }

class MediaFetchException(val problem: MediaFetchProblem, cause: Throwable? = null) : IOException(problem.name, cause)

class MediaGalleryException(message: String, cause: Throwable? = null) : IOException(message, cause)

private class SaveWriteException(cause: Throwable) : IOException("write failed", cause)

interface MediaBody {
    val contentType: String?
    val contentLength: Long?
    suspend fun read(buffer: ByteArray): Int
}

interface MediaFetcher {
    suspend fun <T> open(url: String, block: suspend (MediaBody) -> T): T
}

interface GalleryEntry {
    val output: OutputStream
    fun commit(): String
    fun abort()
}

interface MediaGallery {
    suspend fun create(name: String, mime: String, kind: MediaKind): GalleryEntry
}

enum class SaveFailure { Refused, Network, NotFound, TooLarge, BadType, Storage, Write, PermissionDenied }

sealed interface SaveResult {
    data class Saved(val uri: String, val mime: String, val name: String) : SaveResult
    data class Failed(val reason: SaveFailure) : SaveResult
}

class MediaSaver(
    private val fetcher: MediaFetcher,
    private val gallery: MediaGallery,
    private val imageMaxBytes: Long = IMAGE_SAVE_MAX_BYTES,
    private val videoMaxBytes: Long = VIDEO_SAVE_MAX_BYTES,
    private val io: CoroutineDispatcher? = null,
) {
    suspend fun save(request: SaveRequest, onProgress: (done: Long, total: Long?) -> Unit): SaveResult {
        val run: suspend () -> SaveResult = { copy(request, onProgress) }
        return if (io != null) withContext(io) { run() } else run()
    }

    private suspend fun copy(request: SaveRequest, onProgress: (Long, Long?) -> Unit): SaveResult {
        val cap = if (request.kind == MediaKind.Image) imageMaxBytes else videoMaxBytes
        var entry: GalleryEntry? = null
        try {
            return fetcher.open(request.url) { body ->
                val mime = savableMime(request.kind, body.contentType, request.url) ?: return@open SaveResult.Failed(SaveFailure.BadType)
                val declared = body.contentLength
                if (declared != null && declared > cap) return@open SaveResult.Failed(SaveFailure.TooLarge)
                val name = mediaFileName(request.url, mime)
                val created = try {
                    gallery.create(name, mime, request.kind)
                } catch (e: IOException) {
                    return@open SaveResult.Failed(SaveFailure.Storage)
                } catch (e: SecurityException) {
                    return@open SaveResult.Failed(SaveFailure.Storage)
                }
                entry = created
                val buffer = ByteArray(COPY_BUFFER)
                var done = 0L
                onProgress(0L, declared)
                while (true) {
                    val n = body.read(buffer)
                    if (n < 0) break
                    done += n
                    if (done > cap) throw MediaFetchException(MediaFetchProblem.TooLarge)
                    try {
                        created.output.write(buffer, 0, n)
                    } catch (e: IOException) {
                        throw SaveWriteException(e)
                    }
                    onProgress(done, declared)
                }
                val uri = try {
                    created.commit()
                } catch (e: MediaGalleryException) {
                    throw e
                } catch (e: IOException) {
                    throw SaveWriteException(e)
                }
                entry = null
                SaveResult.Saved(uri, mime, name)
            }
        } catch (e: CancellationException) {
            discard(entry)
            throw e
        } catch (e: MediaFetchException) {
            discard(entry)
            return SaveResult.Failed(e.problem.toFailure())
        } catch (e: MediaGalleryException) {
            discard(entry)
            return SaveResult.Failed(SaveFailure.Storage)
        } catch (e: SaveWriteException) {
            discard(entry)
            return SaveResult.Failed(SaveFailure.Write)
        } catch (e: IOException) {
            discard(entry)
            return SaveResult.Failed(SaveFailure.Network)
        } catch (e: SecurityException) {
            discard(entry)
            return SaveResult.Failed(SaveFailure.Storage)
        } catch (e: Throwable) {

            discard(entry)
            throw e
        }
    }

    private suspend fun discard(entry: GalleryEntry?) {
        if (entry == null) return
        withContext(NonCancellable) { runCatching { entry.abort() } }
    }

    private fun MediaFetchProblem.toFailure() = when (this) {
        MediaFetchProblem.Network -> SaveFailure.Network
        MediaFetchProblem.NotFound -> SaveFailure.NotFound
        MediaFetchProblem.Refused -> SaveFailure.Refused
        MediaFetchProblem.TooLarge -> SaveFailure.TooLarge
    }

    private companion object {
        const val COPY_BUFFER = 16 * 1024
    }
}
