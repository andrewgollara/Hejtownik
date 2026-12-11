package pl.hejtownik.android.ui.detail

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.foundation.layout.padding
import pl.hejtownik.android.editor.CompletionController
import pl.hejtownik.android.editor.CompletionPanel
import pl.hejtownik.android.editor.completionKeys
import pl.hejtownik.android.editor.rememberCompletion
import pl.hejtownik.android.editor.MarkupLinkDialog
import pl.hejtownik.android.editor.MarkupPreview
import pl.hejtownik.android.editor.MarkupToolbar
import pl.hejtownik.android.editor.markupShortcuts
import pl.hejtownik.android.editor.rememberMarkupEditor
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import pl.hejtownik.android.R
import pl.hejtownik.android.comment.CommentComposerUiState
import pl.hejtownik.android.comment.ComposerMode
import pl.hejtownik.android.ui.messages.PickedPictures
import pl.hejtownik.android.ui.owncontent.messageRes
import pl.hejtownik.designsystem.component.HejtoCommentField
import pl.hejtownik.designsystem.component.HejtoCommentPrompt

@Composable
fun CommentBar(
    state: CommentComposerUiState,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    onClearReply: () -> Unit,
    onRequireLogin: () -> Unit,
    modifier: Modifier = Modifier,
    onCancelEdit: () -> Unit = {},

    initialSelection: Pair<Int, Int> = state.draft.length to state.draft.length,
    onSelectionChange: (Int, Int) -> Unit = { _, _ -> },
    initialPreviewing: Boolean = false,
    onPreviewingChange: (Boolean) -> Unit = {},

    pictures: PickedPictures? = null,
    onPickImages: () -> Unit = {},
    onRemoveImage: (Int) -> Unit = {},
    onRemoveKeptImage: (String) -> Unit = {},

    completion: CompletionController? = null,
) {
    when (state.mode) {
        ComposerMode.LoginRequired -> HejtoCommentPrompt(
            text = stringResource(R.string.comment_bar_login),
            onClick = onRequireLogin,
            modifier = modifier,
        )
        ComposerMode.CommentsDisabled -> HejtoCommentPrompt(
            text = stringResource(R.string.comment_bar_disabled),
            modifier = modifier,
        )
        ComposerMode.Writing -> WritingBar(state, onDraftChange, onSend, onClearReply, onCancelEdit, initialSelection, onSelectionChange, initialPreviewing, onPreviewingChange, pictures, onPickImages, onRemoveImage, onRemoveKeptImage, completion, modifier)
    }
}

@Composable
private fun WritingBar(
    state: CommentComposerUiState,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    onClearReply: () -> Unit,
    onCancelEdit: () -> Unit,
    initialSelection: Pair<Int, Int>,
    onSelectionChange: (Int, Int) -> Unit,
    initialPreviewing: Boolean,
    onPreviewingChange: (Boolean) -> Unit,
    pictures: PickedPictures?,
    onPickImages: () -> Unit,
    onRemoveImage: (Int) -> Unit,
    onRemoveKeptImage: (String) -> Unit,
    completionController: CompletionController?,
    modifier: Modifier,
) {
    val textState = remember {
        TextFieldState(initialText = state.draft, initialSelection = TextRange(initialSelection.first.coerceIn(0, state.draft.length), initialSelection.second.coerceIn(0, state.draft.length)))
    }
    val editor = rememberMarkupEditor(textState)
    val completion = rememberCompletion(editor, completionController)
    var previewing by remember { mutableStateOf(initialPreviewing) }
    LaunchedEffect(previewing) { if (previewing) completion?.dismiss() }
    LaunchedEffect(textState) {
        snapshotFlow { textState.selection }.collect { onSelectionChange(it.min, it.max) }
    }
    val focusRequester = remember { FocusRequester() }
    var handledResets by remember { mutableIntStateOf(state.draftResets) }
    var handledFocusRequests by remember { mutableIntStateOf(state.focusRequests) }
    var handledLoads by remember { mutableIntStateOf(state.draftLoads) }

    LaunchedEffect(textState) {
        snapshotFlow { textState.text.toString() }.collect(onDraftChange)
    }
    LaunchedEffect(state.draftResets) {
        if (state.draftResets != handledResets) {
            handledResets = state.draftResets
            textState.clearText()
            editor.resetHistory()
        }
    }
    LaunchedEffect(state.draftLoads) {
        if (state.draftLoads != handledLoads) {
            handledLoads = state.draftLoads
            textState.setTextAndPlaceCursorAtEnd(state.draft)
            editor.resetHistory()
        }
    }
    LaunchedEffect(state.focusRequests) {
        if (state.focusRequests != handledFocusRequests) {
            handledFocusRequests = state.focusRequests

            if (previewing) {
                previewing = false
                onPreviewingChange(false)
                withFrameNanos { }
            }
            try {
                focusRequester.requestFocus()
            } catch (_: IllegalStateException) {

            }
        }
    }

    androidx.compose.foundation.layout.Column(modifier) {
    if (!previewing) CompletionPanel(completion, Modifier.padding(bottom = pl.hejtownik.designsystem.theme.HejtoSpacing.xs))
    state.editProblem?.let {
        androidx.compose.material3.Text(
            text = stringResource(it.messageRes),
            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
            color = androidx.compose.material3.MaterialTheme.colorScheme.error,
        )
    }
    state.imageProblem?.let { CommentImageProblemLine(it, onRetry = onSend) }
    CommentPicturesStrip(state, pictures, onRemoveImage, onRemoveKeptImage)
    androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.Bottom) {
    CommentAttachButton(enabled = state.canAttachMore, onClick = onPickImages)
    HejtoCommentField(
        modifier = Modifier.weight(1f),
        textState = textState,
        onSend = onSend,
        canSend = state.canSend,
        sending = state.sending,
        replyTo = state.replyTo?.authorName,
        onClearReply = if (state.editing != null) onCancelEdit else onClearReply,
        editing = state.editing != null,
        budget = state.budget,
        focusRequester = focusRequester,
        toolbar = { MarkupToolbar(editor, enabled = !state.sending) },
        preview = { MarkupPreview(text = state.draft, toStored = { state.editing?.source?.toStored(it) ?: it }) },
        previewing = previewing,
        onPreviewingChange = {
            previewing = it
            onPreviewingChange(it)
        },
        fieldModifier = Modifier.markupShortcuts(editor).completionKeys(completion),
        inputTransformation = editor.inputTransformation,
    )
    }
    MarkupLinkDialog(editor)
    }
}
