package pl.hejtownik.android.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.ui.standing.BanNoticeCard
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import pl.hejtownik.android.R
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.settings.AccountPanel
import pl.hejtownik.android.settings.AppVersion
import pl.hejtownik.android.settings.LocalSettings
import pl.hejtownik.android.settings.SettingsUiState
import pl.hejtownik.android.ui.feed.messageRes
import pl.hejtownik.core.model.AccountFlag
import pl.hejtownik.core.model.AccountSettings
import pl.hejtownik.designsystem.component.HejtoLoadingIndicator
import pl.hejtownik.designsystem.component.HejtoSegmentedControl
import pl.hejtownik.designsystem.component.HejtoSettingsChevron
import pl.hejtownik.designsystem.component.HejtoSettingsNote
import pl.hejtownik.designsystem.component.HejtoSettingsRow
import pl.hejtownik.designsystem.component.LocalSettingsQuery
import pl.hejtownik.designsystem.component.HejtoSettingsSubheading
import pl.hejtownik.designsystem.component.HejtoSwitchRow
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget

internal object SettingsGroupIds {
    const val Appearance = "appearance"
    const val Behaviour = "behaviour"

    const val Privacy = "privacy"

    const val HejtoAccount = "hejto_account"
    const val Content = "content"
    const val Notifications = "notifications"

    const val Messages = "messages"
    const val Account = "account"
    const val About = "about"

    const val Elite = "elite"
}

internal class SettingsGroup(
    val id: String,
    @StringRes val titleRes: Int,
    val pinnedPreview: (@Composable () -> Unit)? = null,
    val collapsible: Boolean = false,
    val openByDefault: Boolean = false,
    @StringRes val infoRes: Int? = null,
    val content: @Composable ColumnScope.() -> Unit,
)

internal class SettingsGroupScope(
    val state: SettingsUiState,
    val version: AppVersion,
    val actions: SettingsActions,
    val dialogs: SettingsDialogRequests = SettingsDialogRequests(),
)

internal class SettingsDialogRequests(
    val onChooseHome: () -> Unit = {},
    val onChooseCommunity: () -> Unit = {},
    val onChooseSort: () -> Unit = {},
    val onChoosePostType: () -> Unit = {},
    val onLogout: () -> Unit = {},
    val onForgetPassword: () -> Unit = {},
)

internal fun settingsGroups(scope: SettingsGroupScope): List<SettingsGroup> = buildList {
    add(appearanceGroup(scope))
    add(behaviourGroup(scope))
    add(privacyGroup(scope))
    when (scope.state.account) {
        AccountPanel.Guest, AccountPanel.Loading, is AccountPanel.Failed -> add(hejtoAccountGroup(scope))
        is AccountPanel.Ready -> {
            add(contentGroup(scope))
            add(notificationsGroup(scope))
        }
    }
    if (scope.state.accountName != null) {

        add(messagesGroup(scope))
        add(accountGroup(scope))
    }
    add(aboutGroup(scope))
    if (scope.state.local.elite.unlocked) add(eliteGroup(scope))
}

internal const val SegmentedMaxOptions = 3

@Composable
internal fun <T> SegmentedSetting(
    choices: List<T>,
    selected: T,
    labels: List<String>,
    onSelect: (T) -> Unit,
    groupLabel: String,
    modifier: Modifier = Modifier,
) {
    require(choices.size in 2..SegmentedMaxOptions && choices.size == labels.size) { "a segmented setting has two or three options" }
    HejtoSegmentedControl(
        options = labels,
        selectedIndex = choices.indexOf(selected),
        onSelect = { onSelect(choices[it]) },
        modifier = modifier,
        groupLabel = groupLabel,
    )
}

private fun behaviourGroup(scope: SettingsGroupScope) = SettingsGroup(
    id = SettingsGroupIds.Behaviour,
    titleRes = R.string.settings_section_behaviour,
    content = { BehaviourRows(scope.state.local, scope.actions, scope.dialogs) },
)

