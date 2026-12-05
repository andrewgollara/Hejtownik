package pl.hejtownik.android.ui.messages

import android.content.ClipData
import android.content.ClipDescription
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import pl.hejtownik.designsystem.component.DetailImageUi
import pl.hejtownik.designsystem.component.HejtoImageViewer
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import pl.hejtownik.android.R
import pl.hejtownik.android.messages.BubbleItem
import pl.hejtownik.android.messages.BubbleState
import pl.hejtownik.android.messages.AttachmentKind
import pl.hejtownik.android.messages.ChatItem
import pl.hejtownik.android.messages.ComposerBlock
import pl.hejtownik.android.messages.ConversationLoadState
import pl.hejtownik.android.messages.ConversationUiState
import pl.hejtownik.android.messages.ConversationViewModel
import pl.hejtownik.android.messages.DayItem
import pl.hejtownik.android.messages.MessageLinkDecision
import pl.hejtownik.android.messages.decideMessageLink
import pl.hejtownik.android.nav.ContentNavigation
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.android.ui.common.LoadNextNearTheEnd
import pl.hejtownik.android.ui.common.LoadingPanel
import pl.hejtownik.android.ui.common.NotFoundPanel
import pl.hejtownik.android.ui.feed.FeedErrorState
import pl.hejtownik.android.ui.openHejtoLink
import pl.hejtownik.android.ui.useractions.ReportHost
import pl.hejtownik.android.useractions.ReportViewModel
import pl.hejtownik.core.repo.MessagingProblem
import pl.hejtownik.core.repo.ReportTarget
import pl.hejtownik.designsystem.component.Avatar
import pl.hejtownik.designsystem.component.ChatBubbleState
import pl.hejtownik.designsystem.component.HejtoChatBubble
import pl.hejtownik.designsystem.component.HejtoChatDayLabel
import pl.hejtownik.designsystem.component.HejtoCommentField
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.theme.HejtoElevation
import pl.hejtownik.designsystem.component.HejtoLoadingIndicator
import pl.hejtownik.designsystem.component.HejtoState
import pl.hejtownik.designsystem.component.HejtoStateAction
import pl.hejtownik.designsystem.component.HejtoStateKind
import pl.hejtownik.designsystem.component.MessageAction
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.markdown.HejtoLink
import pl.hejtownik.designsystem.markdown.HejtoMarkdown
import pl.hejtownik.designsystem.markdown.openExternalUrl
import pl.hejtownik.designsystem.theme.HejtoCardMetrics
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget
import pl.hejtownik.android.messages.PreparedText

private fun sensitiveClip(text: String): ClipData = ClipData.newPlainText(null, text).also { clip ->
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    }
}

private const val HEJTO_MESSAGES_URL = "https://www.hejto.pl/wiadomosci"

@Composable
fun ConversationScreen(
    uuid: String,
    onBack: () -> Unit,
    navigation: ContentNavigation,
    onRequireLogin: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ConversationViewModel = koinViewModel(parameters = { parametersOf(uuid) }),
    reportViewModel: ReportViewModel = koinViewModel(),
) {
    SecureMessagesWindow()
    val pickedPictures = rememberPickedPictures()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.pollWhileShown() }
    }
    LaunchedEffect(state.finished) { if (state.finished) onBack() }

    val remaining = ConversationViewModel.MAX_IMAGES - state.images.size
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
    ConversationContent(
        state = state,
        pickedPictures = pickedPictures,
        onPickImages = openPicker,
        onRemoveImage = viewModel::removeImage,
        onBack = onBack,
        navigation = navigation,
        onDraft = viewModel::setDraft,
        onSend = viewModel::send,
        onRetryMessage = viewModel::retry,
        onRetryLoad = viewModel::retry,
        onLoadOlder = viewModel::loadOlder,
        onDeleteMessage = viewModel::deleteMessage,
        onArchive = viewModel::archive,
        onUnarchive = viewModel::unarchive,
        onDeleteConversation = viewModel::deleteConversation,
        onBlock = { viewModel.blockCounterpart(onRequireLogin) },
        onUnblock = { viewModel.unblockCounterpart(onRequireLogin) },
        onReport = { state.counterpart?.let { reportViewModel.start(ReportTarget.User(it), onRequireLogin) } },
        modifier = modifier,
    )
    ReportHost(viewModel = reportViewModel, onRequireLogin = onRequireLogin)
}

