package pl.hejtownik.android.editor

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import pl.hejtownik.android.R
import pl.hejtownik.core.markup.LinkTarget
import pl.hejtownik.core.markup.MarkupNotice
import pl.hejtownik.core.markup.MarkupSanitizer
import pl.hejtownik.designsystem.component.HejtoFormatToolbar
import pl.hejtownik.designsystem.component.HejtoLinkDialog
import pl.hejtownik.designsystem.markdown.HejtoMarkdown

@Composable
fun rememberMarkupEditor(textState: TextFieldState): MarkupEditorState {
    val editor = remember(textState) { MarkupEditorState(textState) }
    LaunchedEffect(editor) {
        snapshotFlow { textState.text.toString() }.collect { editor.onTextChanged() }
    }
    return editor
}

fun Modifier.markupShortcuts(editor: MarkupEditorState): Modifier = onPreviewKeyEvent { editor.onKey(it) }

@Composable
fun MarkupToolbar(editor: MarkupEditorState, modifier: Modifier = Modifier, enabled: Boolean = true) {
    HejtoFormatToolbar(
        active = editor.active(),
        onAction = editor::perform,
        canUndo = editor.canUndo,
        canRedo = editor.canRedo,
        onUndo = editor::undo,
        onRedo = editor::redo,
        modifier = modifier,
        enabled = enabled,
        notice = editor.notice?.let { stringResource(it.messageRes()) } ?: if (editor.pasteTruncated) stringResource(R.string.editor_notice_paste_truncated) else null,
    )
}

@Composable
fun MarkupPreview(text: String, toStored: (String) -> String = { it }, modifier: Modifier = Modifier) {
    val content = remember(text) { MarkupSanitizer.clamp(toStored(MarkupSanitizer.clamp(text))).trim() }
    if (content.isEmpty()) {
        Text(
            text = stringResource(R.string.editor_preview_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier,
        )
    } else {
        HejtoMarkdown(content = content, onLinkClick = {}, modifier = modifier, revealSpoilers = true)
    }
}

@Composable
fun MarkupLinkDialog(editor: MarkupEditorState) {
    val request = editor.linkDialog ?: return
    val problems = LinkProblems(
        empty = stringResource(R.string.editor_link_empty),
        tooLong = stringResource(R.string.editor_link_too_long),
        scheme = stringResource(R.string.editor_link_scheme),
        host = stringResource(R.string.editor_link_host),
        userInfo = stringResource(R.string.editor_link_userinfo),
        characters = stringResource(R.string.editor_link_characters),
    )
    HejtoLinkDialog(
        initialUrl = request.url,
        initialLabel = request.label,
        validate = { problems.of(LinkTarget.validate(it)) },
        onConfirm = { url, label -> editor.confirmLink(url, label) },
        onDismiss = editor::dismissLink,
        onRemove = if (request.canRemove) editor::removeLink else null,
    )
}

internal class LinkProblems(
    private val empty: String,
    private val tooLong: String,
    private val scheme: String,
    private val host: String,
    private val userInfo: String,
    private val characters: String,
) {
    fun of(target: LinkTarget): String? = when (target) {
        is LinkTarget.Valid -> null
        is LinkTarget.Invalid -> when (target.reason) {
            LinkTarget.Reason.Empty -> empty
            LinkTarget.Reason.TooLong -> tooLong
            LinkTarget.Reason.Scheme -> scheme
            LinkTarget.Reason.Host -> host
            LinkTarget.Reason.UserInfo -> userInfo
            LinkTarget.Reason.Characters -> characters
        }
    }
}

internal fun MarkupNotice.messageRes(): Int = when (this) {
    MarkupNotice.SpoilerPerLine -> R.string.editor_notice_spoiler_per_line
    MarkupNotice.SpoilerTooLong -> R.string.editor_notice_spoiler_too_long
    MarkupNotice.SpoilerHasMarker -> R.string.editor_notice_spoiler_marker
}
