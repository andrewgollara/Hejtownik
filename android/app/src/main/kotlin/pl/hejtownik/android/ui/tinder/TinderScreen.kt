@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package pl.hejtownik.android.ui.tinder

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.awaitCancellation
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.tinder.TinderCard
import pl.hejtownik.android.tinder.TinderGate
import pl.hejtownik.android.tinder.TinderLoad
import pl.hejtownik.android.tinder.TinderMatch
import pl.hejtownik.android.tinder.TinderMatchSheet
import pl.hejtownik.android.tinder.TinderNotice
import pl.hejtownik.android.tinder.TinderNoticeKind
import pl.hejtownik.android.tinder.TinderPost
import pl.hejtownik.android.tinder.TinderPosts
import pl.hejtownik.android.tinder.TinderProblem
import pl.hejtownik.android.tinder.TinderUiState
import pl.hejtownik.android.tinder.TinderViewModel
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.android.ui.feed.FeedErrorState
import pl.hejtownik.android.ui.profile.RankChip
import pl.hejtownik.core.repo.SessionStep
import pl.hejtownik.core.words.MatchLevel
import pl.hejtownik.designsystem.component.Avatar
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.component.HejtoLoadingIndicator
import pl.hejtownik.designsystem.component.HejtoSheetDefaults
import pl.hejtownik.designsystem.component.HejtoState
import pl.hejtownik.designsystem.component.HejtoStateAction
import pl.hejtownik.designsystem.component.HejtoStateKind
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.motion.LocalReducedMotion
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget
import java.text.DateFormat
import java.util.Date
import kotlin.math.abs
import kotlin.math.sign

class TinderActions(
    val onMatch: () -> Unit = {},
    val onPass: () -> Unit = {},
    val onUndo: () -> Unit = {},
    val onDismissSheet: () -> Unit = {},
    val onShowRejectedAgain: () -> Unit = {},
    val onForgetMatch: (String) -> Unit = {},
    val onForgetEverything: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onSearchFurther: () -> Unit = {},
    val onOpenMatch: (String) -> Unit = {},
    val onOpenProfile: (String) -> Unit = {},
    val onOpenPost: (String) -> Unit = {},
    val onRetryPosts: () -> Unit = {},
)

@Composable
fun TinderScreen(
    onBack: () -> Unit,
    onOpenProfile: (String) -> Unit,
    onOpenPost: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TinderViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val enabled by koinInject<TinderGate>().enabled.collectAsStateWithLifecycle()
    LaunchedEffect(enabled) { if (!enabled) onBack() }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.start()
            try {
                awaitCancellation()
            } finally {
                viewModel.stop()
            }
        }
    }
    TinderContent(
        state = state,
        actions = TinderActions(
            onMatch = viewModel::match,
            onPass = viewModel::pass,
            onUndo = viewModel::undo,
            onDismissSheet = viewModel::dismissSheet,
            onShowRejectedAgain = viewModel::showRejectedAgain,
            onForgetMatch = viewModel::forgetMatch,
            onForgetEverything = viewModel::forgetEverything,
            onRetry = viewModel::retry,
            onSearchFurther = viewModel::searchFurther,
            onOpenMatch = viewModel::openMatch,
            onOpenProfile = { name ->
                viewModel.dismissSheet()
                onOpenProfile(name)
            },
            onOpenPost = { slug ->
                viewModel.dismissSheet()
                onOpenPost(slug)
            },
            onRetryPosts = viewModel::retryPosts,
        ),
        onBack = onBack,
        modifier = modifier,
        snackbarHost = { ShellSnackbarHost() },
    )
}

@Composable
fun TinderContent(
    state: TinderUiState,
    actions: TinderActions,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHost: @Composable () -> Unit = {},
) {
    var showingMatches by rememberSaveable { mutableStateOf(false) }
    val matchesOpen = showingMatches && state.load == TinderLoad.Ready
    BackHandler(enabled = matchesOpen) { showingMatches = false }
    Scaffold(
        modifier = modifier,
        snackbarHost = snackbarHost,
        topBar = {
            HejtoDetailTopBar(
                title = stringResource(if (matchesOpen) R.string.tinder_matches_title else R.string.tinder_title),
                onBack = { if (matchesOpen) showingMatches = false else onBack() },
                actions = {
                    if (state.load == TinderLoad.Ready && !matchesOpen) {
                        IconButton(onClick = { showingMatches = true }, modifier = Modifier.size(MinTouchTarget)) {
                            Icon(HejtoIcons.Star, contentDescription = stringResource(R.string.tinder_matches_action, state.matches.size))
                        }
                    }
                },
            )
        },
    ) { inner ->
        Box(Modifier.padding(inner).fillMaxSize()) {
            when (val load = state.load) {
                is TinderLoad.Building -> Building(load)
                TinderLoad.NotSignedIn -> CenteredState {
                    HejtoState(HejtoStateKind.Locked, title = stringResource(R.string.tinder_signed_out_title), body = stringResource(R.string.tinder_signed_out_body))
                }
                is TinderLoad.Failed -> CenteredState {
                    when (load.problem) {
                        TinderProblem.RanksNotRecognised -> HejtoState(
                            kind = HejtoStateKind.Empty,
                            title = stringResource(R.string.tinder_ranks_title),
                            body = stringResource(R.string.tinder_ranks_body),
                        )
                        TinderProblem.Offline -> FeedErrorState(kind = FeedError.Network, onRetry = actions.onRetry)
                        TinderProblem.Server -> FeedErrorState(kind = FeedError.Server, onRetry = actions.onRetry)
                    }
                }
                TinderLoad.Ready -> if (matchesOpen) MatchesList(state.matches, actions) else Deck(state, actions)
            }
        }
    }
    state.sheet?.let { MatchSheet(it, actions) }
}

