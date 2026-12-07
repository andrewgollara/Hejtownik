package pl.hejtownik.android.media

import pl.hejtownik.core.api.PrivacySignals
import pl.hejtownik.core.link.EmbedProvider
import pl.hejtownik.core.link.EmbedSpec

sealed interface EmbedNavigation {

    data object Allow : EmbedNavigation

    data class OpenExternally(val url: String) : EmbedNavigation

    data object Ignore : EmbedNavigation
}

fun EmbedNavigation.cancelsLoad(): Boolean = this != EmbedNavigation.Allow

fun embedNavigationFor(
    spec: EmbedSpec,
    url: String,
    hasGesture: Boolean,
    isMainFrame: Boolean = true,
    isRedirect: Boolean = false,
): EmbedNavigation = when {
    spec.allowsNavigationTo(url) -> EmbedNavigation.Allow
    isMainFrame && !isRedirect && hasGesture && isWebAddress(url) -> EmbedNavigation.OpenExternally(url)
    else -> EmbedNavigation.Ignore
}

private fun isWebAddress(url: String): Boolean {
    val rest = when {
        url.startsWith("https://", ignoreCase = true) -> url.substring(8)
        url.startsWith("http://", ignoreCase = true) -> url.substring(7)
        else -> return false
    }
    return rest.isNotEmpty()
}

fun embedRequestHeaders(provider: EmbedProvider): Map<String, String> = when (provider) {
    EmbedProvider.YouTube -> mapOf("Referer" to "https://pl.hejtownik.app") + PrivacySignals.headers
    EmbedProvider.Streamable, EmbedProvider.TikTok, EmbedProvider.Vimeo -> PrivacySignals.headers
}