@Composable
fun ConversationContent(
    state: ConversationUiState,
    onBack: () -> Unit,
    navigation: ContentNavigation,
    onDraft: (String) -> Unit,
    onSend: () -> Unit,
    onRetryMessage: (localId: String) -> Unit,
    onRetryLoad: () -> Unit,
    onLoadOlder: () -> Unit,
    onDeleteMessage: (uuid: String) -> Unit,
    onArchive: () -> Unit,
    onUnarchive: () -> Unit,
    onDeleteConversation: () -> Unit,
    onBlock: () -> Unit,
    onUnblock: () -> Unit,
    onReport: () -> Unit,
    modifier: Modifier = Modifier,
    pickedPictures: PickedPictures? = null,
    onPickImages: () -> Unit = {},
    onRemoveImage: (id: Int) -> Unit = {},
) {

    var deletingMessage by remember { mutableStateOf<String?>(null) }
    var confirmDeleteConversation by remember { mutableStateOf(false) }
    var confirmBlock by remember { mutableStateOf(false) }
    var pendingLink by remember { mutableStateOf<MessageLinkDecision.Confirm?>(null) }
    var viewing by remember { mutableStateOf<ImageViewing?>(null) }
    val uriHandler = LocalUriHandler.current
    val onLink: (HejtoLink) -> Unit = { link ->
        when (val decision = decideMessageLink(link)) {
            is MessageLinkDecision.Open -> uriHandler.openHejtoLink(decision.link, navigation)
            is MessageLinkDecision.Confirm -> pendingLink = decision
            MessageLinkDecision.Refuse -> Unit
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            HejtoDetailTopBar(
                title = state.title,
                onBack = onBack,
                titleContent = { ConversationTitle(state = state, onOpenProfile = { state.counterpart?.let(navigation.openProfile) }) },
                actions = {
                    if (state.loadState == ConversationLoadState.Content) {
                        ConversationMenu(
                            state = state,
                            onOpenProfile = { state.counterpart?.let(navigation.openProfile) },
                            onArchive = onArchive,
                            onUnarchive = onUnarchive,
                            onAskDelete = { confirmDeleteConversation = true },
                            onAskBlock = { confirmBlock = true },
                            onUnblock = onUnblock,
                            onReport = onReport,
                        )
                    }
                },
            )
        },
        bottomBar = {
            if (state.loadState == ConversationLoadState.Content) {
                ComposerArea(state = state, pictures = pickedPictures, onDraft = onDraft, onSend = onSend, onRestore = onUnarchive, onPickImages = onPickImages, onRemoveImage = onRemoveImage)
            }
        },
        snackbarHost = { ShellSnackbarHost() },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            when (val load = state.loadState) {
                ConversationLoadState.Initial -> LoadingPanel(description = stringResource(R.string.conversation_loading))
                ConversationLoadState.AccessRequired -> Column(Modifier.verticalScroll(rememberScrollState())) {
                    HejtoState(
                        kind = HejtoStateKind.Locked,
                        title = stringResource(R.string.conversation_access_title),
                        body = stringResource(R.string.conversation_access_body),
                        action = { HejtoStateAction(text = stringResource(R.string.conversation_access_action), onClick = onBack) },
                    )
                }
                ConversationLoadState.Missing -> NotFoundPanel(
                    message = stringResource(R.string.conversation_missing_title),
                    backLabel = stringResource(R.string.detail_back),
                    onBack = onBack,
                )
                is ConversationLoadState.Error -> Column(Modifier.verticalScroll(rememberScrollState())) {
                    FeedErrorState(kind = load.kind, onRetry = onRetryLoad)
                }
                ConversationLoadState.Content -> Thread(
                    state = state,
                    onLink = onLink,
                    pictures = pickedPictures,
                    onOpenImage = { viewing = it },
                    onLoadOlder = onLoadOlder,
                    onRetryMessage = onRetryMessage,
                    onAskDeleteMessage = { deletingMessage = it },
                )
            }
        }
    }

    viewing?.let { shown -> HejtoImageViewer(images = shown.images, startIndex = shown.index, onDismiss = { viewing = null }) }
    deletingMessage?.let { messageUuid ->
        ConfirmDialog(
            title = stringResource(R.string.conversation_delete_message_title),
            text = stringResource(R.string.conversation_delete_message_text),
            confirm = stringResource(R.string.messages_delete_confirm),
            onConfirm = {
                deletingMessage = null
                onDeleteMessage(messageUuid)
            },
            onDismiss = { deletingMessage = null },
        )
    }
    if (confirmDeleteConversation) {
        ConfirmDialog(
            title = stringResource(R.string.messages_delete_confirm_title),
            text = stringResource(R.string.messages_delete_confirm_text),
            confirm = stringResource(R.string.messages_delete_confirm),
            onConfirm = {
                confirmDeleteConversation = false
                onDeleteConversation()
            },
            onDismiss = { confirmDeleteConversation = false },
        )
    }
    if (confirmBlock) {
        ConfirmDialog(
            title = stringResource(R.string.profile_block_confirm_title, state.counterpart.orEmpty()),
            text = stringResource(R.string.profile_block_confirm_text),
            confirm = stringResource(R.string.profile_block_confirm),
            onConfirm = {
                confirmBlock = false
                onBlock()
            },
            onDismiss = { confirmBlock = false },
        )
    }
    pendingLink?.let { link ->
        LinkConfirmDialog(
            host = link.host,
            internationalised = link.internationalised,
            onConfirm = {
                pendingLink = null

                uriHandler.openExternalUrl(link.url)
            },
            onDismiss = { pendingLink = null },
        )
    }
}

