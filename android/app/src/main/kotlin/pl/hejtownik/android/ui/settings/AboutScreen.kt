package pl.hejtownik.android.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import pl.hejtownik.android.R
import pl.hejtownik.android.settings.AppVersion
import pl.hejtownik.android.settings.HEJTO_SITE_URL
import pl.hejtownik.android.settings.PRIVACY_POLICY_URL
import pl.hejtownik.android.settings.REPOSITORY_URL
import pl.hejtownik.android.settings.appVersionOf
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.designsystem.component.HejtoBrandMark
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.component.HejtoSettingsChevron
import pl.hejtownik.designsystem.component.HejtoSettingsExternalMark
import pl.hejtownik.designsystem.component.HejtoSettingsRow
import pl.hejtownik.designsystem.markdown.openExternalUrl
import pl.hejtownik.designsystem.theme.HejtownikTheme

@Composable
fun AboutScreen(onBack: () -> Unit, onOpenLicences: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val version = remember(context) { appVersionOf(context) }
    val uriHandler = LocalUriHandler.current
    Scaffold(
        modifier = modifier,
        topBar = { HejtoDetailTopBar(title = stringResource(R.string.about_title), onBack = onBack) },
        snackbarHost = { ShellSnackbarHost() },
    ) { innerPadding ->
        AboutContent(
            version = version,
            onOpenLicences = onOpenLicences,
            onOpenPrivacyPolicy = { uriHandler.openExternalUrl(PRIVACY_POLICY_URL) },
            onOpenSourceCode = { uriHandler.openExternalUrl(REPOSITORY_URL) },
            onOpenHejto = { uriHandler.openExternalUrl(HEJTO_SITE_URL) },
            modifier = Modifier.padding(innerPadding),
        )
    }
}

@Composable
fun AboutContent(
    version: AppVersion,
    onOpenLicences: () -> Unit,
    onOpenPrivacyPolicy: () -> Unit,
    onOpenSourceCode: () -> Unit,
    onOpenHejto: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier = modifier, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp)) {
        item(key = "#header") {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HejtoBrandMark()
                Text(text = stringResource(R.string.about_name), style = MaterialTheme.typography.headlineSmall)
                Text(
                    text = stringResource(R.string.about_version, version.name, version.code.toString()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item(key = "#unofficial") { AboutParagraph(R.string.about_unofficial_title, R.string.about_unofficial_body) }
        item(key = "#privacy") { AboutParagraph(R.string.about_privacy_title, R.string.about_privacy_body) }
        item(key = "#links") {
            Column(Modifier.padding(top = 8.dp)) {
                HejtoSettingsRow(
                    title = stringResource(R.string.about_privacy_policy),
                    supportingText = stringResource(R.string.about_privacy_policy_hint),
                    onClick = onOpenPrivacyPolicy,
                    trailing = { HejtoSettingsExternalMark() },
                )
                HejtoSettingsRow(
                    title = stringResource(R.string.settings_licences),
                    supportingText = stringResource(R.string.settings_licences_hint),
                    onClick = onOpenLicences,
                    trailing = { HejtoSettingsChevron() },
                )
                HejtoSettingsRow(
                    title = stringResource(R.string.settings_source_code),
                    supportingText = stringResource(R.string.settings_source_code_hint),
                    onClick = onOpenSourceCode,
                    trailing = { HejtoSettingsExternalMark() },
                )
                HejtoSettingsRow(
                    title = stringResource(R.string.settings_hejto_site),
                    supportingText = stringResource(R.string.settings_hejto_site_hint),
                    onClick = onOpenHejto,
                    trailing = { HejtoSettingsExternalMark() },
                )
            }
        }
    }
}

@Composable
private fun AboutParagraph(@StringRes title: Int, @StringRes body: Int) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = stringResource(title), style = MaterialTheme.typography.titleMedium)
        Text(text = stringResource(body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun AboutContentPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            AboutContent(version = AppVersion("0.1.0", 100), onOpenLicences = {}, onOpenPrivacyPolicy = {}, onOpenSourceCode = {}, onOpenHejto = {})
        }
    }
}