@Composable
private fun CenteredState(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { content() }
}

@Composable
private fun Building(load: TinderLoad.Building) {
    val step = stringResource(
        when (load.step) {
            SessionStep.ReadingOwn -> R.string.tinder_building_own
            SessionStep.Searching -> R.string.tinder_building_search
            SessionStep.Comparing -> R.string.tinder_building_compare
        },
    )
    val people = if (load.people > 0) stringResource(R.string.tinder_building_people, load.people) else null
    Column(
        modifier = Modifier.fillMaxSize().padding(HejtoSpacing.screenMargin).semantics(mergeDescendants = true) {
            contentDescription = listOfNotNull(step, people).joinToString(". ")
        },
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HejtoLoadingIndicator()
        Text(step, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        if (people != null) Text(people, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Deck(state: TinderUiState, actions: TinderActions) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(HejtoSpacing.screenMargin),
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.l),
    ) {
        state.notice?.let { NoticeLine(it) }
        val card = state.current
        if (card == null) {
            if (state.reading) {
                Building(TinderLoad.Building(SessionStep.Comparing, 0))
            } else {
                HejtoState(
                    kind = HejtoStateKind.Celebrating,
                    title = stringResource(R.string.tinder_end_title),
                    body = stringResource(R.string.tinder_end_body),
                    action = if (state.hasPasses) ({ HejtoStateAction(text = stringResource(R.string.tinder_end_again), onClick = actions.onShowRejectedAgain) }) else null,
                )
                if (state.canSearchFurther) {
                    OutlinedButton(onClick = actions.onSearchFurther, modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = MinTouchTarget)) {
                        Text(stringResource(R.string.tinder_end_further))
                    }
                }
                if (state.canUndo) UndoButton(onClick = actions.onUndo, modifier = Modifier.align(Alignment.CenterHorizontally))
            }
        } else {
            key(card.username) { SwipeCard(card, state.canUndo, actions) }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
            ) {
                OutlinedButton(onClick = actions.onPass, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                    Icon(HejtoIcons.Close, contentDescription = null, modifier = Modifier.padding(end = HejtoSpacing.xs))
                    Text(stringResource(R.string.tinder_action_pass))
                }
                UndoButton(onClick = actions.onUndo, enabled = state.canUndo)
                Button(onClick = actions.onMatch, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                    Icon(HejtoIcons.Check, contentDescription = null, modifier = Modifier.padding(end = HejtoSpacing.xs))
                    Text(stringResource(R.string.tinder_action_match))
                }
            }
        }
        Text(
            text = stringResource(R.string.tinder_footer),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun UndoButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    TextButton(onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = MinTouchTarget)) {
        Icon(HejtoIcons.Undo, contentDescription = null, modifier = Modifier.padding(end = HejtoSpacing.xs))
        Text(stringResource(R.string.tinder_action_undo))
    }
}