@Composable
private fun ConversationTitle(state: ConversationUiState, onOpenProfile: () -> Unit) {
    val open = stringResource(R.string.conversation_view_profile)
    val title = state.counterpart?.let { stringResource(R.string.profile_title_user, it) } ?: state.title
    Row(
        modifier = Modifier
            .heightIn(min = MinTouchTarget)
            .then(if (state.counterpart != null) Modifier.clickable(onClickLabel = open, role = Role.Button, onClick = onOpenProfile) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
    ) {
        Avatar(imageUrl = state.avatarUrl, name = state.title, size = HejtoCardMetrics.commentAvatar, decorative = true)
        Text(text = title, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ConversationMenu(
    state: ConversationUiState,
    onOpenProfile: () -> Unit,
    onArchive: () -> Unit,
    onUnarchive: () -> Unit,
    onAskDelete: () -> Unit,
    onAskBlock: () -> Unit,
    onUnblock: () -> Unit,
    onReport: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(HejtoIcons.More, contentDescription = stringResource(R.string.conversation_more))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (state.counterpart != null) {
                MenuItem(stringResource(R.string.conversation_view_profile)) { open = false; onOpenProfile() }
            }
            if (state.composerBlock == ComposerBlock.Archived) {
                MenuItem(stringResource(R.string.messages_restore)) { open = false; onUnarchive() }
            } else {
                MenuItem(stringResource(R.string.messages_archive)) { open = false; onArchive() }
            }
            if (state.counterpart != null) {
                MenuItem(stringResource(R.string.user_menu_report)) { open = false; onReport() }
                if (state.counterpartBlocked) {
                    MenuItem(stringResource(R.string.profile_unblock)) { open = false; onUnblock() }
                } else {
                    MenuItem(stringResource(R.string.profile_block)) { open = false; onAskBlock() }
                }
            }
            MenuItem(stringResource(R.string.messages_delete)) { open = false; onAskDelete() }
        }
    }
}

@Composable
private fun MenuItem(text: String, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(text) }, onClick = onClick)
}

