package pl.hejtownik.android.ui

import androidx.compose.ui.platform.UriHandler
import pl.hejtownik.android.nav.ContentNavigation
import pl.hejtownik.android.nav.cleanTagNameOrNull
import pl.hejtownik.android.nav.cleanUsernameOrNull
import pl.hejtownik.designsystem.markdown.HejtoLink
import pl.hejtownik.designsystem.markdown.openExternalUrl

fun UriHandler.openHejtoLink(
    link: HejtoLink,
    onOpenPost: (slug: String) -> Unit,
    onOpenProfile: (username: String) -> Unit,
    onOpenTag: (name: String) -> Unit,
): Boolean = when (link) {
    is HejtoLink.External -> openExternalUrl(link.url)
    is HejtoLink.Post -> {
        onOpenPost(link.slug)
        true
    }
    is HejtoLink.Mention -> cleanUsernameOrNull(link.username)?.let { name ->
        onOpenProfile(name)
        true
    } ?: false
    is HejtoLink.Tag -> cleanTagNameOrNull(link.tag)?.let { name ->
        onOpenTag(name)
        true
    } ?: false
}

fun UriHandler.openHejtoLink(link: HejtoLink, navigation: ContentNavigation): Boolean =
    openHejtoLink(link, navigation.openPost, navigation.openProfile, navigation.openTag)
