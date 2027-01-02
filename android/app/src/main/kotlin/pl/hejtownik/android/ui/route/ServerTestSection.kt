package pl.hejtownik.android.ui.route

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import pl.hejtownik.android.R
import pl.hejtownik.android.route.RouteSettingsUi
import pl.hejtownik.core.route.ProbeAnswer
import pl.hejtownik.core.route.ProbeOutcome
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget

internal fun LazyListScope.serverTestItems(state: RouteSettingsUi, onTest: () -> Unit, onAskDirect: () -> Unit) {
    if (!state.serverTestOffered) return
    item(key = "#probe") {
        val test = state.serverTest
        Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
            Text(text = stringResource(R.string.route_probe_heading), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            Text(text = stringResource(R.string.route_probe_intro), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = onTest, enabled = !test.running, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.route_probe_button)) }
            Column(modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
                if (test.running) Text(text = stringResource(R.string.route_probe_running), style = MaterialTheme.typography.bodyMedium)
                test.route?.let { ProbeLines(label = stringResource(R.string.route_probe_through), outcome = it) }
                if (test.directRunning) Text(text = stringResource(R.string.route_probe_running), style = MaterialTheme.typography.bodyMedium)
                test.direct?.let { ProbeLines(label = stringResource(R.string.route_probe_direct_label), outcome = it) }
            }
            if (test.route != null && !test.directRunning) {
                OutlinedButton(onClick = onAskDirect, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.route_probe_compare)) }
            }
        }
    }
}

@Composable
internal fun ServerTestDialog(state: RouteSettingsUi, onConfirm: () -> Unit, onCancel: () -> Unit) {
    if (!state.serverTest.askDirect) return
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.route_probe_compare_title)) },
        text = { Text(stringResource(R.string.route_probe_compare_text), style = MaterialTheme.typography.bodyMedium) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.route_probe_compare_ok)) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.route_probe_compare_cancel)) } },
    )
}

@Composable
private fun ProbeLines(label: String, outcome: ProbeOutcome) {
    Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
        Text(text = label, style = MaterialTheme.typography.titleSmall)
        when (outcome) {
            is ProbeOutcome.Answered -> AnswerLines(outcome.answer)
            ProbeOutcome.Unreached -> Text(text = stringResource(R.string.route_probe_unreached), style = MaterialTheme.typography.bodyMedium)
            ProbeOutcome.HeldBack -> Text(text = stringResource(R.string.route_probe_held_back), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun AnswerLines(answer: ProbeAnswer) {
    val style = MaterialTheme.typography.bodyMedium
    Text(text = stringResource(R.string.route_probe_status, answer.status), style = style)
    Text(text = answer.contentType?.let { stringResource(R.string.route_probe_type, it) } ?: stringResource(R.string.route_probe_type_none), style = style)
    Text(text = stringResource(if (answer.html) R.string.route_probe_html else R.string.route_probe_not_html), style = style)
    Text(
        text = if (answer.edgeHeaders.isEmpty()) stringResource(R.string.route_probe_edge_none) else stringResource(R.string.route_probe_edge, answer.edgeHeaders.joinToString(", ")),
        style = style,
    )
}
