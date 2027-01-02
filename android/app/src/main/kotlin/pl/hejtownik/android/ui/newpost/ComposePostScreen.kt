@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package pl.hejtownik.android.ui.newpost

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import pl.hejtownik.android.account.ViewerStore
import coil3.ImageLoader
import coil3.compose.AsyncImage
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.image.createPickedImageLoader
import pl.hejtownik.android.image.isPickedImageModel
import pl.hejtownik.android.ui.owncontent.messageRes
import pl.hejtownik.android.route.viaProxy
import pl.hejtownik.android.ui.route.LocalRouteMode
import pl.hejtownik.android.newpost.AttachedImage
import pl.hejtownik.android.newpost.AttachmentStatus
import pl.hejtownik.android.newpost.ComposeField
import pl.hejtownik.android.newpost.ComposePostEvent
import pl.hejtownik.android.newpost.ComposePostUiState
import pl.hejtownik.android.newpost.ComposePostViewModel
import pl.hejtownik.android.newpost.FieldProblem
import pl.hejtownik.android.newpost.PollDraft
import pl.hejtownik.core.repo.NewPoll
import pl.hejtownik.designsystem.component.HejtoPoll
import pl.hejtownik.designsystem.component.PollOptionUi
import pl.hejtownik.designsystem.component.PollUi
import pl.hejtownik.android.owncontent.EditProblem
import pl.hejtownik.android.newpost.Phase
import pl.hejtownik.android.newpost.appendTag
import pl.hejtownik.android.newpost.PostKind
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.android.ui.StringSource
import pl.hejtownik.android.ui.community.CommunityPickerSheet
import pl.hejtownik.android.ui.render
import pl.hejtownik.designsystem.component.AttachmentStatusUi
import pl.hejtownik.designsystem.component.HejtoAttachmentThumbnail
import pl.hejtownik.android.editor.MAX_POST_DRAFTS
import pl.hejtownik.android.editor.MarkupLinkDialog
import pl.hejtownik.android.editor.MarkupPreview
import pl.hejtownik.android.editor.CompletionController
import pl.hejtownik.android.editor.CompletionPanel
import pl.hejtownik.android.editor.CompletionUi
import pl.hejtownik.android.editor.MarkupEditorState
import pl.hejtownik.android.editor.MarkupToolbar
import pl.hejtownik.android.editor.completionKeys
import pl.hejtownik.android.editor.rememberCompletion
import pl.hejtownik.android.editor.rememberCompletionController
import pl.hejtownik.android.editor.markupShortcuts
import pl.hejtownik.android.editor.rememberMarkupEditor
import pl.hejtownik.designsystem.component.HejtoCharacterCounter
import pl.hejtownik.designsystem.component.HejtoLoadingIndicator
import pl.hejtownik.designsystem.component.HejtoPreviewToggle
import pl.hejtownik.designsystem.component.HejtoPreviewBox
import pl.hejtownik.designsystem.component.HejtoProgressButton
import pl.hejtownik.designsystem.component.HejtoSwitchRow
import pl.hejtownik.designsystem.component.TagChip
import pl.hejtownik.designsystem.component.HejtoTopAppBarDefaults
import pl.hejtownik.designsystem.component.hejtoTopBarHeight
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.MinTouchTarget

private val SideMargin = 16.dp

