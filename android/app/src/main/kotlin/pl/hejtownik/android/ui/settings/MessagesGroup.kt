package pl.hejtownik.android.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import pl.hejtownik.android.R
import pl.hejtownik.android.messages.BubbleOfferState
import pl.hejtownik.android.messages.notify.BubbleLink
import pl.hejtownik.android.messages.notify.NotificationIds
import pl.hejtownik.android.messages.notify.SystemNotificationStatus
import pl.hejtownik.android.settings.MessageTextMode
import pl.hejtownik.android.settings.MessagingNotice
import pl.hejtownik.android.settings.MessagingPanel
import pl.hejtownik.android.settings.MessagingSettings
import pl.hejtownik.android.settings.PollInterval
import pl.hejtownik.android.settings.QuietHoursSetting
import pl.hejtownik.android.ui.feed.messageRes
import pl.hejtownik.android.ui.messages.BubbleOfferSheet
import pl.hejtownik.core.model.MessagingAccess
import pl.hejtownik.designsystem.component.HejtoChoice
import pl.hejtownik.designsystem.component.HejtoChoiceDialog
import pl.hejtownik.designsystem.component.HejtoSettingsChevron
import pl.hejtownik.designsystem.component.HejtoSettingsControlRow
import pl.hejtownik.designsystem.component.HejtoSettingsGroupSurface
import pl.hejtownik.designsystem.component.HejtoSettingsNote
import pl.hejtownik.designsystem.component.HejtoSettingsRow
import pl.hejtownik.designsystem.component.HejtoSettingsSubheading
import pl.hejtownik.designsystem.component.HejtoSwitchRow
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtownikTheme

class MessagingActions(
    val onMessages: (Boolean) -> Unit = {},
    val onReplies: (Boolean) -> Unit = {},
    val onOnlyFromFollowed: (Boolean) -> Unit = {},
    val onQuietHours: (Boolean) -> Unit = {},
    val onQuietFrom: (Int) -> Unit = {},
    val onQuietTo: (Int) -> Unit = {},
    val onInterval: (PollInterval) -> Unit = {},
    val onTextMode: (MessageTextMode) -> Unit = {},
    val onBubbles: (Boolean) -> Unit = {},
    val onBubbleAnswer: (Boolean) -> Unit = {},
    val onBubbleDismiss: () -> Unit = {},
    val onCheckNow: () -> Unit = {},
    val onClear: () -> Unit = {},
    val onOpenAppNotificationSettings: () -> Unit = {},
    val onOpenChannelSettings: (String) -> Unit = {},
    val onOpenBubbleSettings: () -> Unit = {},
    val onTestBubble: () -> Unit = {},
)

internal fun messagesGroup(scope: SettingsGroupScope) = SettingsGroup(
    id = SettingsGroupIds.Messages,
    titleRes = R.string.settings_section_messages,
    collapsible = true,
    openByDefault = true,
    infoRes = R.string.settings_messages_intro,
    content = { MessagesRows(scope.state.messaging, scope.actions.messaging) },
)

private enum class MessagesDialog { None, Interval, QuietFrom, QuietTo, Clear }

