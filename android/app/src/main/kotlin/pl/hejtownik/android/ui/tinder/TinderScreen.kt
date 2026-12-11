package pl.hejtownik.android.ui.tinder

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.settings.LocalSettingsStore
import pl.hejtownik.android.tinder.TinderCard
import pl.hejtownik.android.tinder.TinderLoad
import pl.hejtownik.android.tinder.TinderMatch
import pl.hejtownik.android.tinder.TinderUiState
import pl.hejtownik.android.tinder.TinderViewModel
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.android.ui.common.LoadingPanel
import pl.hejtownik.android.ui.feed.FeedErrorState
import pl.hejtownik.android.ui.messages.SecureMessagesWindow
import pl.hejtownik.designsystem.component.Avatar
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.component.HejtoState
import pl.hejtownik.designsystem.component.HejtoStateAction
import pl.hejtownik.designsystem.component.HejtoStateKind
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.motion.LocalReducedMotion
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget
import kotlin.math.abs
import kotlin.math.sign

class TinderActions(
    val onMatch: () -> Unit = {},
    val onPass: () -> Unit = {},
    val onUndo: () -> Unit = {},
    val onDismissMatch: () -> Unit = {},
    val onShowRejectedAgain: () -> Unit = {},
    val onForgetMatch: (String) -> Unit = {},
    val onForgetEverything: () -> Unit = {},
    val onOpenMessages: () -> Unit = {},
    val onRetry: () -> Unit = {},
)

@Composable
fun TinderScreen(
    onBack: () -> Unit,
    onOpenMessages: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TinderViewModel = koinViewModel(),
) {
    SecureMessagesWindow()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val enabled = koinInject<LocalSettingsStore>().settings.collectAsStateWithLifecycle().value.hejtoTinder
    LaunchedEffect(enabled) { if (!enabled) onBack() }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.reloadIfWaiting() }
    }
    TinderContent(
        state = state,
        actions = TinderActions(
            onMatch = viewModel::match,
            onPass = viewModel::pass,
            onUndo = viewModel::undo,
            onDismissMatch = viewModel::dismissMatch,
            onShowRejectedAgain = viewModel::showRejectedAgain,
            onForgetMatch = viewModel::forgetMatch,
            onForgetEverything = viewModel::forgetEverything,
            onOpenMessages = onOpenMessages,
            onRetry = viewModel::load,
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
                TinderLoad.Loading -> LoadingPanel(description = stringResource(R.string.tinder_loading))
                TinderLoad.NotSignedIn -> CenteredState {
                    HejtoState(HejtoStateKind.Locked, title = stringResource(R.string.tinder_signed_out_title), body = stringResource(R.string.tinder_signed_out_body))
                }
                TinderLoad.NeedsMessages -> CenteredState {
                    HejtoState(
                        kind = HejtoStateKind.Empty,
                        title = stringResource(R.string.tinder_needs_title),
                        body = stringResource(R.string.tinder_needs_body),
                        action = { HejtoStateAction(text = stringResource(R.string.tinder_needs_action), onClick = actions.onOpenMessages) },
                    )
                }
                is TinderLoad.Failed -> CenteredState { FeedErrorState(kind = load.error, onRetry = actions.onRetry) }
                TinderLoad.Ready -> if (matchesOpen) MatchesList(state.matches, actions) else Deck(state, actions)
            }
        }
    }
    state.justMatched?.let { MatchMoment(it, onClose = actions.onDismissMatch) }
}

@Composable
private fun CenteredState(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { content() }
}

@Composable
private fun Deck(state: TinderUiState, actions: TinderActions) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(HejtoSpacing.screenMargin),
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.l),
    ) {
        JokeNote()
        val card = state.current
        if (card == null) {
            HejtoState(
                kind = HejtoStateKind.Celebrating,
                title = stringResource(R.string.tinder_end_title),
                body = stringResource(R.string.tinder_end_body),
                action = if (state.hasPasses) ({ HejtoStateAction(text = stringResource(R.string.tinder_end_again), onClick = actions.onShowRejectedAgain) }) else null,
            )
            if (state.canUndo) UndoButton(onClick = actions.onUndo, modifier = Modifier.align(Alignment.CenterHorizontally))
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
private fun JokeNote() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Text(
            text = stringResource(R.string.tinder_joke_note),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(HejtoSpacing.m),
        )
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
    val description = if (card.rank != null) {
        stringResource(R.string.tinder_card_description, card.name, card.rank, card.snippet)
    } else {
        stringResource(R.string.tinder_card_description_no_rank, card.name, card.snippet)
    }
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
                Avatar(imageUrl = card.avatarUrl, name = card.name, size = AvatarSize, decorative = true)
                Text(card.name, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                if (card.rank != null) {
                    Text(card.rank, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
                }
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(HejtoSpacing.m), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
                        Text(stringResource(R.string.tinder_last_message), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(card.snippet, style = MaterialTheme.typography.bodyLarge, maxLines = SnippetLines, overflow = TextOverflow.Ellipsis)
                    }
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
private const val SnippetLines = 4
private val AvatarSize = HejtoSpacing.xxxl * 2.5f

@Composable
private fun MatchMoment(card: TinderCard, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        icon = { Icon(HejtoIcons.Star, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(HejtoSpacing.xxxl)) },
        title = { Text(stringResource(R.string.tinder_match_title), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
        text = { Text(stringResource(R.string.tinder_match_note, card.name), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(onClick = onClose, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.tinder_match_close)) } },
    )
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
                Avatar(imageUrl = match.avatarUrl, name = match.username, decorative = true)
                Text(match.username, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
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