@Composable
fun ComposePostScreen(
    onClose: () -> Unit,
    onRequireLogin: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ComposePostViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                ComposePostEvent.Close -> onClose()
            }
        }
    }
    val context = LocalContext.current

    val pickedImages = remember(context) { createPickedImageLoader(context) }
    DisposableEffect(pickedImages) { onDispose { pickedImages.shutdown() } }


    val remaining = state.maxImages - state.images.size
    val pickSeveral = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = remaining.coerceAtLeast(2)),
    ) { uris -> viewModel.addImages(uris.map { it.toString() }) }
    val pickOne = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.addImages(listOf(uri.toString()))
    }
    val openPicker: () -> Unit = {
        val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        if (remaining >= 2) pickSeveral.launch(request) else pickOne.launch(request)
    }


    BackHandler(enabled = state.hasDraft || state.phase == Phase.Publishing) { viewModel.requestClose() }


    var pickingCommunity by remember { mutableStateOf(false) }
    if (pickingCommunity) {
        CommunityPickerSheet(
            selectedSlug = state.community?.slug,
            requiredType = state.kind.wire,
            onPick = viewModel::onCommunityPicked,
            onDismiss = { pickingCommunity = false },
        )
    }

    ComposePostContent(
        state = state,
        pickedImageLoader = pickedImages,
        onKindChange = viewModel::onKindChange,
        onOpenCommunityPicker = { pickingCommunity = true },
        onForgetCommunity = viewModel::forgetCommunity,
        onTitleChange = viewModel::onTitleChange,
        onLinkChange = viewModel::onLinkChange,
        onTextChange = viewModel::onTextChange,
        onNsfwChange = viewModel::onNsfwChange,
        onPickImages = openPicker,
        onRemoveImage = viewModel::removeImage,
        onPublish = { viewModel.publish(onRequireLogin) },
        onClose = viewModel::requestClose,
        onDiscard = viewModel::discard,
        onKeepEditing = viewModel::keepEditing,
        onSaveDraft = viewModel::saveDraftAndClose,
        initialSelection = viewModel.savedSelection(),
        onSelectionChange = viewModel::onSelectionChange,
        initialPreviewing = viewModel.savedPreviewing(),
        onPreviewingChange = viewModel::onPreviewingChange,
        onRetryLoad = viewModel::retryLoad,
        poll = PollActions(onToggle = viewModel::onPollToggle, onChange = viewModel::onPollChange),
        completion = rememberCompletionController(),
        modifier = modifier,
    )
}

@Composable
fun ComposePostContent(
    state: ComposePostUiState,
    pickedImageLoader: ImageLoader?,
    onKindChange: (PostKind) -> Unit,
    onOpenCommunityPicker: () -> Unit,
    onForgetCommunity: () -> Unit,
    onTitleChange: (String) -> Unit,
    onLinkChange: (String) -> Unit,
    onTextChange: (String) -> Unit,
    onNsfwChange: (Boolean) -> Unit,
    onPickImages: () -> Unit,
    onRemoveImage: (Int) -> Unit,
    onPublish: () -> Unit,
    onClose: () -> Unit,
    onDiscard: () -> Unit,
    onKeepEditing: () -> Unit,
    modifier: Modifier = Modifier,
    onSaveDraft: () -> Unit = {},
    initialSelection: Pair<Int, Int> = state.text.length to state.text.length,
    onSelectionChange: (Int, Int) -> Unit = { _, _ -> },
    initialPreviewing: Boolean = false,
    onPreviewingChange: (Boolean) -> Unit = {},
    onRetryLoad: () -> Unit = {},
    poll: PollActions? = null,
    completion: CompletionController? = null,
) {
    val publishing = state.phase == Phase.Publishing
    val editing = state.isEdit
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (editing) R.string.own_edit_post_title else R.string.compose_title), modifier = Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(onClick = onClose, enabled = !publishing) {
                        Icon(HejtoIcons.Close, contentDescription = stringResource(if (editing) R.string.compose_edit_close else R.string.compose_close))
                    }
                },
                actions = {
                    HejtoProgressButton(
                        text = stringResource(if (editing) R.string.own_edit_save else R.string.compose_publish),
                        onClick = onPublish,
                        loading = publishing,
                        enabled = state.canPublish,
                        loadingDescription = stringResource(if (editing) R.string.own_edit_saving else R.string.compose_publishing),
                        modifier = Modifier.padding(end = 8.dp),
                    )
                },
                colors = HejtoTopAppBarDefaults.colors(),
                expandedHeight = hejtoTopBarHeight(),
            )
        },


        snackbarHost = { ShellSnackbarHost(Modifier.windowInsetsPadding(WindowInsets.ime.exclude(WindowInsets.navigationBars))) },
    ) { innerPadding ->
        if (state.phase == Phase.Loading) {
            LoadingPost(state.loadProblem, onRetryLoad, Modifier.fillMaxSize().padding(innerPadding).padding(SideMargin))
            return@Scaffold
        }

        val textState = remember {
            TextFieldState(
                initialText = state.text,
                initialSelection = TextRange(initialSelection.first.coerceIn(0, state.text.length), initialSelection.second.coerceIn(0, state.text.length)),
            )
        }
        val editor = rememberMarkupEditor(textState)
        val completionUi = rememberCompletion(editor, completion)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding(),
        ) {

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = SideMargin, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                state.error?.let { error ->
                    val resources = LocalContext.current.resources
                    val ban by koinInject<ViewerStore>().ban.collectAsStateWithLifecycle()
                    ErrorBanner(error.render(StringSource { id, args -> resources.getString(id, *args) }, ban, editing = editing, viaProxy = LocalRouteMode.current.viaProxy))
                }

                if (!editing) {
                    KindSelector(selected = state.kind, onSelect = onKindChange, enabled = !publishing)
                    CommunityChooser(state = state, onClick = onOpenCommunityPicker, onForget = onForgetCommunity, enabled = !publishing)
                }
                if (state.kind == PostKind.Link) {
                    LinkFields(state = state, onTitleChange = onTitleChange, onLinkChange = onLinkChange, enabled = !publishing, showLink = !editing)
                }
                PostTextField(state = state, textState = textState, editor = editor, completion = completionUi, onTextChange = onTextChange, enabled = !publishing, onSelectionChange = onSelectionChange, initialPreviewing = initialPreviewing, onPreviewingChange = onPreviewingChange)
                if (state.budget.showsCounter) HejtoCharacterCounter(state.budget)
                if (poll != null && state.offersPoll) PollSection(state = state, actions = poll, enabled = !publishing)
                Text(
                    text = stringResource(R.string.compose_hint_format),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.compose_hint_tags),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HejtoSwitchRow(
                    label = stringResource(R.string.compose_nsfw_label),
                    supportingText = stringResource(R.string.compose_nsfw_hint),
                    checked = state.nsfw,
                    onCheckedChange = onNsfwChange,
                    enabled = !publishing,
                )
                Attachments(state = state, pickedImageLoader = pickedImageLoader, onPick = onPickImages, onRemove = onRemoveImage)
                if (!editing) DraftSection(state = state, onSaveDraft = onSaveDraft, enabled = !publishing)
            }
            CompletionPanel(completionUi, Modifier.padding(horizontal = SideMargin, vertical = 4.dp))
        }
    }
    if (state.confirmingDiscard) DiscardDialog(editing = editing, onDiscard = onDiscard, onKeepEditing = onKeepEditing)
}

