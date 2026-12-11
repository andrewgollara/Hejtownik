package pl.hejtownik.android.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import pl.hejtownik.android.R
import pl.hejtownik.android.settings.EmbedPolicy
import pl.hejtownik.designsystem.component.HejtoChoice
import pl.hejtownik.designsystem.component.HejtoChoiceDialog
import pl.hejtownik.designsystem.component.HejtoSettingsChevron
import pl.hejtownik.designsystem.component.HejtoSettingsRow
import pl.hejtownik.designsystem.component.HejtoSettingsSubheading
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.markdown.openExternalUrl

internal fun privacyGroup(scope: SettingsGroupScope) = SettingsGroup(
    id = SettingsGroupIds.Privacy,
    titleRes = R.string.settings_section_tracking,
    collapsible = true,
    openByDefault = scope.state.local.tinderSwitchInPrivacy(),
    infoRes = R.string.settings_privacy_intro,
    content = {
        if (scope.state.local.tinderSwitchInPrivacy()) TinderSwitchRow(enabled = true, onChange = scope.actions.onHejtoTinder)
        PrivacyRows(scope.state.local.embedPolicy, scope.actions.onEmbedPolicy)
    },
)

@get:StringRes
internal val EmbedPolicy.labelRes: Int
    get() = when (this) {
        EmbedPolicy.Ask -> R.string.settings_privacy_embeds_ask
        EmbedPolicy.Always -> R.string.settings_privacy_embeds_always
        EmbedPolicy.Never -> R.string.settings_privacy_embeds_never
    }

@Composable
private fun ColumnScope.PrivacyRows(policy: EmbedPolicy, onEmbedPolicy: (EmbedPolicy) -> Unit) {
    val uriHandler = LocalUriHandler.current
    var choosing by rememberSaveable { mutableStateOf(false) }

    HejtoSettingsSubheading(stringResource(R.string.settings_privacy_sub_embeds))
    HejtoSettingsRow(
        title = stringResource(R.string.settings_privacy_embeds),
        infoNote = stringResource(R.string.settings_privacy_embeds_note),
        value = stringResource(policy.labelRes),
        onClick = { choosing = true },
        onClickLabel = stringResource(R.string.settings_choice_change_action),
        icon = HejtoIcons.Lock,
    )

    HejtoSettingsRow(
        title = stringResource(R.string.settings_privacy_signals),
        supportingText = stringResource(R.string.settings_privacy_signals_hint),
        infoNote = listOf(R.string.settings_privacy_signals_note, R.string.settings_privacy_login_note).map { stringResource(it) }.joinToString("\n\n"),
        icon = HejtoIcons.Info,
    )
    HejtoSettingsRow(
        title = stringResource(R.string.settings_privacy_card),
        supportingText = stringResource(R.string.settings_privacy_card_hint),
        infoNote = listOf(R.string.settings_privacy_card_does, R.string.settings_privacy_card_not).map { stringResource(it) }.joinToString("\n\n"),
        icon = HejtoIcons.Info,
    )

    HejtoSettingsSubheading(stringResource(R.string.settings_privacy_sub_optout))
    val optOutTitles = listOf(R.string.settings_privacy_optout_google, R.string.settings_privacy_optout_nai, R.string.settings_privacy_optout_yoc)
    PrivacyLinks.optOutPages.zip(optOutTitles).forEach { (url, title) ->
        HejtoSettingsRow(
            title = stringResource(title),
            supportingText = url.removePrefix("https://"),
            onClick = { uriHandler.openExternalUrl(url) },
            trailing = { HejtoSettingsChevron() },
            icon = HejtoIcons.OpenInNew,
        )
    }
    val subject = stringResource(R.string.settings_privacy_rodo_subject)
    val body = stringResource(R.string.settings_privacy_rodo_body)
    HejtoSettingsRow(
        title = stringResource(R.string.settings_privacy_rodo),
        infoNote = stringResource(R.string.settings_privacy_rodo_note),
        onClick = { uriHandler.openExternalUrl(PrivacyLinks.rodoObjectionMailto(subject, body)) },
        trailing = { HejtoSettingsChevron() },
        icon = HejtoIcons.Mail,
    )

    if (choosing) {
        HejtoChoiceDialog(
            title = stringResource(R.string.settings_privacy_embeds),
            choices = EmbedPolicy.entries.map { HejtoChoice(it, stringResource(it.labelRes)) },
            selected = policy,
            onSelect = onEmbedPolicy,
            onDismiss = { choosing = false },
            dismissLabel = stringResource(R.string.settings_choice_cancel),
        )
    }
}
