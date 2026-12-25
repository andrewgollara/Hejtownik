package pl.hejtownik.designsystem.markdown

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.compose.ui.platform.UriHandler

private val OpenableSchemes = setOf("http", "https", "mailto")

private val SchemePrefix = Regex("""^([A-Za-z][A-Za-z0-9+.-]*):""")

fun safeExternalUrlOrNull(raw: String): String? {
    val url = raw.trim { it.isWhitespace() || it.isISOControl() }
    if (url.isEmpty() || url.any { it.isWhitespace() || it.isISOControl() || it.category == CharCategory.FORMAT }) return null
    val scheme = SchemePrefix.find(url)?.groupValues?.get(1)?.lowercase() ?: return null
    if (scheme !in OpenableSchemes) return null
    val rest = url.substring(scheme.length + 1)
    val valid = when (scheme) {
        "mailto" -> rest.isNotEmpty()
        else -> hasHost(rest)
    }
    return if (valid) scheme + ":" + rest else null
}

private fun hasHost(rest: String): Boolean {
    if (!rest.startsWith("//")) return false
    val authority = rest.substring(2).takeWhile { it != '/' && it != '?' && it != '#' }
    if ('@' in authority || '\\' in authority) return false
    val host = if (authority.startsWith("[")) {
        authority.removePrefix("[").substringBefore(']')
    } else {
        authority.substringBefore(':')
    }
    return host.isNotEmpty()
}

fun UriHandler.openExternalUrl(raw: String): Boolean {
    val url = safeExternalUrlOrNull(raw) ?: return false
    return try {
        openUri(url)
        true
    } catch (e: IllegalArgumentException) {
        false
    } catch (e: ActivityNotFoundException) {
        false
    }
}

private const val HEJTO_POST_URL = "https://www.hejto.pl/wpis/"

fun hejtoPostUrl(slug: String): String? = if (isPlainSlug(slug)) HEJTO_POST_URL + slug else null

fun Context.shareText(text: String, chooserTitle: String?): Boolean = startSharing(text, chooserTitle, ::shareChooser)

private fun shareChooser(text: String, chooserTitle: String?): Intent {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    return Intent.createChooser(send, chooserTitle)
}

internal fun Context.startSharing(text: String, chooserTitle: String?, chooserFor: (String, String?) -> Intent): Boolean {
    if (text.isBlank()) return false
    val chooser = chooserFor(text, chooserTitle)

    if (this !is Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return try {
        startActivity(chooser)
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }
}

const val CUSTOM_TAB_SESSION_EXTRA = "android.support.customtabs.extra.SESSION"

fun customTabIntent(url: String): Intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
    addCategory(Intent.CATEGORY_BROWSABLE)
    putExtras(Bundle().apply { putBinder(CUSTOM_TAB_SESSION_EXTRA, null) })
}

fun Context.openCustomTab(raw: String): Boolean = startCustomTab(raw, ::customTabIntent)

internal fun Context.startCustomTab(raw: String, intentFor: (String) -> Intent): Boolean {
    val url = safeExternalUrlOrNull(raw)?.takeIf { it.startsWith("https://") } ?: return false
    val intent = intentFor(url)
    if (this !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return try {
        startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }
}
