package pl.hejtownik.android.ui.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import pl.hejtownik.android.R
import pl.hejtownik.android.mediasave.MediaKind
import pl.hejtownik.designsystem.component.DetailImageUi
import pl.hejtownik.designsystem.component.HejtoImageViewer

@Composable
fun SavableImageViewer(images: List<DetailImageUi>, startIndex: Int, onDismiss: () -> Unit) {
    val save = rememberMediaSave()
    val message = saveFailureText()
    val busyText = stringResource(R.string.media_save_busy)
    val owned = remember(images) { images.map { it.fullUrl }.toSet() }
    val owns: (String) -> Boolean = { it in owned }
    HejtoImageViewer(
        images = images,
        startIndex = startIndex,
        onDismiss = {
            save.closeViewer(owns)
            onDismiss()
        },
        save = save.viewerUi(MediaKind.Image, message, busyText, owns) { index -> images.getOrNull(index)?.fullUrl },
    )
}
