package pl.hejtownik.designsystem.markdown

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.mikepenz.markdown.compose.LocalMarkdownA11yLabels
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.m3.markdownColor
import com.mikepenz.markdown.m3.markdownTypography
import com.mikepenz.markdown.model.MarkdownA11yLabels
import com.mikepenz.markdown.model.rememberMarkdownState
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.theme.HejtownikTheme

@Composable
fun HejtoMarkdown(
    content: String,
    onLinkClick: (HejtoLink) -> Unit,
    modifier: Modifier = Modifier,
    ink: Color = Color.Unspecified,

    revealSpoilers: Boolean = false,
) {

    val latestOnLinkClick by rememberUpdatedState(onLinkClick)

    var spoilersTapped by rememberSaveable(content) { mutableStateOf(false) }
    val latestSetRevealed by rememberUpdatedState { revealed: Boolean -> spoilersTapped = revealed }
    val handler = remember {
        object : UriHandler {
            override fun openUri(uri: String) {
                when (uri) {
                    SPOILER_REVEAL_URI -> latestSetRevealed(true)
                    SPOILER_HIDE_URI -> latestSetRevealed(false)
                    else -> latestOnLinkClick(classifyHejtoLink(uri))
                }
            }
        }
    }
    val spoilersRevealed = revealSpoilers || spoilersTapped
    val resources = LocalResources.current
    val a11yLabels = remember(resources) {
        MarkdownA11yLabels(
            blockquote = resources.getString(R.string.ds_md_blockquote),
            codeBlock = resources.getString(R.string.ds_md_code_block),
            codeBlockWithLanguage = { language -> resources.getString(R.string.ds_md_code_block_language, language) },
            codeLanguage = { language -> resources.getString(R.string.ds_md_code_language, language) },
            codeFallbackLanguage = resources.getString(R.string.ds_md_code_fallback_language),
            copyCode = resources.getString(R.string.ds_md_copy_code),
            alert = { type -> resources.getString(R.string.ds_md_alert, type) },
        )
    }
    val spoilerLabel = resources.getString(R.string.ds_md_spoiler)
    val hideLabel = resources.getString(R.string.ds_md_spoiler_hide)
    val visibleContent = remember(content, spoilersRevealed, spoilerLabel, hideLabel) {
        prepareHejtoMarkdown(content, if (spoilersRevealed) null else spoilerLabel, if (spoilersRevealed) hideLabel else null)
    }

    val barColor = MaterialTheme.colorScheme.onSurfaceVariant
    val barText = MaterialTheme.colorScheme.surface
    val hideColor = MaterialTheme.colorScheme.onSurfaceVariant
    val hideBackground = MaterialTheme.colorScheme.surfaceVariant
    val annotator = remember(resources, barColor, barText, hideColor, hideBackground) {
        spoilerAnnotator(
            hiddenLabel = spoilerLabel,
            hideLabel = hideLabel,
            hiddenSpoken = resources.getString(R.string.ds_md_spoiler_spoken),
            hideSpoken = resources.getString(R.string.ds_md_spoiler_hide_spoken),
            hiddenStyle = SpanStyle(color = barText, background = barColor, fontWeight = FontWeight.SemiBold),
            hideStyle = SpanStyle(color = hideColor, background = hideBackground, fontWeight = FontWeight.SemiBold),
        )
    }
    val markdownState = rememberMarkdownState(content = visibleContent, retainState = true, immediate = true)

    val linkStyle = TextLinkStyles(
        style = SpanStyle(
            color = if (ink.isSpecified) ink else MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
            textDecoration = TextDecoration.Underline,
        ),
    )
    CompositionLocalProvider(
        LocalUriHandler provides handler,
        LocalMarkdownA11yLabels provides a11yLabels,
    ) {
        Markdown(
            markdownState = markdownState,
            colors = if (ink.isSpecified) markdownColor(text = ink) else markdownColor(),
            typography = markdownTypography(textLink = linkStyle),
            annotator = annotator,
            modifier = modifier,
        )
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun HejtoMarkdownPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            HejtoMarkdown(
                content = "Cześć [@kasia](/uzytkownik/kasia)! Zobacz **nowy** wpis o " +
                    "[\\#kotlin](https://www.hejto.pl/tag/kotlin) \\(i nie tylko\\).\n\n" +
                    "- lista\n- punktów\n\n> cytat\n\n`kod` i :confounded:\n\n[hejto.pl](https://www.hejto.pl)",
                onLinkClick = {},
                modifier = Modifier.padding(16.dp),
            )
        }
    }
}
