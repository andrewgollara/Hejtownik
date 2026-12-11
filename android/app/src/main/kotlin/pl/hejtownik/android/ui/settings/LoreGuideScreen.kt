package pl.hejtownik.android.ui.settings

import android.content.res.AssetManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import pl.hejtownik.android.R
import pl.hejtownik.android.settings.LORE_GUIDE_ASSET
import pl.hejtownik.android.settings.LoreBlock
import pl.hejtownik.android.settings.LoreCategory
import pl.hejtownik.android.settings.LoreEntry
import pl.hejtownik.android.settings.LoreLibrary
import pl.hejtownik.android.settings.buildLoreLibrary
import pl.hejtownik.android.settings.parseLoreGuide
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.designsystem.component.HejtoBrandMark
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.component.HejtoInfoNote
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.markdown.HejtoLink
import pl.hejtownik.designsystem.markdown.HejtoMarkdown
import pl.hejtownik.designsystem.markdown.openExternalUrl
import pl.hejtownik.designsystem.theme.HejtownikTheme
import java.io.IOException

@Composable
fun LoreGuideScreen(onBack: () -> Unit, modifier: Modifier = Modifier, celebrate: Boolean = false) {
    val assets = LocalContext.current.assets
    val library = remember(assets) { loadLoreGuide(assets) }
    val uriHandler = LocalUriHandler.current

    var rewardStarted by rememberSaveable { mutableStateOf(false) }
    var rewardRunning by remember { mutableStateOf(celebrate && !rewardStarted) }
    Scaffold(
        modifier = modifier,
        topBar = { HejtoDetailTopBar(title = stringResource(R.string.lore_title), onBack = onBack) },
        snackbarHost = { ShellSnackbarHost() },
    ) { innerPadding ->

        Box(Modifier.padding(innerPadding).consumeWindowInsets(innerPadding).fillMaxSize()) {
            if (library == null) {
                Text(
                    text = stringResource(R.string.lore_unavailable),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                )
            } else {
                LoreGuideContent(
                    library = library,
                    modifier = Modifier.imePadding(),

                    onLinkClick = { link -> if (link is HejtoLink.External) uriHandler.openExternalUrl(link.url) },
                )
            }
            if (rewardRunning) LoreRewardBurst(onStarted = { rewardStarted = true }, onFinished = { rewardRunning = false })
        }
    }
}

private fun loadLoreGuide(assets: AssetManager): LoreLibrary? = try {
    buildLoreLibrary(parseLoreGuide(assets.open(LORE_GUIDE_ASSET).bufferedReader(Charsets.UTF_8).use { it.readText() }))
        .takeIf { it.categories.isNotEmpty() }
} catch (e: IOException) {
    null
}

@Composable
internal fun LoreGuideContent(library: LoreLibrary, onLinkClick: (HejtoLink) -> Unit, modifier: Modifier = Modifier) {
    val query = rememberTextFieldState()
    val open: SnapshotStateList<String> = rememberSaveable(
        saver = listSaver(save = { it.toList() }, restore = { it.toMutableStateList() }),
    ) { mutableStateListOf() }
    val text = query.text.toString()
    val searching = text.isNotBlank()
    val shown = remember(library, text) { library.search(text) }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "title", contentType = "title") { LoreTitle(library.title, library.introNote) }
        items(library.intro.size, key = { "intro-$it" }, contentType = { "intro" }) { index ->
            LoreBlockContent(library.intro[index], onLinkClick)
        }
        item(key = "search", contentType = "search") {
            OutlinedTextField(
                state = query,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.lore_search_label)) },
                leadingIcon = { Icon(HejtoIcons.Search, contentDescription = null) },
                trailingIcon = {
                    if (searching) {
                        IconButton(onClick = { query.clearText() }) {
                            Icon(HejtoIcons.Close, contentDescription = stringResource(R.string.lore_search_clear))
                        }
                    }
                },
                lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Search,
                ),
            )
        }
        if (shown.isEmpty()) {
            item(key = "nothing", contentType = "nothing") {
                Text(
                    text = stringResource(R.string.lore_no_results),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
        for (category in shown) {
            val expanded = searching || category.name in open
            item(key = "category-${category.name}", contentType = "category") {
                LoreCategoryHeader(
                    category = category,
                    expanded = expanded,

                    onToggle = if (searching) null else ({ if (category.name in open) open.remove(category.name) else open.add(category.name) }),
                )
            }
            if (expanded) {
                items(category.entries, key = { "entry-${category.name}-${it.title}" }, contentType = { "entry" }) { entry ->
                    LoreEntryContent(entry, onLinkClick)
                }
            }
        }
        library.closing?.let { closing ->
            item(key = "closing", contentType = "closing") { LoreSources(closing.text) }
        }
    }
}

@Composable
private fun LoreBlockContent(block: LoreBlock, onLinkClick: (HejtoLink) -> Unit) {
    when (block) {
        is LoreBlock.Body -> HejtoMarkdown(content = block.markdown, onLinkClick = onLinkClick, modifier = Modifier.fillMaxWidth())
        is LoreBlock.Callout -> LoreCallout(block.markdown, onLinkClick)
        is LoreBlock.Source -> LoreSources(block.text)
        is LoreBlock.Sources -> LoreSources(block.text)

        is LoreBlock.Title, is LoreBlock.Category, is LoreBlock.Entry, is LoreBlock.Note -> Unit
    }
}

@Composable
private fun LoreTitle(text: String, note: String?) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HejtoBrandMark(size = 56.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = text,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f, fill = false).semantics { heading() },
            )
            if (note != null) HejtoInfoNote(title = text, note = note)
        }
    }
}