@Composable
private fun ColumnScope.BehaviourRows(local: LocalSettings, actions: SettingsActions, dialogs: SettingsDialogRequests) {
    HejtoSettingsSubheading(stringResource(R.string.settings_section_home))
    HejtoSettingsRow(
        title = stringResource(R.string.settings_home_view),
        infoNote = stringResource(R.string.settings_home_view_note),
        value = stringResource(local.homeView.labelRes),
        onClick = dialogs.onChooseHome,
        onClickLabel = stringResource(R.string.settings_choice_change_action),
        icon = HejtoIcons.Home,
    )
    HejtoSettingsSubheading(stringResource(R.string.settings_section_posting))
    HejtoSettingsRow(
        title = stringResource(R.string.settings_default_community),
        infoNote = stringResource(R.string.settings_default_community_note),
        value = local.defaultCommunity?.name ?: stringResource(R.string.settings_default_community_none),
        onClick = dialogs.onChooseCommunity,
        onClickLabel = stringResource(R.string.settings_choice_change_action),
        icon = HejtoIcons.People,
    )
    HejtoSettingsSubheading(stringResource(R.string.settings_section_privacy))
    HejtoSwitchRow(
        label = stringResource(R.string.settings_previews_other_sites),
        supportingText = stringResource(R.string.settings_previews_other_sites_hint),
        infoNote = stringResource(R.string.settings_previews_other_sites_note),
        checked = local.previewsFromOtherSites,
        onCheckedChange = actions.onPreviewsFromOtherSites,
        icon = HejtoIcons.Lock,
    )
}

private fun hejtoAccountGroup(scope: SettingsGroupScope) = SettingsGroup(
    id = SettingsGroupIds.HejtoAccount,
    titleRes = R.string.settings_guest_title,
    content = {

        if (LocalSettingsQuery.current == null) {
            when (val account = scope.state.account) {
                AccountPanel.Loading -> LoadingRow()
                is AccountPanel.Failed -> FailedRow(account.error, scope.actions.onRetry)
                else -> GuestRows(scope.actions.onLogin)
            }
        }
    },
)

@Composable
private fun ColumnScope.GuestRows(onLogin: () -> Unit) {
    HejtoSettingsNote(stringResource(R.string.settings_guest_body))
    Button(onClick = onLogin, modifier = Modifier.heightIn(min = MinTouchTarget).padding(bottom = HejtoSpacing.s)) {
        Text(stringResource(R.string.profile_login))
    }
}

@Composable
private fun LoadingRow() {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget),
        horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.l),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HejtoLoadingIndicator()
        Text(stringResource(R.string.settings_loading_account), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun FailedRow(error: FeedError, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = HejtoSpacing.s),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m),
    ) {
        Text(
            text = stringResource(error.messageRes),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        Button(onClick = onRetry, modifier = Modifier.heightIn(min = MinTouchTarget)) {
            Text(stringResource(R.string.feed_retry))
        }
    }
}

@Composable
private fun FlagRow(flag: AccountFlag, settings: AccountSettings, actions: SettingsActions) {
    HejtoSwitchRow(
        label = stringResource(flag.labelRes),
        supportingText = flag.hintRes?.let { stringResource(it) },
        infoNote = flag.noteRes?.let { stringResource(it) },
        checked = settings.get(flag),
        onCheckedChange = { actions.onFlag(flag, it) },
        enabled = flag.isAvailable(settings),
        icon = flag.icon,
    )
}

private fun readySettings(scope: SettingsGroupScope): AccountSettings = (scope.state.account as AccountPanel.Ready).settings

private fun contentGroup(scope: SettingsGroupScope) = SettingsGroup(
    id = SettingsGroupIds.Content,
    titleRes = R.string.settings_section_content,
    infoRes = R.string.settings_content_intro,
    content = {
        val settings = readySettings(scope)
        HejtoSettingsNote(stringResource(R.string.settings_content_hint))
        for (flag in ContentFlags) FlagRow(flag, settings, scope.actions)
        HejtoSettingsRow(
            title = stringResource(R.string.settings_default_sort),
            infoNote = stringResource(R.string.settings_default_sort_note),
            value = stringResource(settings.defaultSort.labelRes ?: R.string.settings_choice_value_other),
            onClick = scope.dialogs.onChooseSort,
            onClickLabel = stringResource(R.string.settings_choice_change_action),
            icon = HejtoIcons.Sort,
        )
        HejtoSettingsRow(
            title = stringResource(R.string.settings_default_post_type),
            infoNote = stringResource(R.string.settings_default_post_type_note),
            value = stringResource(settings.defaultPostType.labelRes ?: R.string.settings_choice_value_other),
            onClick = scope.dialogs.onChoosePostType,
            onClickLabel = stringResource(R.string.settings_choice_change_action),
            icon = HejtoIcons.Article,
        )
    },
)

private fun notificationsGroup(scope: SettingsGroupScope) = SettingsGroup(
    id = SettingsGroupIds.Notifications,
    titleRes = R.string.settings_section_notifications,
    infoRes = R.string.settings_notifications_intro,
    content = {
        val settings = readySettings(scope)
        HejtoSettingsSubheading(stringResource(R.string.settings_notifications_on_account))
        for (flag in AccountNotificationFlags) FlagRow(flag, settings, scope.actions)
        HejtoSettingsSubheading(stringResource(R.string.settings_notifications_email))
        for (flag in EmailFlags) FlagRow(flag, settings, scope.actions)
    },
)