@Composable
private fun Thread(
    state: ConversationUiState,
    onLink: (HejtoLink) -> Unit,
    pictures: PickedPictures?,
    onOpenImage: (ImageViewing) -> Unit,
    onLoadOlder: () -> Unit,
    onRetryMessage: (String) -> Unit,
    onAskDeleteMessage: (String) -> Unit,
) {
    val listState = rememberLazyListState()
    val newestFirst = remember(state.items) { state.items.asReversed() }
    LoadNextNearTheEnd(listState, listOf(state.items.size, state.hasOlder, state.loadingOlder, state.olderError), onLoadOlder)

    val newestKey = state.items.lastOrNull()?.key
    LaunchedEffect(newestKey) { if (listState.firstVisibleItemIndex <= 1) listState.scrollToItem(0) }
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val copy = stringResource(R.string.conversation_copy)
    val delete = stringResource(R.string.conversation_delete_message)
    LazyColumn(
        state = listState,
        reverseLayout = true,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = HejtoSpacing.s),
    ) {
        items(items = newestFirst, key = { it.key }, contentType = { if (it is DayItem) "day" else "bubble" }) { item ->
            when (item) {
                is DayItem -> HejtoChatDayLabel(item.label)
                is BubbleItem -> MessageBubble(
                    item = item,
                    author = state.title,
                    onLink = onLink,
                    pictures = pictures,
                    onOpenImage = onOpenImage,
                    onRetry = { onRetryMessage(item.key.removePrefix("pending:")) },
                    actions = buildList {
                        add(MessageAction(copy) {
                            val whole = item.text.full ?: item.text.text
                            scope.launch { clipboard.setClipEntry(ClipEntry(sensitiveClip(whole))) }
                        })
                        if (item.mine && item.uuid != null && item.state == BubbleState.Sent) {
                            add(MessageAction(delete) { onAskDeleteMessage(item.uuid) })
                        }
                    },
                )
            }
        }

        if (state.hasOlder || state.loadingOlder || state.olderError != null) {
            item(key = "#older", contentType = "older") { OlderFooter(state = state, onLoadOlder = onLoadOlder) }
        }
    }
}

