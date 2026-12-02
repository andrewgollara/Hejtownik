package pl.hejtownik.android.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import pl.hejtownik.android.R
import pl.hejtownik.android.settings.FontLicense
import pl.hejtownik.android.settings.FontLicenses
import pl.hejtownik.android.settings.OpenSourceLicense
import pl.hejtownik.android.settings.OpenSourceLicenses
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.component.HejtoSettingsExternalMark
import pl.hejtownik.designsystem.component.HejtoSettingsRow
import pl.hejtownik.designsystem.markdown.openExternalUrl
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme

@Composable
fun LicencesScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val uriHandler = LocalUriHandler.current
    Scaffold(
        modifier = modifier,
        topBar = { HejtoDetailTopBar(title = stringResource(R.string.licences_title), onBack = onBack) },
        snackbarHost = { ShellSnackbarHost() },
    ) { innerPadding ->
        LicencesList(
            licences = OpenSourceLicenses,
            onOpen = { uriHandler.openExternalUrl(it.url) },
            modifier = Modifier.padding(innerPadding),
            fonts = FontLicenses,
            onOpenFont = { uriHandler.openExternalUrl(it.url) },
        )
    }
}

@Composable
fun LicencesList(
    licences: List<OpenSourceLicense>,
    onOpen: (OpenSourceLicense) -> Unit,
    modifier: Modifier = Modifier,
    fonts: List<FontLicense> = emptyList(),
    onOpenFont: (FontLicense) -> Unit = {},
) {
    LazyColumn(modifier = modifier, contentPadding = PaddingValues(horizontal = HejtoSpacing.screenMargin, vertical = HejtoSpacing.l)) {
        item(key = "#intro") {
            Text(
                text = stringResource(R.string.licences_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = HejtoSpacing.l, vertical = HejtoSpacing.s),
            )
        }
        items(licences, key = { it.name }) { licence ->
            HejtoSettingsRow(
                title = licence.name,
                supportingText = stringResource(R.string.licences_licence, licence.licence),
                onClick = { onOpen(licence) },
                onClickLabel = stringResource(R.string.licences_open_project),
                trailing = { HejtoSettingsExternalMark() },
                modifier = Modifier.padding(horizontal = HejtoSpacing.l),
            )
        }
        if (fonts.isNotEmpty()) {
            item(key = "#fonts-intro") {
                Text(
                    text = stringResource(R.string.licences_fonts_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(start = HejtoSpacing.l, end = HejtoSpacing.l, top = HejtoSpacing.xl).semantics { heading() },
                )
                Text(
                    text = stringResource(R.string.licences_fonts_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = HejtoSpacing.l, vertical = HejtoSpacing.s),
                )
            }
            items(fonts, key = { "#font-" + it.name }) { font ->
                FontLicenceRow(font = font, onOpen = { onOpenFont(font) }, modifier = Modifier.padding(horizontal = HejtoSpacing.l))
            }
        }
    }
}

@Composable
private fun FontLicenceRow(font: FontLicense, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    var expanded by rememberSaveable(font.name) { mutableStateOf(false) }
    val context = LocalContext.current
    val licenceText = remember(font.licenceText) { context.resources.openRawResource(font.licenceText).bufferedReader().use { it.readText() } }
    Column(modifier = modifier.padding(vertical = HejtoSpacing.s), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
        HejtoSettingsRow(
            title = font.name,
            supportingText = stringResource(R.string.licences_font_summary, font.licence, font.usedFor),
            onClick = onOpen,
            onClickLabel = stringResource(R.string.licences_open_project),
            trailing = { HejtoSettingsExternalMark() },
        )
        Text(
            text = font.copyright,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = HejtoSpacing.l),
        )
        TextButton(onClick = { expanded = !expanded }, modifier = Modifier.padding(horizontal = HejtoSpacing.s)) {
            Text(stringResource(if (expanded) R.string.licences_font_hide_text else R.string.licences_font_show_text))
        }
        if (expanded) {
            Text(
                text = licenceText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = HejtoSpacing.l),
            )
        }
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun LicencesListPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            LicencesList(licences = OpenSourceLicenses.take(3), onOpen = {}, fonts = FontLicenses)
        }
    }
}
