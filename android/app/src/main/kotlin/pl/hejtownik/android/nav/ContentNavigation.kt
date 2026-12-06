package pl.hejtownik.android.nav

import androidx.compose.runtime.Immutable

@Immutable
class ContentNavigation(
    val openPost: (slug: String) -> Unit,

    val openPostFromNotification: (slug: String) -> Unit,
    val openProfile: (username: String) -> Unit,
    val openTag: (name: String) -> Unit,

    val openCommunity: (slug: String) -> Unit = {},

    val openReactions: (ReactionTarget) -> Unit = {},

    val openSummon: (pl.hejtownik.android.summon.SummonRequest) -> Unit = {},
) {
    companion object {

        val None = ContentNavigation(openPost = {}, openPostFromNotification = {}, openProfile = {}, openTag = {})
    }
}
