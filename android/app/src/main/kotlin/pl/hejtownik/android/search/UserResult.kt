package pl.hejtownik.android.search

import androidx.compose.runtime.Immutable
import pl.hejtownik.android.feed.httpsOrNull
import pl.hejtownik.core.link.isHejtoHttpsUrl
import pl.hejtownik.core.model.UserProfile
import pl.hejtownik.core.model.UserSummary
import pl.hejtownik.designsystem.text.cleanExcerpt

private const val AVATAR_MIN_WIDTH = 150

internal const val RESULT_DESCRIPTION_MAX_CHARS = 140

private val RankColor = Regex("^#[0-9a-fA-F]{6}$")

@Immutable
data class UserResultUi(
    val username: String,
    val avatarUrl: String?,
    val rank: String?,
    val rankColorHex: String?,
    val verified: Boolean,
    val sponsor: Boolean,
    val exSponsor: Boolean,
    val description: String?,
    val postCount: Int,
)

fun UserProfile.toUserResult(): UserResultUi = UserResultUi(
    username = username,
    avatarUrl = avatar?.bestFor(AVATAR_MIN_WIDTH)?.takeIf(::isHejtoHttpsUrl)?.httpsOrNull(),
    rank = rank?.trim()?.takeIf { it.isNotEmpty() },
    rankColorHex = rankColor?.takeIf { RankColor.matches(it) },
    verified = verified,
    sponsor = sponsor,
    exSponsor = exSponsor,
    description = description?.let { cleanExcerpt(it).trim() }?.takeIf { it.isNotEmpty() }?.let(::clip),
    postCount = numPosts,
)

private fun clip(text: String): String =
    if (text.length <= RESULT_DESCRIPTION_MAX_CHARS) text else text.take(RESULT_DESCRIPTION_MAX_CHARS - 1).trimEnd() + "…"

fun UserSummary.toUserResult(): UserResultUi = UserResultUi(
    username = username,
    avatarUrl = avatar?.bestFor(AVATAR_MIN_WIDTH)?.takeIf(::isHejtoHttpsUrl)?.httpsOrNull(),
    rank = rank?.trim()?.takeIf { it.isNotEmpty() },
    rankColorHex = rankColor?.takeIf { RankColor.matches(it) },
    verified = verified,
    sponsor = sponsor,
    exSponsor = exSponsor,
    description = null,
    postCount = 0,
)