private fun accountGroup(scope: SettingsGroupScope) = SettingsGroup(
    id = SettingsGroupIds.Account,
    titleRes = R.string.settings_section_account,
    content = {
        val state = scope.state
        val ban by koinInject<ViewerStore>().ban.collectAsStateWithLifecycle()
        ban?.let { BanNoticeCard(it) }
        HejtoSettingsRow(title = stringResource(R.string.settings_account_signed_in_as, state.accountName.orEmpty()), icon = HejtoIcons.Person)
        HejtoSettingsRow(
            title = stringResource(R.string.settings_warnings),
            infoNote = stringResource(R.string.settings_warnings_note),
            onClick = scope.actions.onOpenWarnings,
            trailing = { HejtoSettingsChevron() },
            icon = HejtoIcons.Error,
        )
        HejtoSettingsRow(
            title = stringResource(R.string.settings_bans),
            supportingText = stringResource(R.string.settings_bans_hint),
            onClick = scope.actions.onOpenBans,
            trailing = { HejtoSettingsChevron() },
            icon = HejtoIcons.Block,
        )
        HejtoSettingsRow(
            title = stringResource(R.string.settings_blocked_users),
            infoNote = stringResource(R.string.settings_blocked_users_note),
            onClick = scope.actions.onOpenBlockedUsers,
            trailing = { HejtoSettingsChevron() },
            icon = HejtoIcons.Block,
        )
        HejtoSettingsRow(
            title = stringResource(R.string.settings_tag_lists),
            infoNote = stringResource(R.string.settings_tag_lists_note),
            onClick = scope.actions.onOpenTagLists,
            trailing = { HejtoSettingsChevron() },
            icon = HejtoIcons.Block,
        )
        HejtoSettingsRow(
            title = stringResource(R.string.settings_logout),
            infoNote = stringResource(R.string.settings_logout_note),
            onClick = scope.dialogs.onLogout,
            icon = HejtoIcons.Logout,
        )
        if (state.passwordStored) {
            HejtoSettingsRow(
                title = stringResource(R.string.settings_forget_password),
                infoNote = stringResource(R.string.settings_forget_password_note),
                onClick = scope.dialogs.onForgetPassword,
                icon = HejtoIcons.Lock,
            )
        } else {

            HejtoSettingsRow(
                title = stringResource(R.string.settings_password_not_stored),
                infoNote = stringResource(R.string.settings_password_not_stored_note),
                icon = HejtoIcons.Lock,
            )
        }
    },
)

private fun aboutGroup(scope: SettingsGroupScope) = SettingsGroup(
    id = SettingsGroupIds.About,
    titleRes = R.string.settings_section_about,
    collapsible = true,
    content = {
        HejtoSettingsRow(
            title = stringResource(R.string.settings_version),
            supportingText = stringResource(R.string.settings_version_value, scope.version.name, scope.version.code.toString()),
            icon = HejtoIcons.Tag,
        )
        HejtoSettingsRow(
            title = stringResource(R.string.settings_about_app),
            infoNote = stringResource(R.string.settings_about_app_note),
            onClick = scope.actions.onOpenAbout,
            trailing = { HejtoSettingsChevron() },
            icon = HejtoIcons.Info,
        )
    },
)

private fun eliteGroup(scope: SettingsGroupScope) = SettingsGroup(
    id = SettingsGroupIds.Elite,
    titleRes = R.string.settings_section_elite,
    collapsible = true,
    openByDefault = true,
    content = {
        HejtoSettingsRow(
            title = stringResource(R.string.settings_elite_memorial_texts),
            infoNote = stringResource(R.string.settings_elite_memorial_texts_note),
            onClick = scope.actions.onOpenMemorialTexts,
            trailing = { HejtoSettingsChevron() },
            icon = HejtoIcons.Edit,
        )
        HejtoSettingsRow(
            title = stringResource(R.string.settings_lore_library),
            infoNote = stringResource(R.string.settings_lore_library_note),
            onClick = scope.actions.onOpenLoreLibrary,
            trailing = { HejtoSettingsChevron() },
            icon = HejtoIcons.MenuBook,
        )
        TinderSwitchRow(enabled = scope.state.local.hejtoTinder, onChange = scope.actions.onHejtoTinder)
        HejtoSettingsRow(
            title = stringResource(R.string.settings_elite_lock),
            infoNote = stringResource(R.string.settings_elite_lock_note),
            onClick = scope.actions.onLockElite,
            icon = HejtoIcons.Lock,
        )
    },
)