@Composable
internal fun DraftSection(state: ComposePostUiState, onSaveDraft: () -> Unit, enabled: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.images.isNotEmpty()) {
            Text(
                text = stringResource(R.string.compose_draft_pictures_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (state.draftsFull) {
            Text(
                text = stringResource(R.string.compose_drafts_full_note, MAX_POST_DRAFTS),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        OutlinedButton(onClick = onSaveDraft, enabled = enabled && state.canSaveDraft, modifier = Modifier.heightIn(min = MinTouchTarget)) {
            Text(stringResource(R.string.compose_save_draft))
        }
    }
}

class PollActions(val onToggle: (Boolean) -> Unit, val onChange: (PollDraft) -> Unit)

private val PollTextLimit = InputTransformation {
    if (length > NewPoll.MAX_TEXT) {

        val keep = NewPoll.cut(asCharSequence().toString(), NewPoll.MAX_TEXT).length
        replace(keep, length, "")
    }
}

@Composable
internal fun PollSection(state: ComposePostUiState, actions: PollActions, enabled: Boolean) {
    val poll = state.poll
    if (poll == null) {
        OutlinedButton(onClick = { actions.onToggle(true) }, enabled = enabled, modifier = Modifier.heightIn(min = MinTouchTarget)) {
            Icon(HejtoIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(stringResource(R.string.compose_poll_add), modifier = Modifier.padding(start = 8.dp))
        }
        return
    }
    val question = remember { TextFieldState(initialText = poll.question) }
    val options = remember { mutableStateListOf<TextFieldState>().apply { poll.options.forEach { add(TextFieldState(initialText = it)) } } }
    LaunchedEffect(question, options) {
        snapshotFlow { PollDraft(question.text.toString(), options.map { it.text.toString() }) }.collect(actions.onChange)
    }
    var previewing by remember { mutableStateOf(false) }
    val problem = state.fieldProblems[ComposeField.Poll]
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.compose_poll_heading),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            HejtoPreviewToggle(previewing = previewing, onPreviewingChange = { previewing = it })
            TextButton(onClick = { actions.onToggle(false) }, enabled = enabled, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                Text(stringResource(R.string.compose_poll_remove))
            }
        }
        if (previewing) {
            val texts = PollDraft(question.text.toString(), options.map { it.text.toString() }).toNewPoll()
            HejtoPreviewBox(modifier = Modifier.heightIn(min = 120.dp)) {
                HejtoPoll(
                    poll = PollUi(
                        uuid = "preview",
                        title = texts.question,
                        options = texts.answers.mapIndexed { index, text -> PollOptionUi(num = index + 1, title = text, votes = 0, percent = 0) },
                        totalVotes = 0,
                        voting = true,
                    ),
                    onVote = {},
                )
            }
        } else {
            PollTextField(
                state = question,
                label = stringResource(R.string.compose_poll_question_label),
                enabled = enabled,
                isError = problem != null && poll.question.isBlank(),
            )
            options.forEachIndexed { index, option ->
                val number = (index + 1).toString()
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    PollTextField(
                        state = option,
                        label = stringResource(R.string.compose_poll_option_label, number),
                        enabled = enabled,
                        isError = problem != null && poll.options.getOrNull(index)?.isBlank() == true,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = { options.removeAt(index) },
                        enabled = enabled && options.size > NewPoll.MIN_OPTIONS,
                        modifier = Modifier.size(MinTouchTarget),
                    ) {
                        Icon(HejtoIcons.Close, contentDescription = stringResource(R.string.compose_poll_option_remove, number))
                    }
                }
            }
            OutlinedButton(
                onClick = { options.add(TextFieldState()) },
                enabled = enabled && options.size < NewPoll.MAX_OPTIONS,
                modifier = Modifier.heightIn(min = MinTouchTarget),
            ) {
                Icon(HejtoIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.compose_poll_option_add), modifier = Modifier.padding(start = 8.dp))
            }
        }
        if (problem != null) {
            val resources = LocalContext.current.resources
            Text(
                text = problem.render(ComposeField.Poll, state.kind, StringSource { id, args -> resources.getString(id, *args) }),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        Text(
            text = stringResource(R.string.compose_poll_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PollTextField(state: TextFieldState, label: String, enabled: Boolean, isError: Boolean, modifier: Modifier = Modifier) {
    OutlinedTextField(
        state = state,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        label = { Text(label) },
        lineLimits = TextFieldLineLimits.SingleLine,
        inputTransformation = PollTextLimit,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        isError = isError,
        supportingText = { Text(stringResource(R.string.compose_poll_count, state.text.length.toString(), NewPoll.MAX_TEXT.toString())) },
    )
}

@Composable
private fun LoadingPost(problem: EditProblem?, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
        if (problem == null) {
            HejtoLoadingIndicator()
        } else {
            Text(
                text = stringResource(problem.messageRes),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            if (problem != EditProblem.NotAllowed && problem != EditProblem.Gone) {
                Button(onClick = onRetry, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.compose_edit_retry)) }
            }
        }
    }
}

@Composable
private fun PostTextField(
    state: ComposePostUiState,
    textState: TextFieldState,
    editor: MarkupEditorState,
    completion: CompletionUi?,
    onTextChange: (String) -> Unit,
    enabled: Boolean,
    onSelectionChange: (Int, Int) -> Unit,
    initialPreviewing: Boolean,
    onPreviewingChange: (Boolean) -> Unit,
) {


    var previewing by remember { mutableStateOf(initialPreviewing) }
    LaunchedEffect(previewing) { if (previewing) completion?.dismiss() }
    LaunchedEffect(textState) { snapshotFlow { textState.text.toString() }.collect(onTextChange) }
    LaunchedEffect(textState) { snapshotFlow { textState.selection }.collect { onSelectionChange(it.min, it.max) } }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { if (!previewing) MarkupToolbar(editor, enabled = enabled) }
            HejtoPreviewToggle(
                previewing = previewing,
                onPreviewingChange = {
                    previewing = it
                    onPreviewingChange(it)
                },
            )
        }
        if (previewing) {
            HejtoPreviewBox(modifier = Modifier.heightIn(min = 120.dp)) { MarkupPreview(text = textState.text.toString()) }
        } else {
            OutlinedTextField(
                state = textState,
                inputTransformation = editor.inputTransformation,
                modifier = Modifier.fillMaxWidth().markupShortcuts(editor).completionKeys(completion),
                enabled = enabled,
                label = { Text(stringResource(if (state.kind == PostKind.Link) R.string.compose_link_text_label else R.string.compose_text_label)) },
                placeholder = { Text(stringResource(if (state.kind == PostKind.Link) R.string.compose_link_text_placeholder else R.string.compose_text_placeholder)) },
                lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 6),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                isError = state.fieldProblems.containsKey(ComposeField.Text),
                supportingText = problemText(state, ComposeField.Text),
            )
        }
        MarkupLinkDialog(editor)


        if (enabled && state.tagSuggestions.isNotEmpty()) {
            val addLabel = stringResource(R.string.compose_tag_suggestion_add)
            Text(
                text = stringResource(R.string.compose_tag_suggestions_heading),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (tag in state.tagSuggestions) {
                    TagChip(
                        tag = tag,
                        onClick = { textState.setTextAndPlaceCursorAtEnd(appendTag(textState.text.toString(), tag)) },
                        onClickLabel = addLabel,
                    )
                }
            }
        }
    }
}

