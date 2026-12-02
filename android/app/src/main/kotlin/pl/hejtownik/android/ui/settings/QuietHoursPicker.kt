package pl.hejtownik.android.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import pl.hejtownik.android.R
import pl.hejtownik.android.settings.QuietHoursSetting

@Composable
internal fun QuietHoursPicker(
    title: String,
    initialMinute: Int,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val start = QuietHoursSetting.minuteOrDefault(initialMinute, 0)
    val state = rememberTimePickerState(initialHour = start / 60, initialMinute = start % 60, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                TimePicker(state = state, layoutType = TimePickerDefaults.layoutType())
            }
        },
        confirmButton = {
            TextButton(onClick = { onPick(QuietHoursSetting.minuteOf(state.hour, state.minute)) }) {
                Text(stringResource(R.string.settings_messages_quiet_picker_confirm))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_choice_cancel)) } },
    )
}