@Composable
private fun LoreCategoryHeader(category: LoreCategory, expanded: Boolean, onToggle: (() -> Unit)?) {
    val toggleLabel = stringResource(if (expanded) R.string.lore_category_collapse else R.string.lore_category_expand)
    val state = stringResource(if (expanded) R.string.lore_category_state_open else R.string.lore_category_state_closed)
    Column(Modifier.padding(top = 12.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (onToggle != null) {

                        Modifier
                            .clickable(onClickLabel = toggleLabel, role = Role.Button, onClick = onToggle)
                            .semantics { stateDescription = state }
                    } else {
                        Modifier
                    },
                )
                .semantics { heading() }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = category.name,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = stringResource(R.string.lore_category_entries, category.entries.size.toString()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (onToggle != null) {
                Icon(if (expanded) HejtoIcons.ExpandLess else HejtoIcons.ExpandMore, contentDescription = null)
            }
        }
        HorizontalDivider()
    }
}

@Composable
internal fun LoreEntryContent(entry: LoreEntry, onLinkClick: (HejtoLink) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = entry.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f, fill = false).semantics { heading() },
            )
            if (entry.note != null) HejtoInfoNote(title = entry.title, note = entry.note)
        }
        for (block in entry.blocks) LoreBlockContent(block, onLinkClick)
    }
}

@Composable
private fun LoreCallout(markdown: String, onLinkClick: (HejtoLink) -> Unit) {
    val container = MaterialTheme.colorScheme.surfaceContainerHigh
    val accent = MaterialTheme.colorScheme.tertiary
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(container)

            .drawBehind { drawRect(accent, size = Size(6.dp.toPx(), size.height)) }
            .semantics(mergeDescendants = true) {}
            .padding(start = 18.dp, top = 12.dp, end = 12.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = stringResource(R.string.lore_callout_label),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = accent,
        )
        HejtoMarkdown(content = markdown, onLinkClick = onLinkClick, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun LoreSources(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        fontStyle = FontStyle.Italic,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
    )
}

private val SampleLibrary = buildLoreLibrary(
    parseLoreGuide(
        """
        # Lore: przewodnik po polskim internecie, Wykopie i Hejto

        Witaj w bibliotece lore! Poniżej opowieść o miejscu, w którym właśnie siedzisz.

        ## Pochodzenie

        ### Zanim ktoś cokolwiek wykopał

        Polski internet miał życie przed wykopywaniem. **Gadu-Gadu** ruszyło 15 sierpnia 2000 roku.

        - Fotka
        - Grono.net

        **Ciekawostka:** Według Wikipedii Gadu-Gadu było pierwszym komunikatorem użytym na orbicie.

        Źródło: Wikipedia. Status: potwierdzone w jednym źródle.

        ## Słownik

        ### Pioruny

        Hejtowy odpowiednik plusów.

        Źródło: Poradnik Hejto. Status: potwierdzone.

        Źródła: publiczne artykuły, Wikipedia i oficjalne strony Hejto.
        """.trimIndent(),
    ),
)

@PreviewLightDark
@PreviewFontScale
@Composable
private fun LoreGuideContentPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface { LoreGuideContent(library = SampleLibrary, onLinkClick = {}) }
    }
}
