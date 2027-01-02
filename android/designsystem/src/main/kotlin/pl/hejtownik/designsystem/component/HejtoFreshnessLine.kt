package pl.hejtownik.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
private fun HejtoFreshnessState.word(): String = stringResource(
    when (this) {
        HejtoFreshnessState.Live -> R.string.ds_dv_state_live
        HejtoFreshnessState.Calm -> R.string.ds_dv_state_calm
        HejtoFreshnessState.Stale -> R.string.ds_dv_state_stale
        HejtoFreshnessState.Offline -> R.string.ds_dv_state_offline
        HejtoFreshnessState.Paused -> R.string.ds_dv_state_paused
        HejtoFreshnessState.DailyLimit -> R.string.ds_dv_state_limit
        HejtoFreshnessState.SessionExpired -> R.string.ds_dv_state_session
    },
)

@Composable
private fun freshnessAgeText(state: HejtoFreshnessState, ageMillis: Long?, refreshing: Boolean): String {
    if (refreshing) return stringResource(R.string.ds_dv_refreshing)
    if (ageMillis == null) return stringResource(R.string.ds_dv_no_data)
    val age = hejtoAge(ageMillis)
    return when {
        !state.isCurrent -> stringResource(R.string.ds_dv_data_from, hejtoAgeShort(age))
        age.unit == HejtoAgeUnit.Seconds && age.value == 0 -> stringResource(R.string.ds_dv_updated_now)
        else -> stringResource(R.string.ds_dv_updated_ago, hejtoAgeShort(age))
    }
}

@Composable
private fun freshnessSpokenAge(state: HejtoFreshnessState, ageMillis: Long?, refreshing: Boolean): String {
    if (refreshing) return stringResource(R.string.ds_dv_refreshing)
    if (ageMillis == null) return stringResource(R.string.ds_dv_spoken_no_data)
    val coarse = coarseHejtoAge(ageMillis)
    return when {
        coarse == null && state.isCurrent -> stringResource(R.string.ds_dv_spoken_updated_under_minute)
        coarse == null -> stringResource(R.string.ds_dv_spoken_under_minute_data)
        state.isCurrent -> stringResource(R.string.ds_dv_spoken_updated_ago, hejtoAgeSpokenAgo(coarse))
        else -> stringResource(R.string.ds_dv_spoken_data_from, hejtoAgeSpokenFrom(coarse))
    }
}

@Composable
fun HejtoFreshnessLine(
    state: HejtoFreshnessState,
    lastUpdatedMillis: Long?,
    modifier: Modifier = Modifier,
    refreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    nowMillis: () -> Long = System::currentTimeMillis,
) {
    val now = rememberTickingNow(nowMillis, resetKey = lastUpdatedMillis)
    val ageMillis = lastUpdatedMillis?.let { (now - it).coerceAtLeast(0L) }
    val word = state.word()
    val visibleAge = freshnessAgeText(state, ageMillis, refreshing)
    val spoken = stringResource(R.string.ds_dv_spoken_line, word, freshnessSpokenAge(state, ageMillis, refreshing))
    val announced = rememberThrottledAnnouncement(spoken)
    val colors = toneColors(state.tone(), MaterialTheme.colorScheme)
    Row(
        modifier = modifier.padding(horizontal = HejtoSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
    ) {
        Row(
            modifier = Modifier
                .weight(1f, fill = false)
                .clearAndSetSemantics {
                    contentDescription = announced
                    liveRegion = LiveRegionMode.Polite
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
        ) {
            Surface(color = colors.container, contentColor = colors.onContainer, shape = RoundedCornerShape(percent = 50)) {
                Row(
                    modifier = Modifier.padding(horizontal = HejtoSpacing.s, vertical = HejtoSpacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.xs),
                ) {
                    FreshnessMark(state, colors.onContainer)
                    Text(text = word, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
            Text(
                text = visibleAge,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        if (onRefresh != null) {
            IconButton(onClick = onRefresh, modifier = Modifier.size(MinTouchTarget)) {
                Icon(HejtoIcons.Restart, contentDescription = stringResource(R.string.ds_refresh))
            }
        }
    }
}

@Composable
private fun FreshnessMark(state: HejtoFreshnessState, color: Color) {
    when (state) {
        HejtoFreshnessState.Live -> Canvas(Modifier.size(10.dp)) { drawCircle(color) }
        HejtoFreshnessState.Calm -> Canvas(Modifier.size(10.dp)) { drawCircle(color, radius = size.minDimension / 2 - 1.dp.toPx(), style = Stroke(width = 2.dp.toPx())) }
        HejtoFreshnessState.Paused -> Canvas(Modifier.size(10.dp)) {
            val bar = size.width * 0.3f
            drawRect(color, Offset(size.width * 0.1f, 0f), Size(bar, size.height))
            drawRect(color, Offset(size.width * 0.6f, 0f), Size(bar, size.height))
        }
        HejtoFreshnessState.Stale -> Icon(HejtoIcons.Restart, contentDescription = null, modifier = Modifier.size(14.dp))
        HejtoFreshnessState.Offline -> Icon(HejtoIcons.Error, contentDescription = null, modifier = Modifier.size(14.dp))
        HejtoFreshnessState.DailyLimit -> Icon(HejtoIcons.Block, contentDescription = null, modifier = Modifier.size(14.dp))
        HejtoFreshnessState.SessionExpired -> Icon(HejtoIcons.Lock, contentDescription = null, modifier = Modifier.size(14.dp))
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun HejtoFreshnessLinePreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Column(Modifier.padding(HejtoSpacing.l), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
                val now = 1_000_000_000L
                HejtoFreshnessState.entries.forEach { state ->
                    val ago = if (state.isCurrent) 12_000L else 3 * 60_000L
                    HejtoFreshnessLine(state, lastUpdatedMillis = now - ago, nowMillis = { now }, onRefresh = {})
                }
            }
        }
    }
}
