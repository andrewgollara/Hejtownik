@file:OptIn(ExperimentalLayoutApi::class)

package pl.hejtownik.android.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import pl.hejtownik.android.R
import pl.hejtownik.android.interact.RelationState
import pl.hejtownik.android.profile.AchievementUi
import pl.hejtownik.android.profile.ActivityUi
import pl.hejtownik.android.profile.CalendarDate
import pl.hejtownik.android.profile.MemberSince
import pl.hejtownik.android.profile.ProfileHeaderUi
import pl.hejtownik.android.profile.ProfileStatsUi
import pl.hejtownik.android.profile.RankProgressUi
import pl.hejtownik.android.ui.common.BadgeLabel
import pl.hejtownik.designsystem.component.SponsorMark
import pl.hejtownik.designsystem.component.VerifiedMark
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.text.compactCount
import pl.hejtownik.designsystem.theme.HejtoElevation
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget
import pl.hejtownik.designsystem.theme.hejtoLayer

@Composable
fun ProfileHeader(
    profile: ProfileHeaderUi,
    relation: RelationState,
    isOwn: Boolean,
    onFollowToggle: (wantsFollowed: Boolean) -> Unit,
    onBlockToggle: (wantsBlocked: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onLogoutClick: (() -> Unit)? = null,
    onOpenSavedPosts: (() -> Unit)? = null,
    userActions: ProfileUserActions = ProfileUserActions.None,
) {

    var askingToBlock by rememberSaveable { mutableStateOf(false) }
    val plan = profileActionPlan(isOwn = isOwn, actions = userActions, blocked = relation.blocked)
    val blocks = profileBlocks(profile, isOwn = isOwn, blocked = relation.blocked, hasOwnTools = onOpenSavedPosts != null || onLogoutClick != null)
    Column(modifier.fillMaxWidth()) {
        ProfileBanner(
            username = profile.username,
            backgroundUrl = profile.backgroundUrl,
            avatarUrl = profile.avatarUrl,
            rank = profile.rank,
            rankColorHex = profile.rankColorHex,
        )
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = HejtoSpacing.screenMargin),
            verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m),
        ) {
            ProfileName(profile)
            profileStatusLabel(profile.status)?.let { label ->
                Text(text = stringResource(label), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error)
            }
            for (block in blocks) {
                when (block) {
                    ProfileBlock.Badges -> FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.chipGap),
                        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.chipGap),
                    ) {
                        if (profile.verified) BadgeLabel(stringResource(R.string.profile_badge_verified))
                        if (profile.sponsor) BadgeLabel(stringResource(R.string.profile_badge_sponsor))
                        if (profile.exSponsor) BadgeLabel(stringResource(R.string.profile_badge_ex_sponsor))
                    }
                    ProfileBlock.Meta -> ProfileMeta(profile.city, profile.memberSince)
                    ProfileBlock.Description -> Text(text = profile.description.orEmpty(), style = MaterialTheme.typography.bodyLarge)
                    ProfileBlock.Actions -> ProfileActions(
                        plan = plan,
                        followed = relation.followed,
                        blocked = relation.blocked,
                        hasNote = profile.note != null,
                        actions = userActions,
                        onFollowToggle = onFollowToggle,
                        onBlockToggle = { wantsBlocked -> if (wantsBlocked) askingToBlock = true else onBlockToggle(false) },
                    )
                    ProfileBlock.BlockedNotice -> BlockedNotice(onUnblock = { onBlockToggle(false) })
                    ProfileBlock.Note -> NoteCard(note = profile.note.orEmpty(), onEdit = userActions.onEditNote)
                    ProfileBlock.Counters -> CounterCard(postCount = profile.postCount, commentCount = profile.commentCount)
                    ProfileBlock.Activity -> profile.stats?.let { StatsCard(it) }
                    ProfileBlock.Userbar -> profile.userbarUrl?.let { Userbar(url = it, username = profile.username) }
                    ProfileBlock.RankProgress -> profile.rankProgress?.let { RankProgressBlock(it) }
                    ProfileBlock.OwnTools -> OwnTools(onOpenSavedPosts = onOpenSavedPosts, onLogoutClick = onLogoutClick)

                    ProfileBlock.Achievements -> AchievementsSection(
                        achievements = profile.achievements,
                        isOwn = isOwn,
                        modifier = Modifier.padding(top = HejtoSpacing.sectionGap - HejtoSpacing.blockGap),
                    )
                }
            }
        }
    }
    if (askingToBlock) {
        BlockConfirmDialog(
            username = profile.username,
            onConfirm = {
                askingToBlock = false
                onBlockToggle(true)
            },
            onDismiss = { askingToBlock = false },
        )
    }
}

