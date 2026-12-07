package pl.hejtownik.android.mediasave

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream

internal const val GALLERY_FOLDER = "Hejtownik"

fun needsLegacyStoragePermission(sdk: Int = Build.VERSION.SDK_INT): Boolean = sdk < Build.VERSION_CODES.Q

fun hasLegacyStoragePermission(context: Context): Boolean =
    context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

class MediaStoreGallery(private val context: Context, private val sdk: Int = Build.VERSION.SDK_INT) : MediaGallery {

    override suspend fun create(name: String, mime: String, kind: MediaKind): GalleryEntry =
        if (sdk >= Build.VERSION_CODES.Q) createScoped(name, mime, kind) else createLegacy(name, mime, kind)

    private fun createScoped(name: String, mime: String, kind: MediaKind): GalleryEntry {
        val resolver = context.contentResolver
        val collection = if (kind == MediaKind.Image) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val root = if (kind == MediaKind.Image) Environment.DIRECTORY_PICTURES else Environment.DIRECTORY_MOVIES
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "$root/$GALLERY_FOLDER")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: throw MediaGalleryException("the gallery gave no entry")
        val output = try {
            resolver.openOutputStream(uri) ?: throw MediaGalleryException("the gallery gave no stream")
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw if (e is IOException) e else MediaGalleryException("the gallery stream failed", e)
        }
        return PendingEntry(
            output = output,
            address = uri.toString(),
            publish = { resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null) },
            remove = { resolver.delete(uri, null, null) },
        )
    }

    @Suppress("DEPRECATION")
    private fun createLegacy(name: String, mime: String, kind: MediaKind): GalleryEntry {
        val root = if (kind == MediaKind.Image) Environment.DIRECTORY_PICTURES else Environment.DIRECTORY_MOVIES
        val folder = File(Environment.getExternalStoragePublicDirectory(root), GALLERY_FOLDER)
        if (!folder.isDirectory && !folder.mkdirs()) throw MediaGalleryException("the folder cannot be made")
        val file = freeFile(folder, name)
        val stream = FileOutputStream(file)
        return object : GalleryEntry {
            override val output: OutputStream = stream

            override fun commit(): String {
                stream.close()
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
                    put(MediaStore.MediaColumns.MIME_TYPE, mime)
                    put(MediaStore.MediaColumns.DATA, file.absolutePath)
                }
                val collection: Uri = if (kind == MediaKind.Image) MediaStore.Images.Media.EXTERNAL_CONTENT_URI else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                return (context.contentResolver.insert(collection, values) ?: throw MediaGalleryException("the gallery gave no entry")).toString()
            }

            override fun abort() {
                runCatching { stream.close() }
                file.delete()
            }
        }
    }

    private fun freeFile(folder: File, name: String): File {
        val stem = name.substringBeforeLast('.')
        val extension = name.substringAfterLast('.', "")
        var candidate = File(folder, name)
        var n = 1
        while (candidate.exists()) candidate = File(folder, "$stem ($n).$extension").also { n++ }
        return candidate
    }
}

internal class PendingEntry(
    override val output: OutputStream,
    private val address: String,
    private val publish: () -> Int,
    private val remove: () -> Unit,
) : GalleryEntry {
    override fun commit(): String {
        output.close()
        if (publish() < 1) {
            runCatching { remove() }
            throw MediaGalleryException("the gallery did not publish the entry")
        }
        return address
    }

    override fun abort() {
        runCatching { output.close() }
        runCatching { remove() }
    }
}
