package pl.hejtownik.android.ui.commandcenter

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import pl.hejtownik.android.R
import pl.hejtownik.android.commandcenter.PanelMarks
import pl.hejtownik.android.commandcenter.TileView
import pl.hejtownik.designsystem.component.HejtoAgeUnit
import pl.hejtownik.designsystem.component.hejtoAge
import pl.hejtownik.designsystem.component.rememberHejtoShimmer
import pl.hejtownik.designsystem.component.HejtoSkeletonLine
import pl.hejtownik.designsystem.text.polishPluralString
import pl.hejtownik.designsystem.theme.HejtoElevation
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget
import pl.hejtownik.designsystem.theme.hejtoLayer
import kotlinx.coroutines.delay
import kotlin.time.Duration

@Composable
internal fun WidgetCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = MaterialTheme.shapes.medium
    Column(
        modifier = modifier.fillMaxWidth().hejtoLayer(HejtoElevation.Card, shape).clip(shape).padding(HejtoSpacing.m),
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
        content = content,
    )
}

@Composable
internal fun WidgetSkeleton(rows: Int, description: String, modifier: Modifier = Modifier) {
    val shimmer = rememberHejtoShimmer()
    val line = MaterialTheme.shapes.extraSmall
    Column(modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description }, verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m)) {
        repeat(rows) {
            Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
                HejtoSkeletonLine(0.55f, 14.dp, line, shimmer)
                HejtoSkeletonLine(0.9f, 12.dp, line, shimmer)
                HejtoSkeletonLine(0.4f, 12.dp, line, shimmer)
            }
        }
    }
}

@Composable
internal fun WidgetError(label: String, view: TileView, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val reason = stringResource(R.string.command_center_error_title, failureText(view.failure))
    val last = view.age?.let { stringResource(R.string.command_center_error_last, ageShort(it)) } ?: stringResource(R.string.command_center_error_never)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
        Column(Modifier.clearAndSetSemantics { contentDescription = "$label. $reason, $last" }, verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
            Text(reason, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            Text(last, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Button(onClick = onRetry, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.command_center_retry)) }
    }
}

@Composable
internal fun StaleNote(age: Duration?, modifier: Modifier = Modifier) {
    if (age == null) return
    Text(
        text = stringResource(R.string.command_center_stale_note, ageShort(age)),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

internal enum class ChipTone { Neutral, Notice, Bad }

@Composable
internal fun LabelChip(text: String, tone: ChipTone = ChipTone.Neutral, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val (container, content) = when (tone) {
        ChipTone.Neutral -> scheme.surfaceVariant to scheme.onSurfaceVariant
        ChipTone.Notice -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        ChipTone.Bad -> scheme.errorContainer to scheme.onErrorContainer
    }
    Surface(modifier = modifier, color = container, contentColor = content, shape = RoundedCornerShape(percent = 50)) {
        Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1, modifier = Modifier.padding(horizontal = HejtoSpacing.s, vertical = 2.dp))
    }
}

@Composable
internal fun spokenAge(age: Duration): String {
    val parsed = hejtoAge(age.inWholeMilliseconds)
    return when (parsed.unit) {
        HejtoAgeUnit.Seconds -> stringResource(R.string.command_center_spoken_less_than_minute)
        HejtoAgeUnit.Minutes -> polishPluralString(parsed.value, R.string.command_center_spoken_minutes_one, R.string.command_center_spoken_minutes_few, R.string.command_center_spoken_minutes_many)
        HejtoAgeUnit.Hours -> polishPluralString(parsed.value, R.string.command_center_spoken_hours_one, R.string.command_center_spoken_hours_few, R.string.command_center_spoken_hours_many)
        HejtoAgeUnit.Days -> polishPluralString(parsed.value, R.string.command_center_spoken_days_one, R.string.command_center_spoken_days_few, R.string.command_center_spoken_days_many)
    }
}

@Composable
internal fun Modifier.seenAfterDwell(keys: List<String>): Modifier {
    val actions = LocalPanelMarkActions.current
    var visible by remember { mutableStateOf(false) }
    val windowHeight = LocalWindowInfo.current.containerSize.height
    LaunchedEffect(visible, keys) {
        if (visible && keys.isNotEmpty()) {
            delay(PanelMarks.SEEN_AFTER)
            actions.onSeen(keys)
        }
    }
    return onGloballyPositioned { coordinates ->
        val bounds = coordinates.boundsInWindow()
        visible = !bounds.isEmpty && bounds.bottom > 0f && bounds.top < windowHeight
    }
}

@Composable
internal fun SeenBar(unseen: Int, onMarkAll: () -> Unit, modifier: Modifier = Modifier) {
    if (unseen <= 0) return
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
        Text(
            stringResource(R.string.command_center_seen_count, unseen),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onMarkAll, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.command_center_seen_mark_all)) }
    }
}