@Composable
private fun ColumnScope.MessagesRows(panel: MessagingPanel, actions: MessagingActions) {
    val settings = panel.settings
    var dialog by rememberSaveable { mutableStateOf(MessagesDialog.None) }

    HejtoSettingsSubheading(stringResource(R.string.settings_messages_sub_notifications))
    HejtoSwitchRow(
        label = stringResource(R.string.settings_messages_notify),
        supportingText = when {
            panel.access is MessagingAccess.NoAccess -> stringResource(R.string.settings_messages_notify_no_access_hint)
            panel.messagesUnchecked -> stringResource(R.string.settings_messages_unchecked_hint)

            !settings.messagingEnabledByUser -> stringResource(R.string.settings_messages_notify_hint)
            else -> null
        },
        infoNote = noteOf(
            when {
                panel.access is MessagingAccess.NoAccess -> R.string.messages_problem_no_access
                panel.messagesUnchecked -> R.string.settings_messages_unchecked_note
                else -> R.string.settings_messages_notify_note
            },
            R.string.settings_messages_rationale_note,
        ),
        checked = settings.messagingEnabledByUser,
        onCheckedChange = actions.onMessages,
        enabled = panel.messagesSwitchEnabled,
        icon = HejtoIcons.Mail,
    )
    HejtoSwitchRow(
        label = stringResource(R.string.settings_messages_replies),
        infoNote = stringResource(R.string.settings_messages_replies_note),
        checked = settings.repliesEnabled,
        onCheckedChange = actions.onReplies,
        enabled = panel.repliesSwitchEnabled,
        icon = HejtoIcons.Reply,
    )
    HejtoSwitchRow(
        label = stringResource(R.string.settings_messages_followed),
        infoNote = stringResource(R.string.settings_messages_followed_note),
        checked = settings.onlyFromFollowed,
        onCheckedChange = actions.onOnlyFromFollowed,
        enabled = panel.messageRowsEnabled,
        icon = HejtoIcons.People,
    )
    if (panel.appBlockedBySystem) {
        HejtoSettingsRow(
            title = stringResource(R.string.settings_messages_system_off),
            supportingText = stringResource(R.string.settings_messages_system_app),
            onClick = actions.onOpenAppNotificationSettings,
            trailing = { HejtoSettingsChevron() },
            icon = HejtoIcons.Notifications,
        )
    }

    HejtoSettingsSubheading(stringResource(R.string.settings_messages_sub_timing))
    val quiet = settings.quietHours
    val timing = panel.timingRowsEnabled
    HejtoSwitchRow(
        label = stringResource(R.string.settings_messages_quiet),
        infoNote = stringResource(R.string.settings_messages_quiet_note),
        checked = quiet.enabled,
        onCheckedChange = actions.onQuietHours,
        enabled = timing,
        icon = HejtoIcons.DarkMode,
    )
    val quietRows = timing && quiet.enabled
    Dependent(quietRows) {
        HejtoSettingsRow(
            title = stringResource(R.string.settings_messages_quiet_from),
            value = QuietHoursSetting.format(quiet.fromMinute),
            onClick = if (quietRows) ({ dialog = MessagesDialog.QuietFrom }) else null,
            onClickLabel = stringResource(R.string.settings_choice_change_action),
        )
    }
    Dependent(quietRows) {
        HejtoSettingsRow(
            title = stringResource(R.string.settings_messages_quiet_to),
            value = QuietHoursSetting.format(quiet.toMinute),
            onClick = if (quietRows) ({ dialog = MessagesDialog.QuietTo }) else null,
            onClickLabel = stringResource(R.string.settings_choice_change_action),
        )
    }

    if (quietRows) {
        when {
            quiet.isEmptyWindow -> HejtoSettingsNote(stringResource(R.string.settings_messages_quiet_empty))
            quiet.crossesMidnight -> HejtoSettingsNote(stringResource(R.string.settings_messages_quiet_overnight))
        }
    }
    Dependent(timing) {
        HejtoSettingsRow(
            title = stringResource(R.string.settings_messages_interval),
            infoNote = noteOf(R.string.settings_messages_interval_row_note, R.string.settings_messages_interval_note),
            value = stringResource(settings.pollInterval.labelRes),
            onClick = if (timing) ({ dialog = MessagesDialog.Interval }) else null,
            onClickLabel = stringResource(R.string.settings_choice_change_action),
            icon = HejtoIcons.Restart,
        )
    }

    HejtoSettingsSubheading(stringResource(R.string.settings_messages_sub_text))

    HejtoSettingsControlRow(
        title = stringResource(R.string.settings_messages_text_group),
        icon = HejtoIcons.Lock,
        supportingText = stringResource(settings.textMode.captionRes),
        infoNote = noteOf(*TextModeChoices.map { it.lineRes }.toIntArray(), R.string.settings_messages_text_caveat),
    ) {
        SegmentedSetting(
            choices = TextModeChoices,
            selected = settings.textMode,
            labels = TextModeChoices.map { stringResource(it.labelRes) },
            onSelect = actions.onTextMode,
            groupLabel = stringResource(R.string.settings_messages_text_group),
        )
    }

    HejtoSettingsSubheading(stringResource(R.string.settings_messages_sub_bubbles))
    val systemRefusesBubbles = panel.bubbleSystemNote == BubbleOfferState.EnabledButSystemOff
    HejtoSwitchRow(
        label = stringResource(R.string.settings_messages_bubbles),
        supportingText = when {
            !panel.bubblesAvailable -> stringResource(R.string.settings_messages_bubbles_unavailable_hint)
            systemRefusesBubbles -> stringResource(R.string.settings_messages_bubbles_system_off_hint)
            else -> null
        },
        infoNote = when {
            !panel.bubblesAvailable -> null
            systemRefusesBubbles -> noteOf(R.string.settings_messages_bubbles_system_off_note, R.string.settings_messages_bubbles_howto)
            else -> noteOf(R.string.settings_messages_bubbles_note, R.string.settings_messages_bubbles_howto)
        },
        checked = settings.bubblesEnabled,
        onCheckedChange = actions.onBubbles,
        enabled = panel.bubblesAvailable && panel.messageRowsEnabled,
        icon = HejtoIcons.Comment,
    )
    if (panel.bubblesAvailable && (systemRefusesBubbles || panel.bubbleLink.opensSystemBubbleSettings)) {
        HejtoSettingsRow(
            title = stringResource(R.string.settings_messages_bubbles_open_system),
            onClick = actions.onOpenBubbleSettings,
            trailing = { HejtoSettingsChevron() },
            icon = HejtoIcons.OpenInNew,
        )
    }

    HejtoSettingsNote(stringResource(bubbleLinkText(panel.bubbleLink)))
    if (panel.bubblesAvailable && panel.bubbleLink.opensSystemNotificationSettings) {
        HejtoSettingsRow(
            title = stringResource(R.string.settings_messages_system_app),
            onClick = actions.onOpenAppNotificationSettings,
            trailing = { HejtoSettingsChevron() },
            icon = HejtoIcons.Notifications,
        )
    }
    HejtoSettingsRow(
        title = stringResource(R.string.settings_messages_bubbles_test),
        infoNote = stringResource(R.string.settings_messages_bubbles_test_note),
        onClick = if (panel.bubblesAvailable) actions.onTestBubble else null,
        icon = HejtoIcons.Comment,
    )
    testBubbleText(panel)?.let { HejtoSettingsNote(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }

    HejtoSettingsSubheading(stringResource(R.string.settings_messages_sub_system))
    HejtoSettingsRow(
        title = stringResource(R.string.settings_messages_system_app),
        supportingText = if (panel.appBlockedBySystem) stringResource(R.string.settings_messages_system_off) else null,
        infoNote = stringResource(R.string.settings_messages_system_app_note),
        onClick = actions.onOpenAppNotificationSettings,
        trailing = { HejtoSettingsChevron() },
        icon = HejtoIcons.Notifications,
    )
    HejtoSettingsRow(
        title = stringResource(R.string.settings_messages_system_channel_messages),
        supportingText = if (panel.messagesChannelOff) stringResource(R.string.settings_messages_system_off) else null,
        infoNote = stringResource(R.string.settings_messages_system_channel_note),
        onClick = { actions.onOpenChannelSettings(NotificationIds.CHANNEL_MESSAGES) },
        trailing = { HejtoSettingsChevron() },
        icon = HejtoIcons.Mail,
    )
    HejtoSettingsRow(
        title = stringResource(R.string.settings_messages_system_channel_replies),
        supportingText = if (panel.repliesChannelOff) stringResource(R.string.settings_messages_system_off) else null,
        infoNote = stringResource(R.string.settings_messages_system_channel_note),
        onClick = { actions.onOpenChannelSettings(NotificationIds.CHANNEL_REPLIES) },
        trailing = { HejtoSettingsChevron() },
        icon = HejtoIcons.Reply,
    )

    HejtoSettingsSubheading(stringResource(R.string.settings_messages_sub_data))
    HejtoSettingsRow(
        title = stringResource(R.string.settings_messages_check),
        infoNote = stringResource(R.string.settings_messages_check_note),
        onClick = actions.onCheckNow,
        icon = HejtoIcons.Check,
    )
    val check = noticeText(panel.notice).takeIf { panel.notice != MessagingNotice.TestBubbleSent && panel.notice != MessagingNotice.TestBubbleNotPosted }
    if (check != null && panel.notice != MessagingNotice.Cleared) {
        HejtoSettingsNote(check, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
    HejtoSettingsRow(
        title = stringResource(R.string.settings_messages_clear),
        infoNote = stringResource(R.string.settings_messages_clear_note),
        onClick = { dialog = MessagesDialog.Clear },
        icon = HejtoIcons.Close,
    )
    if (check != null && panel.notice == MessagingNotice.Cleared) {
        HejtoSettingsNote(check, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }

    val close = { dialog = MessagesDialog.None }
    when (dialog) {
        MessagesDialog.None -> Unit
        MessagesDialog.Interval -> HejtoChoiceDialog(
            title = stringResource(R.string.settings_messages_interval),
            choices = PollInterval.entries.map { HejtoChoice(it, stringResource(it.labelRes)) },
            selected = settings.pollInterval,
            onSelect = actions.onInterval,
            onDismiss = close,
            dismissLabel = stringResource(R.string.settings_choice_cancel),
        )
        MessagesDialog.QuietFrom -> QuietHoursPicker(
            title = stringResource(R.string.settings_messages_quiet_from),
            initialMinute = quiet.fromMinute,
            onPick = {
                actions.onQuietFrom(it)
                close()
            },
            onDismiss = close,
        )
        MessagesDialog.QuietTo -> QuietHoursPicker(
            title = stringResource(R.string.settings_messages_quiet_to),
            initialMinute = quiet.toMinute,
            onPick = {
                actions.onQuietTo(it)
                close()
            },
            onDismiss = close,
        )
        MessagesDialog.Clear -> AlertDialog(
            onDismissRequest = close,
            title = { Text(stringResource(R.string.settings_messages_clear_title)) },
            text = { Text(stringResource(R.string.settings_messages_clear_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        close()
                        actions.onClear()
                    },
                ) { Text(stringResource(R.string.settings_messages_clear_confirm)) }
            },
            dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.settings_choice_cancel)) } },
        )
    }
    if (panel.offer != BubbleOfferState.Hidden) {
        BubbleOfferSheet(
            state = panel.offer,
            onYes = { actions.onBubbleAnswer(true) },
            onNo = { actions.onBubbleAnswer(false) },
            onOpenSystemSettings = actions.onOpenBubbleSettings,
            onDone = actions.onBubbleDismiss,
        )
    }
}

