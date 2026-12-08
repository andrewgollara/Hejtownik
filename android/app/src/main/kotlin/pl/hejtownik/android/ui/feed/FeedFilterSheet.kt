@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package pl.hejtownik.android.ui.feed

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.community.CommunityPick
import pl.hejtownik.android.community.decodePick
import pl.hejtownik.android.community.encode
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.feed.FeedTypeFilter
import pl.hejtownik.android.feed.FeedViewModel
import pl.hejtownik.android.feed.TagPickerState
import pl.hejtownik.android.feed.TagPickerViewModel
import pl.hejtownik.android.feed.normalizeTag
import pl.hejtownik.android.ui.community.CommunityPickerSheet
import pl.hejtownik.designsystem.component.HejtoRemovableChip
import pl.hejtownik.designsystem.component.HejtoChoiceChip
import pl.hejtownik.designsystem.component.HejtoLoadingIndicator
import pl.hejtownik.designsystem.component.HejtoRemovableTagChip
import pl.hejtownik.designsystem.component.HejtoSheetDefaults
import pl.hejtownik.designsystem.component.hejtoSheetMinHeight
import pl.hejtownik.designsystem.component.TagChip
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme
import androidx.compose.foundation.text.input.KeyboardActionHandler
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
fun FeedFilterSheet(
    appliedTags: List<String>,
    appliedType: FeedTypeFilter,
    appliedCommunity: CommunityPick?,
    onApply: (tags: List<String>, type: FeedTypeFilter, community: CommunityPick?) -> Unit,
    onDismiss: () -> Unit,
    viewModel: TagPickerViewModel = koinViewModel(),
) {
    val picker by viewModel.state.collectAsStateWithLifecycle()
    val draft = rememberSaveable(saver = TagDraftSaver) { appliedTags.toMutableStateList() }

    var draftTypeName by rememberSaveable { mutableStateOf(appliedType.name) }
    val draftType = FeedTypeFilter.fromSavedName(draftTypeName) ?: FeedTypeFilter.All

    var draftCommunityText by rememberSaveable { mutableStateOf(appliedCommunity?.encode().orEmpty()) }
    val draftCommunity = decodePick(draftCommunityText)
    var showCommunityPicker by rememberSaveable { mutableStateOf(false) }
    val query = rememberTextFieldState()
    LaunchedEffect(query) {
        snapshotFlow { query.text.toString() }.collect(viewModel::setQuery)
    }

    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val scope = rememberCoroutineScope()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = HejtoSheetDefaults.containerColor,
        tonalElevation = HejtoSheetDefaults.tonalElevation,
        scrimColor = HejtoSheetDefaults.scrimColor,
    ) {
        FeedFilterSheetContent(
            picker = picker,
            query = query,
            draft = draft,
            type = draftType,
            onTypeChange = { draftTypeName = it.name },
            community = draftCommunity,
            onChooseCommunity = { showCommunityPicker = true },
            onRemoveCommunity = { draftCommunityText = "" },
            onApply = {
                onApply(FeedViewModel.cleanTags(draft.toList()), draftType, draftCommunity)

                scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
            },
            onLoadMore = viewModel::loadMore,
            onRetry = viewModel::retry,
            modifier = Modifier.hejtoSheetMinHeight(),
        )
    }
    if (showCommunityPicker) {
        CommunityPickerSheet(
            selectedSlug = draftCommunity?.slug,
            onPick = { draftCommunityText = it.encode() },
            onDismiss = { showCommunityPicker = false },
        )
    }
}

private val TagDraftSaver = listSaver<SnapshotStateList<String>, String>(
    save = { it.toList() },
    restore = { it.toMutableStateList() },
)

