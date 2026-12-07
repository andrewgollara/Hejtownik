package pl.hejtownik.android.mediasave

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

internal const val SAVED_MEDIA_URI_PREFIX = "content://media/"

fun isOpenableSavedMedia(uri: String, mime: String): Boolean =
    uri.startsWith(SAVED_MEDIA_URI_PREFIX) && (mime.startsWith("image/") || mime.startsWith("video/"))

fun openSavedMedia(context: Context, uri: String, mime: String) {
    if (!isOpenableSavedMedia(uri, mime)) return
    val view = Intent(Intent.ACTION_VIEW)
        .setDataAndType(Uri.parse(uri), mime)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(view)
    } catch (_: ActivityNotFoundException) {

    }
}
