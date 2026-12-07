package pl.hejtownik.designsystem.component

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.MinTouchTarget

sealed interface SaveStatusUi {
    data object Idle : SaveStatusUi

    data class Saving(val progress: Float?) : SaveStatusUi

    data object Saved : SaveStatusUi

    data class Failed(val message: String) : SaveStatusUi
}

class MediaSaveUi(
    val status: SaveStatusUi,
    val onSave: (index: Int) -> Unit,
    val onCancel: () -> Unit,
    val onOpen: () -> Unit,
    val onDismiss: () -> Unit,
)

@Composable
fun MediaSaveButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(
        onClick = onClick,
        modifier = modifier,
        colors = IconButtonDefaults.iconButtonColors(containerColor = Color.Black.copy(alpha = 0.5f), contentColor = Color.White),
    ) {
        Icon(HejtoIcons.Download, contentDescription = stringResource(R.string.ds_save_media))
    }
}

@Composable
fun SaveStatusBar(
    status: SaveStatusUi,
    onCancel: () -> Unit,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (status is SaveStatusUi.Idle) return
    Surface(
        modifier = modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        shape = MaterialTheme.shapes.medium,
        color = Color.Black.copy(alpha = 0.75f),
        contentColor = Color.White,
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 4.dp).heightIn(min = MinTouchTarget),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (status) {
                is SaveStatusUi.Saving -> {
                    val progress = status.progress
                    Text(
                        text = if (progress == null) stringResource(R.string.ds_saving) else stringResource(R.string.ds_saving_percent, (progress * 100).toInt().toString()),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    if (progress != null) LinearProgressIndicator(progress = { progress }, modifier = Modifier.weight(1f).padding(end = 8.dp))
                    TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                        Text(stringResource(R.string.ds_save_cancel), color = Color.White)
                    }
                }
                is SaveStatusUi.Saved -> {
                    Text(stringResource(R.string.ds_saved), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = onOpen, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                        Text(stringResource(R.string.ds_saved_open), color = Color.White)
                    }
                    TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                        Text(stringResource(R.string.ds_close), color = Color.White)
                    }
                }
                is SaveStatusUi.Failed -> {
                    Text(status.message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                        Text(stringResource(R.string.ds_close), color = Color.White)
                    }
                }
                SaveStatusUi.Idle -> Unit
            }
        }
    }
}