@Composable
private fun problemText(state: ComposePostUiState, field: ComposeField): (@Composable () -> Unit)? {
    val problem = state.fieldProblems[field] ?: return null
    val resources = LocalContext.current.resources
    val text = problem.render(field, state.kind, StringSource { id, args -> resources.getString(id, *args) })
    return { Text(text) }
}

@Composable
private fun KindSelector(selected: PostKind, onSelect: (PostKind) -> Unit, enabled: Boolean) {
    val kinds = PostKind.entries
    val groupDescription = stringResource(R.string.compose_kind_label)
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth().semantics { contentDescription = groupDescription }) {
        kinds.forEachIndexed { index, kind ->
            SegmentedButton(
                selected = kind == selected,
                onClick = { onSelect(kind) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = kinds.size),
                enabled = enabled,
                modifier = Modifier.heightIn(min = MinTouchTarget),
            ) {
                Text(stringResource(if (kind == PostKind.Link) R.string.compose_kind_link else R.string.compose_kind_discussion))
            }
        }
    }
}

@Composable
private fun CommunityChooser(state: ComposePostUiState, onClick: () -> Unit, onForget: () -> Unit, enabled: Boolean) {
    val community = state.community
    val problem = state.fieldProblems[ComposeField.Community]
    val description = if (community == null) {
        stringResource(R.string.compose_community_chip_empty_description)
    } else {
        stringResource(R.string.compose_community_chip_description, community.name)
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = stringResource(R.string.compose_community_heading),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics { heading() },
        )
        AssistChip(
            onClick = onClick,
            enabled = enabled,
            label = { Text(community?.name ?: stringResource(R.string.compose_community_choose)) },
            trailingIcon = { Icon(HejtoIcons.ExpandMore, contentDescription = null, modifier = Modifier.size(18.dp)) },
            modifier = Modifier.semantics { contentDescription = description },
        )
        if (problem != null) {
            val resources = LocalContext.current.resources
            Text(
                text = problem.render(ComposeField.Community, state.kind, StringSource { id, args -> resources.getString(id, *args) }),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            if (state.offerToForgetCommunity) {
                TextButton(onClick = onForget, enabled = enabled, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                    Text(stringResource(R.string.compose_community_forget))
                }
            }
        } else {
            val dropped = state.droppedCommunity
            Text(
                text = if (community == null && dropped != null) {
                    stringResource(R.string.compose_community_dropped_hint, dropped.name)
                } else {
                    stringResource(R.string.compose_community_hint)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

@Composable
private fun LinkFields(state: ComposePostUiState, onTitleChange: (String) -> Unit, onLinkChange: (String) -> Unit, enabled: Boolean, showLink: Boolean = true) {

    val titleState = remember { TextFieldState(initialText = state.title) }
    LaunchedEffect(titleState) { snapshotFlow { titleState.text.toString() }.collect(onTitleChange) }
    val linkState = remember { TextFieldState(initialText = state.link) }
    LaunchedEffect(linkState) { snapshotFlow { linkState.text.toString() }.collect(onLinkChange) }
    if (showLink) {
        OutlinedTextField(
            state = linkState,
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            label = { Text(stringResource(R.string.compose_link_label)) },
            placeholder = { Text(stringResource(R.string.compose_link_placeholder)) },
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri),
            isError = state.fieldProblems.containsKey(ComposeField.Link),
            supportingText = problemText(state, ComposeField.Link),
        )
    }
    OutlinedTextField(
        state = titleState,
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        label = { Text(stringResource(R.string.compose_title_label)) },
        lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        isError = state.fieldProblems.containsKey(ComposeField.Title),
        supportingText = problemText(state, ComposeField.Title)
            ?: {
                Text(stringResource(R.string.compose_title_count, state.title.trim().length.toString(), ComposePostViewModel.MAX_TITLE_LENGTH.toString()))
            },
    )
}

@Composable
private fun ErrorBanner(text: String) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Assertive },
    ) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
            Icon(
                imageVector = HejtoIcons.Error,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(20.dp),
            )
            Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
        }
    }
}

