@file:OptIn(ExperimentalMaterial3Api::class)

package pl.hejtownik.android.ui.summon

import android.content.ClipData
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import pl.hejtownik.android.R
import pl.hejtownik.android.summon.SummonPhase
import pl.hejtownik.android.summon.SummonRequest
import pl.hejtownik.android.summon.SummonUiState
import pl.hejtownik.android.summon.SummonViewModel
import pl.hejtownik.android.ui.feed.messageRes
import pl.hejtownik.android.ui.feed.stateKind
import pl.hejtownik.core.repo.EngagedGroup
import pl.hejtownik.core.repo.EngagedPartial
import pl.hejtownik.designsystem.component.HejtoLoadingIndicator
import pl.hejtownik.designsystem.component.HejtoSheetDefaults
import pl.hejtownik.designsystem.component.HejtoState
import pl.hejtownik.designsystem.component.rememberHejtoSheetState
import pl.hejtownik.designsystem.markdown.shareText
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget
import pl.hejtownik.android.ui.route.LeaveKind
import pl.hejtownik.android.ui.route.LocalExternalLeave

@Composable
fun SummonSheet(request: SummonRequest, onDismiss: () -> Unit) {
    val owner = remember { SheetStoreOwner() }
    DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
    val viewModel: SummonViewModel = koinViewModel(viewModelStoreOwner = owner, parameters = { parametersOf(request) })
    val state = viewModel.state.collectAsStateWithLifecycle().value
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val leave = LocalExternalLeave.current
    val scope = rememberCoroutineScope()
    val shareTitle = stringResource(R.string.summon_share_title)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberHejtoSheetState(),
        containerColor = HejtoSheetDefaults.containerColor,
        tonalElevation = HejtoSheetDefaults.tonalElevation,
        scrimColor = HejtoSheetDefaults.scrimColor,
    ) {
        SummonContent(
            state = state,
            onToggle = viewModel::toggle,
            onStart = viewModel::start,
            onCancel = viewModel::cancel,
            onBack = viewModel::back,
            onCopy = { text -> scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(null, text))) } },
            onShare = { text -> leave.request(LeaveKind.Share) { context.shareText(text, shareTitle) } },
            onClose = onDismiss,
        )
    }
}

private class SheetStoreOwner : ViewModelStoreOwner {
    override val viewModelStore: ViewModelStore = ViewModelStore()
}

@Composable
fun SummonContent(
    state: SummonUiState,
    onToggle: (EngagedGroup) -> Unit,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    onBack: () -> Unit,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(horizontal = HejtoSpacing.screenMargin, vertical = HejtoSpacing.xs),
    ) {
        Text(
            text = stringResource(R.string.summon_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
        )
        when (state.phase) {
            SummonPhase.Choosing -> Choosing(state, onToggle, onStart)
            SummonPhase.Running -> {
                HejtoLoadingIndicator(modifier = Modifier.fillMaxWidth().padding(vertical = HejtoSpacing.l))
                Text(stringResource(R.string.summon_progress, state.requests), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.summon_cancel)) }
            }
            SummonPhase.Failed -> state.error?.let { error ->
                HejtoState(
                    kind = error.stateKind(),
                    title = stringResource(error.messageRes),
                    action = {
                        Row {
                            TextButton(onClick = onStart, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.feed_retry)) }
                            TextButton(onClick = onBack, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.summon_again)) }
                        }
                    },
                )
            }
            SummonPhase.Done -> Done(state, onCopy, onShare, onBack)
        }
        TextButton(onClick = onClose, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.summon_close)) }
    }
}

@Composable
private fun Choosing(state: SummonUiState, onToggle: (EngagedGroup) -> Unit, onStart: () -> Unit) {
    Text(stringResource(R.string.summon_intro), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = HejtoSpacing.s))
    for ((group, label) in groupLabels()) {
        val checked = group in state.groups
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget)
                .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle(group) }),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = checked, onCheckedChange = null)
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = HejtoSpacing.s))
        }
    }
    Button(
        onClick = onStart,
        enabled = state.groups.isNotEmpty(),
        modifier = Modifier.padding(top = HejtoSpacing.s).heightIn(min = MinTouchTarget),
    ) { Text(stringResource(R.string.summon_generate)) }
}

@Composable
private fun groupLabels(): List<Pair<EngagedGroup, String>> = listOf(
    EngagedGroup.Commenters to stringResource(R.string.summon_group_commenters),
    EngagedGroup.PostLikers to stringResource(R.string.summon_group_post_likers),
    EngagedGroup.CommentLikers to stringResource(R.string.summon_group_comment_likers),
)

@Composable
private fun Done(state: SummonUiState, onCopy: (String) -> Unit, onShare: (String) -> Unit, onBack: () -> Unit) {
    var copied by remember { mutableStateOf<Int?>(null) }
    state.partial?.let { partial ->
        Text(
            text = stringResource(
                when (partial) {
                    EngagedPartial.RequestCap -> R.string.summon_partial_cap
                    EngagedPartial.RateLimited -> R.string.summon_partial_rate_limited
                    EngagedPartial.Failed -> R.string.summon_partial_failed
                },
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(vertical = HejtoSpacing.s),
        )
    }
    if (state.strings.isEmpty()) {
        Text(stringResource(R.string.summon_none), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = HejtoSpacing.s))
    } else {
        Text(
            stringResource(R.string.summon_count, state.count),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(vertical = HejtoSpacing.xs),
        )
        val total = state.strings.size
        state.strings.forEachIndexed { index, text ->
            val number = index + 1
            if (total > 1) Text(stringResource(R.string.summon_part, number, total), style = MaterialTheme.typography.labelLarge)
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = HejtoSpacing.xs))
            Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(HejtoSpacing.s), verticalAlignment = Alignment.CenterVertically) {
                val copyLabel = if (total > 1) stringResource(R.string.summon_copy_part, number) else stringResource(R.string.summon_copy)
                val shareLabel = if (total > 1) stringResource(R.string.summon_share_part, number) else stringResource(R.string.summon_share)
                Button(
                    onClick = {
                        onCopy(text)
                        copied = number
                    },
                    modifier = Modifier.heightIn(min = MinTouchTarget).semantics { contentDescription = copyLabel },
                ) { Text(stringResource(R.string.summon_copy)) }
                OutlinedButton(onClick = { onShare(text) }, modifier = Modifier.heightIn(min = MinTouchTarget).semantics { contentDescription = shareLabel }) {
                    Text(stringResource(R.string.summon_share))
                }
                if (copied == number) Text(stringResource(R.string.summon_copied), style = MaterialTheme.typography.labelMedium, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
        }
    }
    TextButton(onClick = onBack, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.summon_again)) }
}
