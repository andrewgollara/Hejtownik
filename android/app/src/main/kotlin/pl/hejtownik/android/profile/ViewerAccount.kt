package pl.hejtownik.android.profile

import pl.hejtownik.core.model.Account
import pl.hejtownik.core.model.ModeratorLevel

data class ViewerAccount(
    val username: String,
    val avatarUrl: String?,
    val backgroundUrl: String?,
    val userbarUrl: String? = null,
    val rank: String?,
    val rankColorHex: String?,
    val verified: Boolean,
    val sponsor: Boolean,
    val exSponsor: Boolean,
    val moderatorLevel: ModeratorLevel = ModeratorLevel.User,
)

fun Account.toViewerAccount(): ViewerAccount = ViewerAccount(
    username = username,
    avatarUrl = avatar?.bestFor(AVATAR_MIN_WIDTH)?.hejtoImageOrNull(),
    backgroundUrl = background?.bestFor(BACKGROUND_MIN_WIDTH)?.hejtoImageOrNull(),
    userbarUrl = userbar?.bestFor(USERBAR_MIN_WIDTH)?.hejtoImageOrNull(),
    rank = rank.cleanedOrNull()?.let { clipText(it, RANK_MAX_CHARS) },
    rankColorHex = rankColor?.takeIf { RankColor.matches(it) },
    verified = verified,
    sponsor = sponsor,
    exSponsor = exSponsor,
    moderatorLevel = moderatorLevel,
)
