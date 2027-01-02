package pl.hejtownik.android.ui.moderation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.commandcenter.CommandCenterViewModel
import pl.hejtownik.android.moderation.ActionLogViewModel
import pl.hejtownik.android.moderation.ContentModerationViewModel
import pl.hejtownik.android.moderation.ModerationEffectTexts
import pl.hejtownik.android.moderation.ModerationTarget
import pl.hejtownik.android.nav.ContentNavigation
import pl.hejtownik.android.ui.SecureWindowWhile
import pl.hejtownik.android.ui.commandcenter.ActionLogSheet
import pl.hejtownik.android.ui.commandcenter.CommandCenterLinks
import pl.hejtownik.android.ui.commandcenter.CommandCenterScreen
import pl.hejtownik.android.ui.commandcenter.ModerateRequest
import pl.hejtownik.core.moderation.DecisionTarget
import pl.hejtownik.core.moderation.ModerationFlowState

@Composable
fun CommandCenterRoute(
    onBack: () -> Unit,
    onRoleLost: () -> Unit,
    navigation: ContentNavigation,
    onOpenAllReports: () -> Unit,
    onOpenReportGroup: (type: String, identifier: String) -> Unit,
    onOpenWatchEditor: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CommandCenterViewModel = koinViewModel(),
    moderationViewModel: ContentModerationViewModel = koinViewModel(),
    actionLogViewModel: ActionLogViewModel = koinViewModel(),
    moderationTexts: ModerationEffectTexts = koinInject(),
) {
    val links = rememberCommandCenterLinks(
        navigation, onOpenAllReports, onOpenReportGroup, moderationViewModel,
        onModerate = { viewModel.moderationRequested(it.isComment, it.id) },
    )
    var logOpen by rememberSaveable { mutableStateOf(false) }
    CommandCenterScreen(
        onBack = onBack,
        onRoleLost = onRoleLost,
        modifier = modifier,
        links = links,
        onOpenActionLog = { logOpen = true },
        onOpenWatchEditor = onOpenWatchEditor,
        viewModel = viewModel,
    )
    if (logOpen) {
        val entries by actionLogViewModel.entries.collectAsStateWithLifecycle()
        LaunchedEffect(Unit) { actionLogViewModel.refresh() }
        SecureWindowWhile(secure = true)
        ActionLogSheet(rows = entries.map { it.toRow() }, onClear = actionLogViewModel::clear, onClose = { logOpen = false })
    }
    val step by moderationViewModel.step.collectAsStateWithLifecycle()
    val flow by moderationViewModel.flowState.collectAsStateWithLifecycle()
    val sheetStep = step
    SecureWindowWhile(secure = sheetStep != null || flow != ModerationFlowState.Idle)
    if (sheetStep != null && flow == ModerationFlowState.Idle) {
        ContentModerationSheet(
            step = sheetStep,
            onChoose = moderationViewModel::choose,
            onEdit = { reason, text -> moderationViewModel.edit(reason, text) },
            onSubmit = moderationViewModel::submitInput,
            onClose = moderationViewModel::close,
        )
    }
    ModerationFlowHost(
        state = flow,
        texts = moderationTexts,
        onConfirm = moderationViewModel::confirm,
        onCancel = moderationViewModel::cancelConfirmation,
        onAcknowledge = {
            if (moderationViewModel.acknowledge()) {

                viewModel.moderationDone()
                viewModel.refresh()
            }
        },
    )
}

@Composable
internal fun rememberCommandCenterLinks(
    navigation: ContentNavigation,
    onOpenAllReports: () -> Unit,
    onOpenReportGroup: (type: String, identifier: String) -> Unit,
    moderationViewModel: ContentModerationViewModel,
    onModerate: (ModerateRequest) -> Unit = {},
): CommandCenterLinks {
    val level by moderationViewModel.moderatorLevel.collectAsStateWithLifecycle()
    val moderated by rememberUpdatedState(onModerate)
    return remember(navigation, moderationViewModel, level, onOpenAllReports, onOpenReportGroup) {
        CommandCenterLinks(
            openReportGroup = onOpenReportGroup,
            openAllReports = onOpenAllReports,
            openPost = navigation.openPost,
            openComment = navigation.openComment,
            openCommunity = navigation.openCommunity,
            openTag = navigation.openTag,
            openProfile = navigation.openProfile,
            canModerate = { moderationViewModel.offered(it.toTarget()) },
            moderate = {
                moderated(it)
                moderationViewModel.open(it.toTarget())
            },
        )
    }
}

private fun ModerateRequest.toTarget() = ModerationTarget(
    kind = if (isComment) DecisionTarget.Comment else DecisionTarget.Post,
    id = id,
    postSlug = postSlug,
    username = author,
    isDeleted = deleted,
)