@Composable
private fun Dependent(enabled: Boolean, content: @Composable () -> Unit) {
    val semantics = if (enabled) Modifier else Modifier.semantics(mergeDescendants = true) { disabled() }
    Box(Modifier.alpha(if (enabled) 1f else DisabledAlpha).then(semantics)) { content() }
}

private const val DisabledAlpha = 0.38f

@Composable
private fun noteOf(@StringRes vararg ids: Int): String = ids.map { stringResource(it) }.joinToString("\n\n")

@Composable
private fun noticeText(notice: MessagingNotice): String? = when (notice) {
    MessagingNotice.None -> null
    MessagingNotice.Checking -> stringResource(R.string.settings_messages_check_busy)
    is MessagingNotice.Checked ->
        when {
            notice.unreadConversations == 0 -> stringResource(R.string.settings_messages_check_none)
            notice.atLeast -> stringResource(R.string.settings_messages_check_unread_many, notice.unreadConversations.toString())
            else -> stringResource(R.string.settings_messages_check_unread, notice.unreadConversations.toString())
        }
    is MessagingNotice.Failed -> stringResource(notice.error.messageRes)
    MessagingNotice.NoAccess -> stringResource(R.string.messages_problem_no_access)
    MessagingNotice.TooSoon -> stringResource(R.string.messages_no_access_wait)
    MessagingNotice.Cleared -> stringResource(R.string.settings_messages_cleared)
    MessagingNotice.TestBubbleSent -> stringResource(R.string.settings_messages_bubbles_test_sent)
    MessagingNotice.TestBubbleNotPosted -> stringResource(R.string.settings_messages_bubbles_test_failed)
}

