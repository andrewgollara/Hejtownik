package pl.hejtownik.android.ui.profile

import androidx.compose.ui.graphics.Color
import pl.hejtownik.android.profile.ProfileHeaderUi
import pl.hejtownik.android.profile.parseRgbHex
import pl.hejtownik.designsystem.component.RankRingMinContrast
import pl.hejtownik.designsystem.component.rankColorOn

internal enum class ProfileBlock {

    Badges,

    Meta,
    Description,

    Actions,

    BlockedNotice,

    Note,
    Counters,

    Activity,

    Userbar,
    RankProgress,

    OwnTools,
    Achievements,
}

internal fun profileBlocks(profile: ProfileHeaderUi, isOwn: Boolean, blocked: Boolean, hasOwnTools: Boolean): List<ProfileBlock> = buildList {
    if (profile.verified || profile.sponsor || profile.exSponsor) add(ProfileBlock.Badges)
    if (profile.city != null || profile.memberSince != null) add(ProfileBlock.Meta)
    if (profile.description != null) add(ProfileBlock.Description)
    if (!isOwn) add(ProfileBlock.Actions)
    if (!isOwn && blocked) add(ProfileBlock.BlockedNotice)
    if (!isOwn && profile.note != null) add(ProfileBlock.Note)
    add(ProfileBlock.Counters)
    if (profile.stats != null) add(ProfileBlock.Activity)
    if (isOwn && profile.userbarUrl != null) add(ProfileBlock.Userbar)
    if (isOwn && profile.rankProgress != null) add(ProfileBlock.RankProgress)
    if (isOwn && hasOwnTools) add(ProfileBlock.OwnTools)
    add(ProfileBlock.Achievements)
}

internal enum class ProfileMenuEntry { Note, Report, Block }

internal data class ProfileActionPlan(val follow: Boolean, val message: Boolean, val menu: List<ProfileMenuEntry>)

internal fun profileActionPlan(isOwn: Boolean, actions: ProfileUserActions, blocked: Boolean): ProfileActionPlan {
    if (isOwn) return ProfileActionPlan(follow = false, message = false, menu = emptyList())
    return ProfileActionPlan(
        follow = !blocked,
        message = actions.onWriteMessage != null,
        menu = buildList {
            if (actions.onEditNote != null) add(ProfileMenuEntry.Note)
            if (actions.onReport != null) add(ProfileMenuEntry.Report)
            add(ProfileMenuEntry.Block)
        },
    )
}

internal fun profileRingColor(rankColorHex: String?, page: Color): Color? =
    parseRgbHex(rankColorHex)?.let { rgb -> rankColorOn(rgb, page, RankRingMinContrast) }
