package pl.hejtownik.android.ui.media

import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import pl.hejtownik.android.R
import pl.hejtownik.android.mediasave.MediaKind
import pl.hejtownik.android.mediasave.MediaSaveState
import pl.hejtownik.android.ui.LocalSnackbarHostState
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
fun LongPressImageSave(pendingUrl: String?, onConsumed: () -> Unit) {
    val save = rememberMediaSave()
    val message = saveFailureText()
    val host = LocalSnackbarHostState.current
    val context = LocalContext.current
    var running by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val busyText = stringResource(R.string.media_save_busy)

    if (pendingUrl != null) {
        AlertDialog(
            onDismissRequest = onConsumed,
            title = { Text(stringResource(R.string.media_save_confirm_title)) },
            text = { Text(stringResource(R.string.media_save_confirm_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (save.start(pendingUrl, MediaKind.Image)) {
                            running = true
                        } else {
                            host?.let { snackbars -> scope.launch { snackbars.showSnackbar(busyText) } }
                        }
                        onConsumed()
                    },
                    modifier = Modifier.heightIn(min = MinTouchTarget),
                ) { Text(stringResource(R.string.media_save_confirm_yes)) }
            },
            dismissButton = {
                TextButton(onClick = onConsumed, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.media_save_confirm_no)) }
            },
        )
    }

    val phase = save.state::class
    LaunchedEffect(running, phase) {
        val snackbars = host ?: return@LaunchedEffect
        if (!running) return@LaunchedEffect
        when (val current = save.state) {

            MediaSaveState.Idle -> Unit
            is MediaSaveState.Saving -> {
                val result = snackbars.showSnackbar(
                    message = context.getString(R.string.media_save_saving),
                    actionLabel = context.getString(R.string.media_save_cancel),
                    duration = SnackbarDuration.Indefinite,
                )
                if (result == SnackbarResult.ActionPerformed) {
                    save.cancel()
                    running = false
                }
            }
            is MediaSaveState.Saved -> {
                val result = snackbars.showSnackbar(
                    message = context.getString(R.string.media_save_saved),
                    actionLabel = context.getString(R.string.media_save_open),
                    duration = SnackbarDuration.Long,
                )
                if (result == SnackbarResult.ActionPerformed) save.open()
                save.dismiss()
                running = false
            }
            is MediaSaveState.Failed -> {
                snackbars.showSnackbar(message = message(current.reason), duration = SnackbarDuration.Long)
                save.dismiss()
                running = false
            }
        }
    }
}
