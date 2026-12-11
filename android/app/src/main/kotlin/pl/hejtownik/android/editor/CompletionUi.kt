package pl.hejtownik.android.editor

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import org.koin.compose.koinInject
import pl.hejtownik.android.R
import pl.hejtownik.android.useractions.BlockedUsersStore
import pl.hejtownik.core.markup.CompletionKind
import pl.hejtownik.core.repo.TagRepository
import pl.hejtownik.core.repo.UserRepository
import pl.hejtownik.designsystem.component.CompletionRowUi
import pl.hejtownik.designsystem.component.HejtoCompletionList
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun rememberCompletionController(): CompletionController {
    val scope = rememberCoroutineScope()
    val users = koinInject<UserRepository>()
    val tags = koinInject<TagRepository>()
    val known = koinInject<KnownPeople>()
    val blocked = koinInject<BlockedUsersStore>()
    val controller = remember(scope) { CompletionController(scope, users, tags, known, isBlocked = blocked::isBlocked) }
    DisposableEffect(controller) { onDispose(controller::clear) }
    return controller
}

@Stable
class CompletionUi internal constructor(
    private val editor: MarkupEditorState,
    private val controller: CompletionController,
) {
    val state get() = controller.state

    fun pick(item: CompletionItem): Boolean = editor.complete(item.kind, item.value)

    fun onFocus(hasFocus: Boolean) = controller.onFocus(hasFocus)

    fun dismiss() = controller.dismiss()

    fun onKey(event: KeyEvent): Boolean {
        val current = controller.state.value
        if (!current.visible || event.type != KeyEventType.KeyDown) return false
        if (event.isCtrlPressed || event.isMetaPressed || event.isAltPressed) return false
        return when (event.key) {
            Key.DirectionDown -> controller.moveHighlight(1)
            Key.DirectionUp -> controller.moveHighlight(-1)
            Key.Enter, Key.NumPadEnter, Key.Tab -> controller.highlightedItem()?.let { pick(it) } ?: false
            Key.Escape -> { controller.dismiss(); true }
            else -> false
        }
    }
}

@Composable
fun rememberCompletion(editor: MarkupEditorState, controller: CompletionController?): CompletionUi? {
    if (controller == null) return null
    val textState: TextFieldState = editor.textState
    LaunchedEffect(textState, controller) {
        snapshotFlow { textState.text.toString() to textState.selection }.collect { (text, selection) ->
            controller.onCaret(text, if (selection.collapsed) selection.start else -1)
        }
    }

    return remember(editor, controller) { controller.onFocus(false); CompletionUi(editor, controller) }
}

fun Modifier.completionKeys(completion: CompletionUi?): Modifier =
    if (completion == null) this else onFocusChanged { completion.onFocus(it.isFocused) }.onPreviewKeyEvent { completion.onKey(it) }

@Composable
fun CompletionPanel(completion: CompletionUi?, modifier: Modifier = Modifier) {
    if (completion == null) return
    val state by completion.state.collectAsStateWithLifecycle()
    if (!state.visible) return
    val rows = state.items.map { completionRow(it) }
    val description = stringResource(
        if (state.items.firstOrNull()?.kind == CompletionKind.Tag) R.string.completion_tags_list else R.string.completion_people_list,
        rows.size,
    )
    HejtoCompletionList(
        rows = rows,
        highlighted = state.highlighted,
        onPick = { index -> state.items.getOrNull(index)?.let(completion::pick) },
        listDescription = description,
        modifier = modifier,
    )
}

@Composable
internal fun completionRow(item: CompletionItem): CompletionRowUi = when (item) {
    is CompletionItem.Person -> CompletionRowUi(
        key = "@" + item.value.lowercase(),
        title = item.value,
        subtitle = item.rank,
        showAvatar = true,
        avatarUrl = item.avatarUrl,
        description = item.rank?.let { stringResource(R.string.completion_person_description, item.value, it) } ?: item.value,
        actionLabel = stringResource(R.string.completion_insert_mention, item.value),
    )
    is CompletionItem.TagItem -> {
        val posts = stringResource(R.string.completion_tag_posts, item.posts)
        CompletionRowUi(
            key = "#" + item.value.lowercase(),
            title = "#" + item.value,
            subtitle = posts,
            showAvatar = false,
            avatarUrl = null,
            description = stringResource(R.string.completion_tag_description, item.value, posts),
            actionLabel = stringResource(R.string.completion_insert_tag, item.value),
        )
    }
}
