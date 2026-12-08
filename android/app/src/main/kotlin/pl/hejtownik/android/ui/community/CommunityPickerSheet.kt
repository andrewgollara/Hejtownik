@file:OptIn(ExperimentalMaterial3Api::class)

package pl.hejtownik.android.ui.community

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import pl.hejtownik.android.R
import pl.hejtownik.android.community.CommunityPick
import pl.hejtownik.android.community.CommunityPickerState
import pl.hejtownik.android.community.CommunityPickerViewModel
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.ui.feed.messageRes
import pl.hejtownik.designsystem.component.HejtoLoadingIndicator
import pl.hejtownik.designsystem.component.hejtoSheetMinHeight
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
fun CommunityPickerSheet(
    selectedSlug: String?,
    onPick: (CommunityPick) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    requiredType: String? = null,
    onClear: (() -> Unit)? = null,
    viewModel: CommunityPickerViewModel = koinViewModel(key = "community-picker-${requiredType.orEmpty()}", parameters = { parametersOf(requiredType) }),
) {
    val picker by viewModel.state.collectAsStateWithLifecycle()
    val query = rememberTextFieldState()
    LaunchedEffect(query) {
        snapshotFlow { query.text.toString() }.collect(viewModel::setQuery)
    }

    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val scope = rememberCoroutineScope()

    val finish: (() -> Unit) -> Unit = { action -> scope.launch { sheetState.hide() }.invokeOnCompletion { cause -> if (cause == null) action() } }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, modifier = modifier) {
        CommunityPickerContent(
            picker = picker,
            query = query,
            selectedSlug = selectedSlug,
            onPick = { pick -> finish { onPick(pick); onDismiss() } },
            onClear = onClear?.let { clear -> { finish { clear(); onDismiss() } } },
            onLoadMore = viewModel::loadMore,
            onRetry = viewModel::retry,
            modifier = Modifier.hejtoSheetMinHeight(),
        )
    }
}

@Composable
fun CommunityPickerContent(
    picker: CommunityPickerState,
    query: TextFieldState,
    selectedSlug: String?,
    onPick: (CommunityPick) -> Unit,
    onClear: (() -> Unit)?,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val searching = picker.query.isNotBlank()

    val pinnedSlugs = picker.pinned.mapTo(HashSet()) { it.slug }
    val listed = if (searching) picker.communities else picker.communities.filter { it.slug !in pinnedSlugs }
    Column(modifier.fillMaxWidth().imePadding()) {
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.community_picker_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            OutlinedTextField(
                state = query,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.community_picker_search_label)) },
                leadingIcon = { Icon(HejtoIcons.Search, contentDescription = null) },
                lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Search,
                ),
            )
            if (onClear != null) {
                OutlinedButton(onClick = onClear, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                    Text(stringResource(R.string.community_picker_clear))
                }
            }
            if (!searching && picker.pinned.isNotEmpty()) {
                Heading(stringResource(R.string.community_picker_pinned_heading))
                for (pick in picker.pinned) CommunityRow(pick, selected = pick.slug == selectedSlug, onPick = onPick)
            }
            Heading(stringResource(if (searching) R.string.community_picker_results_heading else R.string.community_picker_all_heading))
            when {
                picker.loading && picker.communities.isEmpty() -> Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
                    HejtoLoadingIndicator()
                }
                picker.error != null && picker.communities.isEmpty() -> ErrorWithRetry(picker.error, onRetry)
                else -> {
                    for (pick in listed) CommunityRow(pick, selected = pick.slug == selectedSlug, onPick = onPick)
                    if (listed.isEmpty() && !picker.loading && (searching || picker.pinned.isEmpty())) {
                        Text(
                            text = stringResource(R.string.community_picker_none_found),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    when {
                        picker.error != null -> ErrorWithRetry(picker.error, onRetry)
                        picker.appending || picker.loading -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { HejtoLoadingIndicator() }
                        !picker.endReached && picker.communities.isNotEmpty() -> TextButton(onClick = onLoadMore, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                            Text(stringResource(R.string.community_picker_more))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun CommunityRow(pick: CommunityPick, selected: Boolean, onPick: (CommunityPick) -> Unit) {
    val chooseLabel = stringResource(R.string.community_picker_choose_action)
    val selectedLabel = stringResource(R.string.community_picker_selected)
    ListItem(
        headlineContent = { Text(pick.name) },
        trailingContent = if (selected) {
            { Icon(HejtoIcons.Check, contentDescription = selectedLabel) }
        } else {
            null
        },
        modifier = Modifier
            .heightIn(min = MinTouchTarget)
            .clickable(onClickLabel = chooseLabel) { onPick(pick) },
    )
}

@Composable
private fun ErrorWithRetry(kind: FeedError, onRetry: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = stringResource(kind.messageRes), style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = MinTouchTarget)) {
            Text(stringResource(R.string.feed_retry))
        }
    }
}

@PreviewLightDark
@Composable
private fun CommunityPickerContentPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            CommunityPickerContent(
                picker = CommunityPickerState(
                    pinned = listOf(CommunityPick("hydepark", "Hydepark"), CommunityPick("memy", "Memy")),
                    communities = listOf(CommunityPick("ciekawostki", "Ciekawostki"), CommunityPick("hydepark", "Hydepark"), CommunityPick("sport", "Sport")),
                    loading = false,
                ),
                query = rememberTextFieldState(),
                selectedSlug = "memy",
                onPick = {},
                onClear = null,
                onLoadMore = {},
                onRetry = {},
            )
        }
    }
}