@Composable
private fun MessagesGroupPreviewBody(panel: MessagingPanel) {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Column { HejtoSettingsGroupSurface { MessagesRows(panel, MessagingActions()) } }
        }
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun MessagesGroupDefaultsPreview() = MessagesGroupPreviewBody(MessagingPanel(bubblesAvailable = true))

@PreviewLightDark
@Composable
private fun MessagesGroupOnPreview() = MessagesGroupPreviewBody(
    MessagingPanel(
        settings = MessagingSettings(
            messagingEnabledByUser = true,
            repliesEnabled = true,
            quietHours = QuietHoursSetting(enabled = true),
            pollInterval = PollInterval.Hour,
            textMode = MessageTextMode.Never,
            bubblesEnabled = true,
        ),
        access = MessagingAccess.Verified,
        bubblesAvailable = true,
        system = SystemNotificationStatus(appAllowed = true, messagesChannelOn = false, bubblesAllowed = false),
        notice = MessagingNotice.Checked(2),
    ),
)

@StringRes
internal fun bubbleLinkText(link: BubbleLink): Int = when (link) {
    BubbleLink.PlatformTooOld -> R.string.settings_messages_bubbles_unavailable_hint
    BubbleLink.MessagesOff -> R.string.settings_bubble_link_messages_off
    BubbleLink.BubblesSwitchOff -> R.string.settings_bubble_link_switch_off
    BubbleLink.NotificationsBlocked -> R.string.settings_bubble_link_notifications_blocked
    BubbleLink.ChannelOff -> R.string.settings_bubble_link_channel_off
    BubbleLink.SystemBubblesOff -> R.string.settings_bubble_link_system_off
    BubbleLink.SystemBubblesSelectedOnly -> R.string.settings_bubble_link_selected_only
    BubbleLink.Ready -> R.string.settings_bubble_link_ready
}

@Composable
private fun testBubbleText(panel: MessagingPanel): String? = when (panel.notice) {
    MessagingNotice.TestBubbleSent -> stringResource(R.string.settings_messages_bubbles_test_sent)
    MessagingNotice.TestBubbleNotPosted -> stringResource(bubbleLinkText(panel.testBubbleLink))
    else -> null
}
