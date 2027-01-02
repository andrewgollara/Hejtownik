package pl.hejtownik.android.ui.commandcenter.demo

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import pl.hejtownik.android.R
import pl.hejtownik.core.livewatch.demo.DemoPhase
import pl.hejtownik.designsystem.component.HejtoSheetDefaults
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
internal fun DemoBanner(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.tertiaryContainer, contentColor = colors.onTertiaryContainer, modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(horizontal = HejtoSpacing.l, vertical = HejtoSpacing.s),
            horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(HejtoIcons.Info, contentDescription = null)
            Column {
                Text(
                    text = stringResource(R.string.command_center_demo_banner),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.semantics { heading() },
                )
                Text(text = stringResource(R.string.command_center_demo_banner_detail), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
internal fun demoPhaseLabel(phase: DemoPhase): String = stringResource(
    when (phase) {
        DemoPhase.Calm -> R.string.command_center_demo_phase_calm
        DemoPhase.Surge -> R.string.command_center_demo_phase_surge
        DemoPhase.Easing -> R.string.command_center_demo_phase_easing
        DemoPhase.RateLimited -> R.string.command_center_demo_phase_rate_limited
        DemoPhase.SlowServer -> R.string.command_center_demo_phase_slow_server
        DemoPhase.Offline -> R.string.command_center_demo_phase_offline
        DemoPhase.SessionExpired -> R.string.command_center_demo_phase_session_expired
        DemoPhase.DayLimit -> R.string.command_center_demo_phase_day_limit
        DemoPhase.SourceRefused -> R.string.command_center_demo_phase_source_refused
    },
)

@Composable
internal fun DemoControls(
    phase: DemoPhase,
    fast: Boolean,
    onFast: (Boolean) -> Unit,
    onExampleAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
        Text(
            text = stringResource(R.string.command_center_demo_stage, phase.ordinal + 1, DemoPhase.entries.size, demoPhaseLabel(phase)),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            FilterChip(
                selected = fast,
                onClick = { onFast(!fast) },
                label = { Text(stringResource(R.string.command_center_demo_fast)) },
                modifier = Modifier.heightIn(min = MinTouchTarget),
            )
            TextButton(onClick = onExampleAction, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                Text(stringResource(R.string.command_center_demo_action))
            }
        }
        if (fast) {
            Text(
                text = stringResource(R.string.command_center_demo_fast_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DemoActionSheet(onClose: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onClose,
        containerColor = HejtoSheetDefaults.containerColor,
        tonalElevation = HejtoSheetDefaults.tonalElevation,
        scrimColor = HejtoSheetDefaults.scrimColor,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.command_center_demo_sheet_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            Text(stringResource(R.string.command_center_demo_sheet_body), style = MaterialTheme.typography.bodyLarge)
            Text(
                text = stringResource(R.string.command_center_demo_inert),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.tertiary,
            )
            Button(onClick = onClose, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget)) {
                Text(stringResource(R.string.command_center_demo_sheet_confirm))
            }
            OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget)) {
                Text(stringResource(R.string.command_center_demo_sheet_close))
            }
        }
    }
}