@Composable
private fun NoticeLine(notice: TinderNotice) {
    val until = notice.untilMillis?.let { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it)) }
    val text = when (notice.kind) {
        TinderNoticeKind.ColdStart -> stringResource(R.string.tinder_notice_cold_start)
        TinderNoticeKind.NoWords -> stringResource(R.string.tinder_notice_no_words)
        TinderNoticeKind.Offline -> stringResource(R.string.tinder_notice_offline)
        TinderNoticeKind.RateLimited -> if (until != null) stringResource(R.string.tinder_notice_rate_limited_until, until) else stringResource(R.string.tinder_notice_rate_limited)
        TinderNoticeKind.Cooldown -> if (until != null) stringResource(R.string.tinder_notice_cooldown, until) else stringResource(R.string.tinder_notice_rate_limited)
        TinderNoticeKind.DailyCap -> if (until != null) stringResource(R.string.tinder_notice_daily_cap_until, until) else stringResource(R.string.tinder_notice_daily_cap)
        TinderNoticeKind.Refused -> if (until != null) stringResource(R.string.tinder_notice_refused_until, until) else stringResource(R.string.tinder_notice_refused)
        TinderNoticeKind.RefusedSeveral -> if (until != null) stringResource(R.string.tinder_notice_refused_several_until, until) else stringResource(R.string.tinder_notice_refused_several)
        TinderNoticeKind.Rejected -> stringResource(R.string.tinder_notice_rejected)
    }.let { line ->
        val refusal = notice.refusal
        when {
            refusal == null -> line
            refusal.status > 0 -> line + " " + stringResource(R.string.tinder_notice_cause, refusal.status, refusal.path)
            else -> line + " " + stringResource(R.string.tinder_notice_cause_no_status, refusal.path)
        }
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(text = text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(HejtoSpacing.m))
    }
}

@Composable
private fun MatchLevel.label(): String = stringResource(
    when (this) {
        MatchLevel.Strong -> R.string.tinder_level_strong
        MatchLevel.Good -> R.string.tinder_level_good
        MatchLevel.Some -> R.string.tinder_level_some
    },
)

@Composable
private fun WordChips(chips: List<String>, modifier: Modifier = Modifier, centered: Boolean = true) {
    if (chips.isEmpty()) return
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s, if (centered) Alignment.CenterHorizontally else Alignment.Start),
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs),
    ) {
        for (chip in chips) {
            Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                Text(chip, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = HejtoSpacing.m, vertical = HejtoSpacing.xs), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private const val DecideShare = 0.3f
private const val FlingMinShare = 0.1f
private const val FlingPxPerSecond = 1500f

@Composable
private fun SwipeCard(card: TinderCard, canUndo: Boolean, actions: TinderActions) {
    val reduced = LocalReducedMotion.current
    var dragX by remember { mutableFloatStateOf(0f) }
    var width by remember { mutableFloatStateOf(1f) }
    val level = card.level?.label()
    val base = when {
        level != null && card.rank != null -> stringResource(R.string.tinder_card_description, card.username, card.rank, level)
        level != null -> stringResource(R.string.tinder_card_description_no_rank, card.username, level)
        card.rank != null -> stringResource(R.string.tinder_card_description_no_level, card.username, card.rank)
        else -> card.username
    }
    val description = if (card.chips.isEmpty()) base else stringResource(R.string.tinder_card_description_words, base, card.chips.joinToString(", "))
    val matchLabel = stringResource(R.string.tinder_action_match)
    val passLabel = stringResource(R.string.tinder_action_pass)
    val undoLabel = stringResource(R.string.tinder_action_undo)

    suspend fun settle(target: Float) {
        if (reduced) dragX = target else animate(dragX, target) { value, _ -> dragX = value }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
            .graphicsLayer {
                translationX = dragX
                rotationZ = if (reduced) 0f else dragX / width * TiltDegrees
            }
            .draggable(
                state = rememberDraggableState { delta -> dragX += delta },
                orientation = Orientation.Horizontal,
                onDragStopped = { velocity ->
                    val decided = when {
                        dragX > width * DecideShare || (velocity > FlingPxPerSecond && dragX > width * FlingMinShare) -> 1f
                        dragX < -width * DecideShare || (velocity < -FlingPxPerSecond && dragX < -width * FlingMinShare) -> -1f
                        else -> 0f
                    }
                    if (decided == 0f) {
                        settle(0f)
                    } else {
                        settle(decided * width * 1.2f)
                        if (decided > 0f) actions.onMatch() else actions.onPass()
                        dragX = 0f
                    }
                },
            )
            .clearAndSetSemantics {
                contentDescription = description
                customActions = buildList {
                    add(CustomAccessibilityAction(matchLabel) { actions.onMatch(); true })
                    add(CustomAccessibilityAction(passLabel) { actions.onPass(); true })
                    if (canUndo) add(CustomAccessibilityAction(undoLabel) { actions.onUndo(); true })
                }
            },
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = HejtoSpacing.xs,
        shadowElevation = HejtoSpacing.xs,
    ) {
        Box {
            Column(
                modifier = Modifier.fillMaxWidth().padding(HejtoSpacing.xl),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m),
            ) {
                Avatar(imageUrl = card.avatarUrl, name = card.username, size = AvatarSize, decorative = true)
                Text(card.username, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                if (card.rank != null) RankChip(rank = card.rank, colorHex = null)
                if (level != null) Text(level, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
                if (card.chips.isNotEmpty()) {
                    Text(stringResource(R.string.tinder_shared_words), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    WordChips(card.chips, Modifier.fillMaxWidth())
                }
            }
            val pull = (abs(dragX) / (width * DecideShare)).coerceIn(0f, 1f)
            if (pull > 0f) {
                Icon(
                    imageVector = if (dragX > 0f) HejtoIcons.Check else HejtoIcons.Close,
                    contentDescription = null,
                    tint = if (dragX > 0f) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    modifier = Modifier.align(if (sign(dragX) > 0f) Alignment.TopStart else Alignment.TopEnd).padding(HejtoSpacing.l).size(HejtoSpacing.xxl).graphicsLayer { alpha = pull },
                )
            }
        }
    }
}

private const val TiltDegrees = 12f
private val AvatarSize = HejtoSpacing.xxxl * 2.5f

@Composable
private fun MatchSheet(sheet: TinderMatchSheet, actions: TinderActions) {
    ModalBottomSheet(
        onDismissRequest = actions.onDismissSheet,
        containerColor = HejtoSheetDefaults.containerColor,
        tonalElevation = HejtoSheetDefaults.tonalElevation,
        scrimColor = HejtoSheetDefaults.scrimColor,
    ) {
        MatchSheetContent(sheet, actions)
    }
}

@Composable
fun MatchSheetContent(sheet: TinderMatchSheet, actions: TinderActions, modifier: Modifier = Modifier) {
    val match = sheet.match
    Column(
        modifier = modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = HejtoSpacing.l).padding(bottom = HejtoSpacing.xl),
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.m), verticalAlignment = Alignment.CenterVertically) {
            Avatar(imageUrl = match.avatarUrl, name = match.username, decorative = true)
            Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
                Text(stringResource(R.string.tinder_match_title, match.username), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                if (match.rank != null) RankChip(rank = match.rank, colorHex = null)
            }
        }
        if (match.chips.isNotEmpty()) {
            Text(stringResource(R.string.tinder_shared_words), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            WordChips(match.chips, Modifier.fillMaxWidth(), centered = false)
        }
        Text(stringResource(R.string.tinder_match_posts), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        when (val posts = sheet.posts) {
            TinderPosts.Loading -> HejtoLoadingIndicator(Modifier.align(Alignment.CenterHorizontally))
            TinderPosts.Empty -> Text(stringResource(R.string.tinder_match_no_posts), style = MaterialTheme.typography.bodyMedium)
            TinderPosts.Offline -> {
                Text(stringResource(R.string.tinder_match_offline), style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = actions.onRetryPosts, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.tinder_match_retry)) }
            }
            is TinderPosts.Loaded -> posts.posts.forEach { PostRow(it, actions.onOpenPost) }
        }
        Button(onClick = { actions.onOpenProfile(match.username) }, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget)) {
            Text(stringResource(R.string.tinder_match_profile))
        }
        TextButton(onClick = actions.onDismissSheet, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.tinder_match_next)) }
    }
}

