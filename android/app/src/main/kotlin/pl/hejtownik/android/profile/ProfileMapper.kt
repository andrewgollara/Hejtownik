package pl.hejtownik.android.profile

import pl.hejtownik.android.feed.httpsOrNull
import pl.hejtownik.core.link.isHejtoHttpsUrl
import pl.hejtownik.core.model.Account
import pl.hejtownik.core.model.UserAchievement
import pl.hejtownik.core.model.UserProfile
import pl.hejtownik.core.model.UserStats
import pl.hejtownik.core.repo.USER_NOTE_MAX_LENGTH
import pl.hejtownik.designsystem.text.cleanExcerpt
import java.time.Instant
import java.time.ZoneId
import kotlin.time.Instant as KotlinInstant

internal const val AVATAR_MIN_WIDTH = 250

internal const val BACKGROUND_MIN_WIDTH = 1000

private const val ICON_MIN_WIDTH = 100

private const val USERBAR_MIN_WIDTH = 1000

internal const val ACHIEVEMENT_NAME_MAX_CHARS = 60

internal const val ACHIEVEMENT_DESCRIPTION_MAX_CHARS = 300

internal const val DESCRIPTION_MAX_CHARS = 600

internal const val RANK_MAX_CHARS = 40

internal const val CITY_MAX_CHARS = 60

internal const val NOTE_MAX_CHARS = USER_NOTE_MAX_LENGTH * 2

data class ProfileHeaderUi(
    val username: String,
    val avatarUrl: String?,
    val rank: String?,
    val rankColorHex: String?,
    val verified: Boolean,
    val sponsor: Boolean,
    val exSponsor: Boolean,
    val memberSince: MemberSince?,
    val description: String?,
    val city: String?,
    val postCount: Int,
    val commentCount: Int,
    val stats: ProfileStatsUi?,
    val backgroundUrl: String? = null,
    val userbarUrl: String? = null,
    val achievements: List<AchievementUi> = emptyList(),
    val rankProgress: RankProgressUi? = null,
    val note: String? = null,

    val status: pl.hejtownik.core.model.UserStatus = pl.hejtownik.core.model.UserStatus.Normal,
) {

    val isDeleted: Boolean get() = status == pl.hejtownik.core.model.UserStatus.Deleted

    override fun toString(): String = "ProfileHeaderUi(username=$username, noteLength=${note?.length})"
}

data class AchievementUi(
    val slug: String,
    val name: String,
    val description: String?,
    val iconUrl: String?,
    val count: Int,
    val earned: List<CalendarDate>,
)

data class CalendarDate(val year: Int, val month: Int, val day: Int)

data class RankProgressUi(val nextRank: String?, val nextRankColorHex: String?, val percent: Int?)

data class MemberSince(val year: Int, val month: Int)

data class ProfileStatsUi(val day: ActivityUi?, val week: ActivityUi?, val month: ActivityUi?)

data class ActivityUi(val posts: Int, val comments: Int, val likesReceived: Int)

internal val RankColor = Regex("^#[0-9a-fA-F]{6}$")

fun UserProfile.toHeaderUi(zone: ZoneId, account: Account? = null): ProfileHeaderUi = ProfileHeaderUi(
    username = username,
    avatarUrl = avatar?.bestFor(AVATAR_MIN_WIDTH)?.hejtoImageOrNull(),
    rank = rank.cleanedOrNull()?.let { clipText(it, RANK_MAX_CHARS) },
    rankColorHex = rankColor?.takeIf { RankColor.matches(it) },
    verified = verified,
    sponsor = sponsor,
    exSponsor = exSponsor,
    memberSince = createdAt?.let { memberSince(it, zone) },
    description = description.cleanedOrNull()?.let { clipText(it, DESCRIPTION_MAX_CHARS) },
    city = city.cleanedOrNull()?.let { clipText(it, CITY_MAX_CHARS) },
    postCount = numPosts,
    commentCount = numComments,
    stats = listOf(lastDayStats, lastWeekStats, lastMonthStats).takeIf { periods -> periods.any { it != null } }
        ?.let { (day, week, month) -> ProfileStatsUi(day?.toActivity(), week?.toActivity(), month?.toActivity()) },
    backgroundUrl = background?.bestFor(BACKGROUND_MIN_WIDTH)?.hejtoImageOrNull(),
    userbarUrl = (userbar ?: account?.userbar)?.bestFor(USERBAR_MIN_WIDTH)?.hejtoImageOrNull(),
    achievements = achievements.toAchievementsUi(zone),
    rankProgress = account?.toRankProgress(),
    note = userNote?.content?.trim()?.takeIf { it.isNotEmpty() }?.let { clipText(it, NOTE_MAX_CHARS) },
    status = pl.hejtownik.core.model.UserStatus.fromWire(status),
)