internal fun profileStatusLabel(status: pl.hejtownik.core.model.UserStatus): Int? = when (status) {
    pl.hejtownik.core.model.UserStatus.Banned -> R.string.profile_status_banned
    pl.hejtownik.core.model.UserStatus.Locked -> R.string.profile_status_locked
    pl.hejtownik.core.model.UserStatus.Deleted -> R.string.profile_status_deleted
    pl.hejtownik.core.model.UserStatus.Normal -> null
}

@Composable
private fun ProfileName(profile: ProfileHeaderUi) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
        Text(
            text = profile.username,
            style = MaterialTheme.typography.displaySmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).semantics { heading() },
        )
        if (profile.verified) VerifiedMark(decorative = true)
        if (profile.sponsor || profile.exSponsor) {
            SponsorMark(exSponsor = !profile.sponsor, decorative = true, style = MaterialTheme.typography.headlineSmall)
        }
    }
}

@Composable
private fun ProfileMeta(city: String?, memberSince: MemberSince?) {
    val months = stringArrayResource(R.array.months_genitive)
    val where = listOfNotNull(
        city,
        memberSince?.let { since ->
            stringResource(R.string.profile_member_since, months.getOrElse(since.month - 1) { "" }, since.year.toString())
        },
    )
    Text(
        text = where.joinToString(stringResource(R.string.profile_meta_separator)),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun ProfileActions(
    plan: ProfileActionPlan,
    followed: Boolean,
    blocked: Boolean,
    hasNote: Boolean,
    actions: ProfileUserActions,
    onFollowToggle: (wantsFollowed: Boolean) -> Unit,
    onBlockToggle: (wantsBlocked: Boolean) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s), verticalAlignment = Alignment.Top) {
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
            verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            if (plan.follow) {
                val followModifier = Modifier.weight(1f).heightIn(min = MinTouchTarget)
                if (followed) {
                    FilledTonalButton(onClick = { onFollowToggle(false) }, modifier = followModifier) { Text(stringResource(R.string.profile_following)) }
                } else {
                    Button(onClick = { onFollowToggle(true) }, modifier = followModifier) { Text(stringResource(R.string.profile_follow)) }
                }
            }
            actions.onWriteMessage?.takeIf { plan.message }?.let { write ->
                OutlinedButton(onClick = write, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                    Icon(imageVector = HejtoIcons.Mail, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.user_menu_message))
                }
            }
        }
        if (plan.menu.isNotEmpty()) {
            ProfileMoreMenu(entries = plan.menu, hasNote = hasNote, blocked = blocked, actions = actions, onBlockToggle = onBlockToggle)
        }
    }
}

@Composable
private fun ProfileMoreMenu(
    entries: List<ProfileMenuEntry>,
    hasNote: Boolean,
    blocked: Boolean,
    actions: ProfileUserActions,
    onBlockToggle: (wantsBlocked: Boolean) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }, modifier = Modifier.size(MinTouchTarget)) {
            Icon(
                imageVector = HejtoIcons.More,
                contentDescription = stringResource(R.string.user_actions_more),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            for (entry in entries) {
                when (entry) {
                    ProfileMenuEntry.Note -> actions.onEditNote?.let { edit ->
                        MenuItem(stringResource(if (hasNote) R.string.user_menu_note_edit else R.string.user_menu_note_add)) {
                            expanded = false
                            edit()
                        }
                    }
                    ProfileMenuEntry.Report -> actions.onReport?.let { report ->
                        MenuItem(stringResource(R.string.user_menu_report)) {
                            expanded = false
                            report()
                        }
                    }
                    ProfileMenuEntry.Block -> MenuItem(stringResource(if (blocked) R.string.profile_unblock else R.string.profile_block)) {
                        expanded = false
                        onBlockToggle(!blocked)
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuItem(text: String, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(text) }, onClick = onClick)
}

@Composable
private fun BlockedNotice(onUnblock: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .hejtoLayer(HejtoElevation.Card, MaterialTheme.shapes.medium)
            .padding(start = HejtoSpacing.m, top = HejtoSpacing.xs, bottom = HejtoSpacing.xs, end = HejtoSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.profile_blocked_notice),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onUnblock, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.profile_unblock)) }
    }
}

@Composable
private fun NoteCard(note: String, onEdit: (() -> Unit)?) {
    Column(
        Modifier.fillMaxWidth().hejtoLayer(HejtoElevation.Card, MaterialTheme.shapes.medium).padding(HejtoSpacing.m),
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs),
    ) {
        Text(
            text = stringResource(R.string.note_card_title),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.semantics { heading() },
        )
        Text(text = note, style = MaterialTheme.typography.bodyMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.note_card_private),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (onEdit != null) {
                TextButton(onClick = onEdit, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.note_card_edit)) }
            }
        }
    }
}

