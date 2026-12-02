package pl.hejtownik.designsystem.component

import androidx.compose.runtime.staticCompositionLocalOf

sealed interface MediaUi {

    val key: String

    data class UploadedVideo(
        override val key: String,
        val videoUrl: String,
        val thumbnailUrl: String?,
    ) : MediaUi

    data class LinkPreview(
        override val key: String,
        val url: String,
        val host: String,
        val site: String?,
        val title: String?,
        val description: String?,
        val imageUrl: String?,
        val faviconUrl: String?,
        val showPlayBadge: Boolean,
        val otherSiteImageUrl: String? = null,
        val otherSiteFaviconUrl: String? = null,
    ) : MediaUi
}

fun previewSpokenName(title: String?, host: String, separator: String): String {
    val name = title?.trim()?.takeIf { it.isNotEmpty() } ?: return host
    return name + separator + host
}

fun previewSourceLabel(site: String?, host: String, separator: String): String {
    val name = site?.trim()?.takeIf { it.isNotEmpty() && !it.equals(host, ignoreCase = true) }
    return if (name == null) host else name + separator + host
}

internal const val DefaultLoadPreviewsFromOtherSites = false

val LocalLoadPreviewsFromOtherSites = staticCompositionLocalOf { DefaultLoadPreviewsFromOtherSites }

fun previewPictureUrl(trusted: String?, otherSite: String?, otherSitesAllowed: Boolean): String? =
    trusted?.takeIf { it.isNotBlank() } ?: otherSite?.takeIf { otherSitesAllowed && it.isNotBlank() }
