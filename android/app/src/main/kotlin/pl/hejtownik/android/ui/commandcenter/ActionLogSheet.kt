package pl.hejtownik.android.ui.commandcenter

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.SecureFlagPolicy
import pl.hejtownik.android.R
import pl.hejtownik.designsystem.component.HejtoSheetDefaults
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Immutable
data class ActionLogRowUi(
    val atMillis: Long,
    @StringRes val action: Int,
    @StringRes val target: Int,
    val code: String,
)

@Composable
internal fun ActionLogEntryRow(onOpen: () -> Unit, modifier: Modifier = Modifier) {
    WidgetCard(modifier) {
        Text(stringResource(R.string.action_log_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        Text(stringResource(R.string.action_log_entry_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick = onOpen, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.action_log_open)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionLogSheet(rows: List<ActionLogRowUi>, onClear: () -> Unit, onClose: () -> Unit, zone: ZoneId = ZoneId.systemDefault(), example: Boolean = false) {
    ModalBottomSheet(
        onDismissRequest = onClose,
        containerColor = HejtoSheetDefaults.containerColor,
        tonalElevation = HejtoSheetDefaults.tonalElevation,
        scrimColor = HejtoSheetDefaults.scrimColor,
        properties = ModalBottomSheetProperties(securePolicy = SecureFlagPolicy.SecureOn),
    ) {
        ActionLogSheetContent(rows = rows, onClear = onClear, onClose = onClose, zone = zone, example = example)
    }
}

@Composable
internal fun ActionLogSheetContent(rows: List<ActionLogRowUi>, onClear: () -> Unit, onClose: () -> Unit, zone: ZoneId, modifier: Modifier = Modifier, example: Boolean = false) {
    var confirming by rememberSaveable { mutableStateOf(false) }
    val format = remember(zone) { DateTimeFormatter.ofPattern("d.MM, HH:mm").withZone(zone) }
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = HejtoSpacing.xl, vertical = HejtoSpacing.s), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m)) {
        Text(stringResource(R.string.action_log_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        Text(stringResource(R.string.action_log_notice), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (example) Text(stringResource(R.string.action_log_example), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.tertiary)
        if (confirming) {
            Text(stringResource(R.string.action_log_clear_question), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.action_log_clear_detail), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { confirming = false }, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.action_log_clear_cancel)) }
                TextButton(onClick = { confirming = false; onClear() }, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.action_log_clear)) }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = onClose, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.action_log_close)) }
                TextButton(onClick = { confirming = true }, enabled = rows.isNotEmpty(), modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.action_log_clear)) }
            }
        }
        if (rows.isEmpty()) {
            Text(stringResource(R.string.action_log_empty), style = MaterialTheme.typography.bodyLarge)
        } else {
            for (row in rows) ActionLogRow(row, format.format(Instant.ofEpochMilli(row.atMillis)))
        }
    }
}

@Composable
private fun ActionLogRow(row: ActionLogRowUi, time: String) {
    val action = stringResource(row.action)
    val target = stringResource(row.target)
    val code = stringResource(R.string.action_log_code, row.code)
    Column(
        Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "$action, $target, $time, $code" },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
            Text(action, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(time, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(stringResource(R.string.action_log_target_code, target, code), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
