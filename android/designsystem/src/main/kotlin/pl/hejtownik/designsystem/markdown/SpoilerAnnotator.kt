package pl.hejtownik.designsystem.markdown

import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.VerbatimTtsAnnotation
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withAnnotation
import com.mikepenz.markdown.model.MarkdownAnnotator
import com.mikepenz.markdown.model.markdownAnnotator
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.findChildOfType
import org.intellij.markdown.ast.getTextInNode

@OptIn(ExperimentalTextApi::class)
internal fun spoilerAnnotator(
    hiddenLabel: String,
    hideLabel: String,
    hiddenSpoken: String,
    hideSpoken: String,
    hiddenStyle: SpanStyle,
    hideStyle: SpanStyle,
): MarkdownAnnotator = markdownAnnotator { content, node ->
    if (node.type != MarkdownElementTypes.INLINE_LINK) return@markdownAnnotator false
    val target = node.findChildOfType(MarkdownElementTypes.LINK_DESTINATION)?.getTextInNode(content)?.toString()
    val (uri, label, spoken, style) = when (target) {
        SPOILER_REVEAL_URI -> SpoilerPart(SPOILER_REVEAL_URI, hiddenLabel, hiddenSpoken, hiddenStyle)
        SPOILER_HIDE_URI -> SpoilerPart(SPOILER_HIDE_URI, hideLabel, hideSpoken, hideStyle)
        else -> return@markdownAnnotator false
    }
    withAnnotation(VerbatimTtsAnnotation(spoken)) {
        withLink(LinkAnnotation.Url(uri, TextLinkStyles(style = style))) { append(label) }
    }
    true
}

private data class SpoilerPart(val uri: String, val label: String, val spoken: String, val style: SpanStyle)