@Composable
private fun Attachments(
    state: ComposePostUiState,
    pickedImageLoader: ImageLoader?,
    onPick: () -> Unit,
    onRemove: (Int) -> Unit,
) {
    val publishing = state.phase == Phase.Publishing
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = stringResource(R.string.compose_images_heading),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = stringResource(R.string.compose_images_count, state.images.size.toString(), state.maxImages.toString()),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedButton(onClick = onPick, enabled = state.canAttachMore && !publishing) {
            Icon(HejtoIcons.AddPhoto, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(stringResource(R.string.compose_images_add), modifier = Modifier.padding(start = 8.dp))
        }
        if (state.kind == PostKind.Link) {
            Text(
                text = stringResource(R.string.compose_link_images_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        state.fieldProblems[ComposeField.Images]?.let { problem ->
            val resources = LocalContext.current.resources
            Text(
                text = problem.render(ComposeField.Images, state.kind, StringSource { id, args -> resources.getString(id, *args) }),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (state.images.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                state.images.forEachIndexed { index, image ->
                    Thumbnail(
                        image = image,
                        number = index + 1,
                        total = state.images.size,
                        loader = pickedImageLoader,
                        removeEnabled = !publishing,
                        onRemove = { onRemove(image.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun Thumbnail(image: AttachedImage, number: Int, total: Int, loader: ImageLoader?, removeEnabled: Boolean, onRemove: () -> Unit) {
    HejtoAttachmentThumbnail(
        status = when (image.status) {
            AttachmentStatus.Idle -> AttachmentStatusUi.Idle
            AttachmentStatus.Uploading -> AttachmentStatusUi.Uploading
            is AttachmentStatus.Uploaded -> AttachmentStatusUi.Uploaded
            is AttachmentStatus.Failed -> AttachmentStatusUi.Failed
        },
        description = stringResource(R.string.compose_image_description, number.toString(), total.toString()),
        onRemove = onRemove,
        removeEnabled = removeEnabled,
    ) {
        if (isPickedImageModel(image.uri)) {
            if (loader != null) {
                AsyncImage(
                    model = image.uri,
                    imageLoader = loader,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else if (image.uri.isNotBlank()) {

            AsyncImage(model = image.uri, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun DiscardDialog(editing: Boolean, onDiscard: () -> Unit, onKeepEditing: () -> Unit) {
    AlertDialog(
        onDismissRequest = onKeepEditing,
        title = { Text(stringResource(if (editing) R.string.compose_edit_discard_title else R.string.compose_discard_title)) },
        text = { Text(stringResource(if (editing) R.string.compose_edit_discard_body else R.string.compose_discard_body)) },
        confirmButton = { TextButton(onClick = onDiscard) { Text(stringResource(R.string.compose_discard_confirm)) } },
        dismissButton = { TextButton(onClick = onKeepEditing) { Text(stringResource(R.string.compose_discard_cancel)) } },
    )
}