@Composable
private fun PostRow(post: TinderPost, onOpen: (String) -> Unit) {
    val date = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(post.dateMillis))
    Column(
        modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget).clickable { onOpen(post.slug) }.padding(vertical = HejtoSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs),
    ) {
        Text(post.title.ifEmpty { post.slug }, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val line = (listOf(date) + post.tags.map { "#$it" }).joinToString("  ")
        Text(line, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun MatchesList(matches: List<TinderMatch>, actions: TinderActions) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(HejtoSpacing.screenMargin),
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
    ) {
        item { Text(stringResource(R.string.tinder_matches_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (matches.isEmpty()) {
            item { Text(stringResource(R.string.tinder_matches_empty), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(vertical = HejtoSpacing.l)) }
        }
        items(matches, key = { it.username }) { match ->
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.m),
            ) {
                Row(
                    modifier = Modifier.weight(1f).heightIn(min = MinTouchTarget).clickable { actions.onOpenMatch(match.username) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.m),
                ) {
                    Avatar(imageUrl = match.avatarUrl, name = match.username, decorative = true)
                    Column(Modifier.weight(1f)) {
                        Text(match.username, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val line = listOfNotNull(match.rank, match.chips.takeIf { it.isNotEmpty() }?.joinToString(", ")).joinToString(" · ")
                        if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                IconButton(onClick = { actions.onForgetMatch(match.username) }, modifier = Modifier.size(MinTouchTarget)) {
                    Icon(HejtoIcons.Close, contentDescription = stringResource(R.string.tinder_forget_match, match.username))
                }
            }
        }
        item {
            OutlinedButton(onClick = actions.onForgetEverything, modifier = Modifier.padding(top = HejtoSpacing.l).heightIn(min = MinTouchTarget)) {
                Text(stringResource(R.string.tinder_forget_all))
            }
        }
    }
}