@Composable
private fun OlderFooter(state: ConversationUiState, onLoadOlder: () -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        when {
            state.loadingOlder -> HejtoLoadingIndicator()
            else -> {
                if (state.olderError != null) {
                    Text(text = stringResource(R.string.conversation_older_failed), style = MaterialTheme.typography.bodyMedium)
                }
                TextButton(onClick = onLoadOlder, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                    Text(stringResource(R.string.conversation_older))
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(
    item: BubbleItem,
    author: String,
    onLink: (HejtoLink) -> Unit,
    pictures: PickedPictures?,
    onOpenImage: (ImageViewing) -> Unit,
    onRetry: () -> Unit,
    actions: List<MessageAction>,
) {

    var showAll by remember(item.key) { mutableStateOf(false) }
    val failed = item.state as? BubbleState.Failed
    val failure = failed?.problem
    val failureText = failed?.upload?.text() ?: failure?.text()
    HejtoChatBubble(
        mine = item.mine,
        author = author,
        time = item.time,
        state = when (item.state) {
            BubbleState.Sent -> ChatBubbleState.Sent
            BubbleState.Sending -> ChatBubbleState.Sending
            is BubbleState.Failed -> ChatBubbleState.Failed
        },
        failureText = failureText,
        onRetry = if (failure != null) onRetry else null,
        actions = actions,
    ) {
        BubbleText(text = item.text, showAll = showAll, onLink = onLink)
        if (item.text.truncated && !showAll) {
            TextButton(onClick = { showAll = true }, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.conversation_show_all)) }
        }

        val viewable = item.attachments.mapNotNull { picture -> picture.url?.let { DetailImageUi(url = it, fullUrl = picture.fullUrl ?: it) } }
        for (attachment in item.attachments) {
            when {
                attachment.localUri != null -> LocalPicture(attachment.localUri, pictures)
                attachment.url != null -> RemotePicture(attachment.url, onOpen = { onOpenImage(ImageViewing(viewable, viewable.indexOfFirst { it.url == attachment.url }.coerceAtLeast(0))) })
                else -> AttachmentLine(attachment.kind, onLink)
            }
        }
    }
}

@Composable
private fun BubbleText(text: PreparedText, showAll: Boolean, onLink: (HejtoLink) -> Unit) {
    val shown = if (showAll) text.full ?: text.text else text.text
    if (shown.isNotBlank()) {
        HejtoMarkdown(content = shown, onLinkClick = onLink, ink = LocalContentColor.current)
    }
}

@Composable
private fun AttachmentLine(kind: AttachmentKind, onLink: (HejtoLink) -> Unit) {
    val label = when (kind) {
        AttachmentKind.Image -> R.string.conversation_attachment_image
        AttachmentKind.Video -> R.string.conversation_attachment_video
        AttachmentKind.Other -> R.string.conversation_attachment_other
    }
    Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
        Text(text = stringResource(label), style = MaterialTheme.typography.labelLarge)
        Text(text = stringResource(R.string.conversation_attachment_hint), style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = { onLink(HejtoLink.External(HEJTO_MESSAGES_URL)) }, modifier = Modifier.heightIn(min = MinTouchTarget)) {
            Text(stringResource(R.string.conversation_attachment_open))
        }
    }
}

@Composable
private fun ComposerArea(
    state: ConversationUiState,
    pictures: PickedPictures?,
    onDraft: (String) -> Unit,
    onSend: () -> Unit,
    onRestore: () -> Unit,
    onPickImages: () -> Unit,
    onRemoveImage: (Int) -> Unit,
) {
    Surface(modifier = Modifier.fillMaxWidth(), color = HejtoElevation.Sticky.container()) {
        Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(Modifier.padding(horizontal = HejtoSpacing.screenMargin, vertical = HejtoSpacing.s), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
                when (state.composerBlock) {
                    ComposerBlock.None -> {
                        state.sendProblem?.let { problem ->
                            Text(text = problem.text(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                        state.uploadFailure?.let { failure ->
                            Text(text = failure.text(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                        PickedImages(state = state, pictures = pictures, onRemove = onRemoveImage)
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
                            IconButton(onClick = onPickImages, enabled = state.canAttachMore, modifier = Modifier.sizeIn(minWidth = MinTouchTarget, minHeight = MinTouchTarget)) {
                                Icon(HejtoIcons.AddPhoto, contentDescription = stringResource(R.string.conversation_attach))
                            }
                            Box(Modifier.weight(1f)) { WritingField(state = state, onDraft = onDraft, onSend = onSend) }
                        }
                    }
                    ComposerBlock.Archived -> {
                        Text(text = stringResource(R.string.conversation_archived_banner), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = onRestore, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.messages_restore)) }
                    }
                    ComposerBlock.Blocked -> Text(text = stringResource(R.string.conversation_blocked_banner), style = MaterialTheme.typography.bodyMedium)
                    ComposerBlock.Left -> Text(text = stringResource(R.string.conversation_left_banner), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun WritingField(state: ConversationUiState, onDraft: (String) -> Unit, onSend: () -> Unit) {
    val textState = remember { TextFieldState(initialText = state.draft) }
    var handledVersion by remember { mutableIntStateOf(state.draftVersion) }
    LaunchedEffect(textState) {
        snapshotFlow { textState.text.toString() }.collect(onDraft)
    }
    LaunchedEffect(state.draftVersion) {
        if (state.draftVersion != handledVersion) {
            handledVersion = state.draftVersion
            textState.setTextAndPlaceCursorAtEnd(state.draft)
        }
    }
    HejtoCommentField(
        textState = textState,
        onSend = onSend,
        canSend = state.canSend,
        sending = state.sending,
        hint = stringResource(R.string.conversation_composer_hint),
        sendLabel = stringResource(R.string.conversation_send),
        sendingDescription = stringResource(R.string.conversation_sending),
    )
}

@Composable
private fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.messages_cancel)) } },
    )
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun ConversationPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            val items: List<ChatItem> = listOf(
                DayItem("day:1", "Dzisiaj"),
                BubbleItem("1", "1", mine = false, text = PreparedText("Hej! Widziałaś nowy wpis o **Kotlinie**?", null), time = "10:41", attachments = emptyList(), state = BubbleState.Sent),
                BubbleItem("2", "2", mine = true, text = PreparedText("Tak, świetny. Dzięki za link!", null), time = "10:43", attachments = emptyList(), state = BubbleState.Sent),
                BubbleItem("pending:p1", null, mine = true, text = PreparedText("Napiszę wieczorem", null), time = null, attachments = emptyList(), state = BubbleState.Failed(MessagingProblem.Offline)),
            )
            ConversationContent(
                state = ConversationUiState(loadState = ConversationLoadState.Content, title = "anna_test", counterpart = "anna_test", items = items),
                onBack = {}, navigation = ContentNavigation.None, onDraft = {}, onSend = {}, onRetryMessage = {}, onRetryLoad = {}, onLoadOlder = {},
                onDeleteMessage = {}, onArchive = {}, onUnarchive = {}, onDeleteConversation = {}, onBlock = {}, onUnblock = {}, onReport = {},
            )
        }
    }
}