internal fun String.hejtoImageOrNull(): String? = takeIf(::isHejtoHttpsUrl)?.httpsOrNull()

private fun UserStats.toActivity() = ActivityUi(
    posts = numPosts,
    comments = numComments,
    likesReceived = numPostsLikesReceived + numCommentsLikesReceived,
)

private class AchievementGroup(val ui: AchievementUi, val latest: KotlinInstant?)

private fun List<UserAchievement>.toAchievementsUi(zone: ZoneId): List<AchievementUi> {
    val bySlug = LinkedHashMap<String, MutableList<UserAchievement>>()
    for (entry in this) {
        if (entry.achievement.name.cleanedOrNull() == null) continue
        bySlug.getOrPut(entry.achievement.slug) { mutableListOf() } += entry
    }
    val groups = bySlug.values.map { entries ->
        val badge = entries.first().achievement
        val dates = entries.mapNotNull { it.earnedAt }.sortedDescending()
        AchievementGroup(
            ui = AchievementUi(
                slug = badge.slug,
                name = clipText(checkNotNull(badge.name.cleanedOrNull()), ACHIEVEMENT_NAME_MAX_CHARS),
                description = badge.description.cleanedOrNull()?.let { clipText(it, ACHIEVEMENT_DESCRIPTION_MAX_CHARS) },
                iconUrl = badge.icon?.bestFor(ICON_MIN_WIDTH)?.hejtoImageOrNull(),
                count = entries.size,
                earned = dates.map { calendarDate(it, zone) },
            ),
            latest = dates.firstOrNull(),
        )
    }

    return groups.sortedWith(compareByDescending<AchievementGroup> { it.latest != null }.thenByDescending { it.latest }).map { it.ui }
}

private fun Account.toRankProgress(): RankProgressUi? {
    val next = nextRank.cleanedOrNull()?.let { clipText(it, RANK_MAX_CHARS) }
    val percent = parseProgressPercent(rankProgress)
    if (next == null && percent == null) return null
    return RankProgressUi(nextRank = next, nextRankColorHex = nextRankColor?.takeIf { RankColor.matches(it) }, percent = percent)
}

internal fun parseProgressPercent(raw: String?): Int? {
    val text = raw?.trim()?.removeSuffix("%")?.trim()?.replace(',', '.')?.takeIf { it.isNotEmpty() } ?: return null
    val number = text.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 } ?: return null
    val percent = if (number <= 1.0 && '.' in text) number * 100.0 else number
    return if (percent > 100.0) null else Math.round(percent).toInt()
}

internal fun String?.cleanedOrNull(): String? = this?.let { cleanExcerpt(it).trim() }?.takeIf { it.isNotEmpty() }

internal fun clipText(text: String, max: Int): String {
    if (text.length <= max) return text
    val cut = text.take(max).trimEnd()

    return (if (cut.last().isHighSurrogate()) cut.dropLast(1) else cut) + "…"
}

private fun calendarDate(instant: KotlinInstant, zone: ZoneId): CalendarDate {
    val date = Instant.ofEpochMilli(instant.toEpochMilliseconds()).atZone(zone).toLocalDate()
    return CalendarDate(year = date.year, month = date.monthValue, day = date.dayOfMonth)
}

private fun memberSince(createdAt: KotlinInstant, zone: ZoneId): MemberSince {
    val date = Instant.ofEpochMilli(createdAt.toEpochMilliseconds()).atZone(zone).toLocalDate()
    return MemberSince(year = date.year, month = date.monthValue)
}
