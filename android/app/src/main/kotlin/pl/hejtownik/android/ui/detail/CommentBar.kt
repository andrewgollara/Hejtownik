package pl.hejtownik.android.ui.detail

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import pl.hejtownik.android.R
import pl.hejtownik.android.comment.CommentComposerUiState
import pl.hejtownik.android.comment.ComposerMode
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
        ComposerMode.Writing -> WritingBar(state, onDraftChange, onSend, onClearReply, onCancelEdit, modifier)
    }
}

@Composable
private fun WritingBar(
    state: CommentComposerUiState,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    onClearReply: () -> Unit,
    onCancelEdit: () -> Unit,
    modifier: Modifier,
) {
    val textState = remember { TextFieldState(initialText = state.draft) }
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
        }
    }
    LaunchedEffect(state.draftLoads) {
        if (state.draftLoads != handledLoads) {
            handledLoads = state.draftLoads
            textState.setTextAndPlaceCursorAtEnd(state.draft)
        }
    }
    LaunchedEffect(state.focusRequests) {
        if (state.focusRequests != handledFocusRequests) {
            handledFocusRequests = state.focusRequests
            focusRequester.requestFocus()
        }
    }

    androidx.compose.foundation.layout.Column(modifier) {
    state.editProblem?.let {
        androidx.compose.material3.Text(
            text = stringResource(it.messageRes),
            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
            color = androidx.compose.material3.MaterialTheme.colorScheme.error,
        )
    }
    HejtoCommentField(
        textState = textState,
        onSend = onSend,
        canSend = state.canSend,
        sending = state.sending,
        replyTo = state.replyTo?.authorName,
        onClearReply = if (state.editing != null) onCancelEdit else onClearReply,
        editing = state.editing != null,
        budget = state.budget,
        focusRequester = focusRequester,
    )
    }
}
