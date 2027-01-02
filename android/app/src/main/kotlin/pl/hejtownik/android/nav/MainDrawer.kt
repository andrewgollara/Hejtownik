package pl.hejtownik.android.nav

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.navigation3.runtime.NavKey
import pl.hejtownik.android.R
import pl.hejtownik.android.feed.FeedTypeFilter
import pl.hejtownik.android.feed.FeedView

@Immutable
sealed interface DrawerTarget {
    data class FeedViewOf(val view: FeedView, val typeFilter: FeedTypeFilter? = null) : DrawerTarget

    data object Search : DrawerTarget

    data object Videos : DrawerTarget

    data object Tinder : DrawerTarget

    data object Quests : DrawerTarget

    data object Drafts : DrawerTarget

    data object HejtoStats : DrawerTarget

    data object UsersDirectory : DrawerTarget

    data object Communities : DrawerTarget

    data object CommandCenter : DrawerTarget

    data object Reports : DrawerTarget

    data object ChristmasGift : DrawerTarget

    data object Notifications : DrawerTarget

    data object Messages : DrawerTarget

    data object Profile : DrawerTarget

    data object Settings : DrawerTarget

    data object About : DrawerTarget
}

sealed interface TypeRequest {
    data object UseAccountDefault : TypeRequest

    data class Pick(val filter: FeedTypeFilter) : TypeRequest
}

data class FeedRequest(val view: FeedView, val type: TypeRequest = TypeRequest.UseAccountDefault) {
    val pickedType: FeedTypeFilter? get() = (type as? TypeRequest.Pick)?.filter
}

val DrawerLinks: DrawerTarget.FeedViewOf = DrawerTarget.FeedViewOf(FeedView.Homepage, FeedTypeFilter.Link)

enum class DrawerIcon { Person, Messages, Notifications, Saved, Followed, Search, Link, Video, Settings, Info, Users, Reports, Gift, Communities, Tinder, Quests, Stats, Dashboard, Drafts }

enum class DrawerBadge { Notifications, Messages, Pending }

@Immutable
data class DrawerCounts(val notifications: Int = 0, val messages: Int = 0, val pending: Int = 0) {
    fun of(badge: DrawerBadge): Int = when (badge) {
        DrawerBadge.Notifications -> notifications
        DrawerBadge.Messages -> messages
        DrawerBadge.Pending -> pending
    }
}

@Immutable
data class DrawerEntry(
    val target: DrawerTarget,
    @StringRes val label: Int,
    val icon: DrawerIcon,
    val badge: DrawerBadge? = null,
)

@Immutable
data class DrawerSection(@StringRes val title: Int, val entries: List<DrawerEntry>)

val drawerSections: List<DrawerSection> = listOf(
    DrawerSection(
        R.string.drawer_section_my,
        listOf(
            DrawerEntry(DrawerTarget.Profile, R.string.title_profile, DrawerIcon.Person),
            DrawerEntry(DrawerTarget.Messages, R.string.title_messages, DrawerIcon.Messages, badge = DrawerBadge.Messages),
            DrawerEntry(DrawerTarget.Notifications, R.string.title_notifications, DrawerIcon.Notifications, badge = DrawerBadge.Notifications),
            DrawerEntry(DrawerTarget.Quests, R.string.drawer_quests, DrawerIcon.Quests),
            DrawerEntry(DrawerTarget.FeedViewOf(FeedView.Saved), R.string.feed_view_saved, DrawerIcon.Saved),
            DrawerEntry(DrawerTarget.FeedViewOf(FeedView.Followed), R.string.feed_view_followed, DrawerIcon.Followed),
            DrawerEntry(DrawerTarget.Drafts, R.string.drawer_drafts, DrawerIcon.Drafts),
        ),
    ),
    DrawerSection(
        R.string.drawer_section_discover,
        listOf(
            DrawerEntry(DrawerTarget.Communities, R.string.drawer_communities, DrawerIcon.Communities),
            DrawerEntry(DrawerTarget.Search, R.string.drawer_search, DrawerIcon.Search),
            DrawerEntry(DrawerTarget.UsersDirectory, R.string.drawer_users, DrawerIcon.Users),
            DrawerEntry(DrawerLinks, R.string.feed_type_link, DrawerIcon.Link),
            DrawerEntry(DrawerTarget.Videos, R.string.drawer_videos, DrawerIcon.Video),
        ),
    ),
)

val moderationDrawerSection: DrawerSection = DrawerSection(
    R.string.drawer_section_moderation,
    listOf(
        DrawerEntry(DrawerTarget.CommandCenter, R.string.drawer_command_center, DrawerIcon.Dashboard, badge = DrawerBadge.Pending),
        DrawerEntry(DrawerTarget.Reports, R.string.drawer_reports, DrawerIcon.Reports),
    ),
)

