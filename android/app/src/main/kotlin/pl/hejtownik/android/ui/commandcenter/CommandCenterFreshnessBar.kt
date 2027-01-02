package pl.hejtownik.android.ui.commandcenter

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import pl.hejtownik.android.R
import pl.hejtownik.android.commandcenter.CommandCenterNotice
import pl.hejtownik.core.livewatch.Freshness
import pl.hejtownik.core.livewatch.LiveProfile
import pl.hejtownik.core.livewatch.LiveSource
import pl.hejtownik.core.livewatch.LiveStatus
import pl.hejtownik.core.livewatch.freshness
import pl.hejtownik.designsystem.component.HejtoFreshnessLine
import pl.hejtownik.designsystem.component.HejtoSegmentedControl
import pl.hejtownik.designsystem.component.rememberThrottledAnnouncement
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget
import kotlin.time.Instant

private val Profiles = listOf(LiveProfile.Oszczedny, LiveProfile.Zwykly, LiveProfile.Czujny)

@Composable
private fun profileLabels(): List<String> = listOf(
    stringResource(R.string.command_center_profile_saving),
    stringResource(R.string.command_center_profile_normal),
    stringResource(R.string.command_center_profile_alert),
)

@Composable
internal fun CommandCenterFreshnessBar(
    status: LiveStatus,
    now: Instant,
    nowMillis: () -> Long,
    refreshing: Boolean,
    profile: LiveProfile,
    notice: CommandCenterNotice?,
    onProfile: (LiveProfile) -> Unit,
    onRetrySession: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val word = freshness(status, now)
    val lastSuccess = status.sources[LiveSource.Reports]?.lastSuccessAt
        ?: status.sources.values.mapNotNull { it.lastSuccessAt }.maxOrNull()
    Column(modifier.fillMaxWidth().padding(horizontal = HejtoSpacing.l), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
        HejtoFreshnessLine(
            state = word.toDesignState(),
            lastUpdatedMillis = lastSuccess?.toEpochMilliseconds(),
            refreshing = refreshing,
            nowMillis = nowMillis,
        )
        HejtoSegmentedControl(
            options = profileLabels(),
            selectedIndex = Profiles.indexOf(profile),
            onSelect = { onProfile(Profiles[it]) },
            modifier = Modifier.fillMaxWidth(),
            groupLabel = stringResource(R.string.command_center_profile_group),
            minHeight = MinTouchTarget,
        )
        val line = noteFor(word, notice, lastSuccess)

        val announced = rememberThrottledAnnouncement(line.orEmpty())
        Row(
            modifier = Modifier.fillMaxWidth().semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = announced
            },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            if (line != null) {
                Text(
                    text = line,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (word == Freshness.Offline || word == Freshness.SessionExpired) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f, fill = false).clearAndSetSemantics { },
                )
                if (word == Freshness.SessionExpired) {
                    TextButton(onClick = onRetrySession, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                        Text(stringResource(R.string.command_center_session_retry))
                    }
                }
            }
        }
        Text(
            text = stringResource(R.string.command_center_usage, status.usedToday, status.dayCap),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = HejtoSpacing.xs),
        )
    }
}

@Composable
private fun noteFor(word: Freshness, notice: CommandCenterNotice?, lastSuccess: Instant?): String? = when {
    word == Freshness.SessionExpired -> stringResource(R.string.command_center_note_session)
    word == Freshness.DayLimit -> stringResource(R.string.command_center_note_day_limit)
    word == Freshness.Offline ->
        if (lastSuccess != null) stringResource(R.string.command_center_note_offline, clockTime(lastSuccess)) else stringResource(R.string.command_center_note_offline_never)
    notice == CommandCenterNotice.JustRefreshed -> stringResource(R.string.command_center_note_refreshed)
    else -> null
}