@Composable
fun FeedFilterSheetContent(
    picker: TagPickerState,
    query: TextFieldState,
    draft: SnapshotStateList<String>,
    type: FeedTypeFilter,
    onTypeChange: (FeedTypeFilter) -> Unit,
    community: CommunityPick?,
    onChooseCommunity: () -> Unit,
    onRemoveCommunity: () -> Unit,
    onApply: () -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {

    val typed = normalizeTag(query.text.toString())
    val addLabel = stringResource(R.string.tags_add)
    fun add(raw: String) {
        val tag = normalizeTag(raw) ?: return
        if (tag !in draft) draft.add(tag)
        query.clearText()
    }

    Column(modifier.fillMaxWidth().imePadding()) {
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(text = stringResource(R.string.filters_sheet_title), style = MaterialTheme.typography.titleLarge)

            Text(
                text = stringResource(R.string.feed_type_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            FlowRow(
                modifier = Modifier.selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.chipGap),
            ) {
                for (filter in FeedTypeFilter.entries) {
                    HejtoChoiceChip(
                        label = stringResource(TypeFilterLabels.getValue(filter)),
                        selected = filter == type,
                        onClick = { onTypeChange(filter) },
                    )
                }
            }

            Text(
                text = stringResource(R.string.filters_community_heading),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.chipGap), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (community != null) {
                    HejtoRemovableChip(
                        label = community.name,
                        description = stringResource(R.string.filters_community_remove, community.name),
                        onRemove = onRemoveCommunity,
                    )
                }
                OutlinedButton(onClick = onChooseCommunity, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                    Text(stringResource(if (community == null) R.string.filters_community_choose else R.string.filters_community_change))
                }
            }

            Text(
                text = stringResource(R.string.filters_tags_heading),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                state = query,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.tags_search_label)) },
                leadingIcon = { Icon(HejtoIcons.Search, contentDescription = null) },
                lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Done,
                ),
                onKeyboardAction = KeyboardActionHandler { typed?.let(::add) },
            )

            if (draft.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.tags_selected_heading),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (tag in draft.toList()) {
                        HejtoRemovableTagChip(tag = tag, onRemove = { draft.remove(tag) })
                    }
                }
            }

            Text(
                text = stringResource(if (query.text.isBlank()) R.string.tags_popular_heading else R.string.tags_suggestions_heading),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Suggestions(picker = picker, typed = typed, draft = draft, addLabel = addLabel, onAdd = ::add, onLoadMore = onLoadMore, onRetry = onRetry)
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(
                onClick = {
                    draft.clear()
                    onTypeChange(FeedTypeFilter.All)
                    onRemoveCommunity()
                },
                modifier = Modifier.heightIn(min = MinTouchTarget),
                enabled = draft.isNotEmpty() || type != FeedTypeFilter.All || community != null,
            ) {
                Text(stringResource(R.string.tags_clear))
            }
            Button(onClick = onApply, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                Text(stringResource(R.string.tags_apply))
            }
        }
    }
}

@Composable
private fun Suggestions(
    picker: TagPickerState,
    typed: String?,
    draft: List<String>,
    addLabel: String,
    onAdd: (String) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
) {
    val offered = picker.suggestions.filter { it !in draft }

    val typedChip = typed?.takeIf { it !in draft && it !in picker.suggestions }
    when {
        picker.loading && picker.suggestions.isEmpty() -> Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
            HejtoLoadingIndicator()
        }
        picker.error != null && picker.suggestions.isEmpty() -> ErrorWithRetry(picker.error, onRetry)
        else -> {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                typedChip?.let { TagChip(tag = it, onClick = { onAdd(it) }, onClickLabel = addLabel) }
                for (tag in offered) {
                    TagChip(tag = tag, onClick = { onAdd(tag) }, onClickLabel = addLabel)
                }
            }
            if (offered.isEmpty() && typedChip == null && !picker.loading) {
                Text(
                    text = stringResource(R.string.tags_none_found),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            when {
                picker.error != null -> ErrorWithRetry(picker.error, onRetry)
                picker.appending || picker.loading -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { HejtoLoadingIndicator() }
                !picker.endReached && picker.suggestions.isNotEmpty() -> TextButton(onClick = onLoadMore, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                    Text(stringResource(R.string.tags_more))
                }
            }
        }
    }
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
private fun FeedFilterSheetContentPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            FeedFilterSheetContent(
                picker = TagPickerState(
                    suggestions = listOf("polityka", "heheszki", "kotlin", "android", "zdrowie", "sport"),
                    loading = false,
                ),
                query = rememberTextFieldState(),
                draft = listOf("kotlin").toMutableStateList(),
                type = FeedTypeFilter.Link,
                onTypeChange = {},
                community = CommunityPick("memy", "Memy"),
                onChooseCommunity = {},
                onRemoveCommunity = {},
                onApply = {},
                onLoadMore = {},
                onRetry = {},
            )
        }
    }
}