fun drawerSectionsFor(moderator: Boolean, gift: Boolean = false, tinder: Boolean = false, hejtoStats: Boolean = false): List<DrawerSection> =
    (if (tinder) drawerSections.map(::withTinderEntry) else drawerSections).let { sections -> if (hejtoStats) sections.map(::withStatsEntry) else sections } +
        listOfNotNull(if (gift) giftDrawerSection else null, if (moderator) moderationDrawerSection else null)

private val tinderDrawerEntry = DrawerEntry(DrawerTarget.Tinder, R.string.drawer_tinder, DrawerIcon.Tinder)

private fun withTinderEntry(section: DrawerSection): DrawerSection {
    val at = section.entries.indexOfFirst { it.target == DrawerTarget.Videos }
    if (at < 0) return section
    return section.copy(entries = section.entries.take(at + 1) + tinderDrawerEntry + section.entries.drop(at + 1))
}

private val statsDrawerEntry = DrawerEntry(DrawerTarget.HejtoStats, R.string.drawer_hejtostats, DrawerIcon.Stats)

private fun withStatsEntry(section: DrawerSection): DrawerSection =
    if (section.title == R.string.drawer_section_discover) section.copy(entries = section.entries + statsDrawerEntry) else section

val giftDrawerSection: DrawerSection = DrawerSection(
    R.string.drawer_section_gift,
    listOf(DrawerEntry(DrawerTarget.ChristmasGift, R.string.gift_title, DrawerIcon.Gift)),
)

val drawerPinnedSection: DrawerSection = DrawerSection(
    R.string.drawer_section_app,
    listOf(
        DrawerEntry(DrawerTarget.Settings, R.string.settings_open, DrawerIcon.Settings),
        DrawerEntry(DrawerTarget.About, R.string.settings_about_app, DrawerIcon.Info),
    ),
)

object MainDrawer {

    fun select(backStack: MutableList<NavKey>, target: DrawerTarget): FeedRequest? = when (target) {
        is DrawerTarget.FeedViewOf -> {
            MainBackStack.selectTopLevel(backStack, MainDestination.Feed)
            FeedRequest(target.view, target.typeFilter?.let(TypeRequest::Pick) ?: TypeRequest.UseAccountDefault)
        }
        DrawerTarget.Search -> {
            MainBackStack.openSearch(backStack)
            null
        }
        DrawerTarget.Videos -> {
            MainBackStack.openVideoFeed(backStack)
            null
        }
        DrawerTarget.Tinder -> {
            MainBackStack.openTinder(backStack)
            null
        }
        DrawerTarget.Quests -> {
            MainBackStack.openQuests(backStack)
            null
        }
        DrawerTarget.Drafts -> {
            MainBackStack.openDrafts(backStack)
            null
        }
        DrawerTarget.HejtoStats -> {
            MainBackStack.openHejtoStats(backStack)
            null
        }
        DrawerTarget.UsersDirectory -> {
            MainBackStack.openUsersDirectory(backStack)
            null
        }
        DrawerTarget.Communities -> {
            MainBackStack.openCommunities(backStack)
            null
        }
        DrawerTarget.ChristmasGift -> {
            MainBackStack.openChristmasGift(backStack)
            null
        }
        DrawerTarget.CommandCenter -> {
            MainBackStack.openCommandCenter(backStack)
            null
        }
        DrawerTarget.Reports -> {
            MainBackStack.openReports(backStack)
            null
        }
        DrawerTarget.Notifications -> {
            MainBackStack.selectTopLevel(backStack, MainDestination.Notifications)
            null
        }
        DrawerTarget.Profile -> {
            MainBackStack.selectTopLevel(backStack, MainDestination.Profile)
            null
        }
        DrawerTarget.Settings -> {
            MainBackStack.openSettings(backStack)
            null
        }
        DrawerTarget.Messages -> {
            MainBackStack.openMessages(backStack)
            null
        }
        DrawerTarget.About -> {
            MainBackStack.openAbout(backStack)
            null
        }
    }

    fun selectedTarget(
        backStack: List<NavKey>,
        shownFeedView: FeedView,
        shownTypePick: FeedTypeFilter? = null,
    ): DrawerTarget? {
        if (!MainBackStack.showsShellChrome(backStack)) return null
        return when (MainBackStack.currentTopLevel(backStack)) {
            MainDestination.Feed ->
                if (shownFeedView == FeedView.Homepage && shownTypePick == FeedTypeFilter.Link) DrawerLinks else DrawerTarget.FeedViewOf(shownFeedView)
            MainDestination.Notifications -> DrawerTarget.Notifications
            MainDestination.Profile -> DrawerTarget.Profile
        }
    }
}