@Composable
private fun CounterCard(postCount: Int, commentCount: Int) {
    Row(
        Modifier.fillMaxWidth().hejtoLayer(HejtoElevation.Card, MaterialTheme.shapes.medium).padding(vertical = HejtoSpacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Counter(count = postCount, label = stringResource(R.string.profile_count_posts), modifier = Modifier.weight(1f))
        VerticalDivider(Modifier.height(HejtoSpacing.xxl), color = MaterialTheme.colorScheme.outlineVariant)
        Counter(count = commentCount, label = stringResource(R.string.profile_count_comments), modifier = Modifier.weight(1f))
    }
}

@Composable
private fun Counter(count: Int, label: String, modifier: Modifier = Modifier) {
    val spoken = stringResource(R.string.count_with_label, label, count.toString())
    Column(modifier.clearAndSetSemantics { contentDescription = spoken }, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = compactCount(count), style = MaterialTheme.typography.headlineSmall)
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun OwnTools(onOpenSavedPosts: (() -> Unit)?, onLogoutClick: (() -> Unit)?) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
        if (onOpenSavedPosts != null) {
            FilledTonalButton(onClick = onOpenSavedPosts, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                Icon(imageVector = HejtoIcons.Bookmark, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text(stringResource(R.string.saved_posts_title))
            }
        }
        if (onLogoutClick != null) {
            OutlinedButton(onClick = onLogoutClick, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                Text(stringResource(R.string.profile_logout))
            }
        }
    }
}

@Composable
private fun BlockConfirmDialog(username: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.profile_block_confirm_title, username)) },
        text = { Text(stringResource(R.string.profile_block_confirm_text)) },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.profile_block_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.profile_block_cancel)) }
        },
    )
}

@Composable
private fun StatsCard(stats: ProfileStatsUi) {
    val none = stringResource(R.string.profile_stats_none)
    Column(
        Modifier.fillMaxWidth().hejtoLayer(HejtoElevation.Card, MaterialTheme.shapes.medium).padding(HejtoSpacing.m),
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
    ) {
        Text(
            text = stringResource(R.string.profile_stats_title),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.semantics { heading() },
        )
        StatsRow(
            label = null,
            cells = listOf(
                stringResource(R.string.profile_stats_day),
                stringResource(R.string.profile_stats_week),
                stringResource(R.string.profile_stats_month),
            ),
            emphasis = true,
        )
        val periods = listOf(stats.day, stats.week, stats.month)
        @Composable
        fun row(label: String, pick: (ActivityUi) -> Int) =
            StatsRow(label, periods.map { activity -> activity?.let { compactCount(pick(it)) } ?: none })
        row(stringResource(R.string.profile_stats_posts)) { it.posts }
        row(stringResource(R.string.profile_stats_comments)) { it.comments }
        row(stringResource(R.string.profile_stats_likes)) { it.likesReceived }
    }
}

@Composable
private fun StatsRow(label: String?, cells: List<String>, emphasis: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1.4f),
        )
        for (cell in cells) {
            Text(
                text = cell,
                style = if (emphasis) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyMedium,
                color = if (emphasis) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun ProfileHeaderPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Column(Modifier.padding(vertical = HejtoSpacing.l), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xl)) {
                ProfileHeader(
                    profile = previewProfile(),
                    relation = RelationState(followed = true, blocked = false),
                    isOwn = true,
                    onFollowToggle = {},
                    onBlockToggle = {},
                    onLogoutClick = {},
                    onOpenSavedPosts = {},
                )
            }
        }
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun ProfileHeaderOtherUserPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            ProfileHeader(
                profile = previewProfile(note = "Zna się na kotach i na Androidzie."),
                relation = RelationState(followed = false, blocked = true),
                isOwn = false,
                onFollowToggle = {},
                onBlockToggle = {},
                userActions = ProfileUserActions(onReport = {}, onEditNote = {}, onWriteMessage = {}),
            )
        }
    }
}

internal fun previewProfile(note: String? = null) = ProfileHeaderUi(
    username = "kasia_k",
    avatarUrl = null,
    rank = "Lider",
    rankColorHex = "#B266FF",
    verified = true,
    sponsor = true,
    exSponsor = false,
    memberSince = MemberSince(year = 2024, month = 10),
    description = "Lubię koty, kawę i programowanie na Androida.",
    city = "Gdańsk",
    postCount = 3123,
    commentCount = 7369,
    stats = ProfileStatsUi(
        day = ActivityUi(posts = 1, comments = 12, likesReceived = 48),
        week = ActivityUi(posts = 6, comments = 70, likesReceived = 301),
        month = null,
    ),
    achievements = listOf(
        AchievementUi("jesienne-wyzwania", "Jesienne wyzwania", "Za wykonanie jesiennego wyzwania", null, 2, listOf(CalendarDate(2025, 11, 14), CalendarDate(2025, 11, 13))),
        AchievementUi("zagajacz", "Zagajacz", "Dodaj 50 komentarzy", null, 1, listOf(CalendarDate(2022, 10, 31))),
    ),
    rankProgress = RankProgressUi(nextRank = "Mistrz", nextRankColorHex = "#FF9034", percent = 42),
    note = note,
)
