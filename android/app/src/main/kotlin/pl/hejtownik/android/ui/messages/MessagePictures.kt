package pl.hejtownik.android.ui.messages

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import pl.hejtownik.android.R
import pl.hejtownik.android.image.createPickedImageLoader
import pl.hejtownik.android.messages.ConversationUiState
import pl.hejtownik.android.newpost.AttachmentStatus
import pl.hejtownik.designsystem.component.AttachmentStatusUi
import pl.hejtownik.designsystem.component.DetailImageUi
import pl.hejtownik.designsystem.component.HejtoAttachmentThumbnail
import pl.hejtownik.designsystem.theme.HejtoSpacing

private val PictureWidth = 200.dp
private val PictureHeight = 160.dp
private val PictureCorner = 8.dp

@Immutable
class PickedPictures internal constructor(internal val loader: ImageLoader)

@Composable
fun rememberPickedPictures(): PickedPictures {
    val context: Context = LocalContext.current
    val pictures = remember(context) { PickedPictures(createPickedImageLoader(context)) }
    DisposableEffect(pictures) { onDispose { pictures.loader.shutdown() } }
    return pictures
}

class ImageViewing(val images: List<DetailImageUi>, val index: Int)

@Composable
internal fun RemotePicture(url: String, onOpen: () -> Unit) {
    AsyncImage(
        model = url,
        contentDescription = stringResource(R.string.conversation_attachment_image_description),
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .size(PictureWidth, PictureHeight)
            .clip(RoundedCornerShape(PictureCorner))
            .clickable(role = Role.Button, onClick = onOpen),
    )
}

@Composable
internal fun LocalPicture(uri: String, pictures: PickedPictures?) {
    val shape = RoundedCornerShape(PictureCorner)
    if (pictures == null) {
        Box(Modifier.size(PictureWidth, PictureHeight).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant))
    } else {
        AsyncImage(
            model = uri,
            imageLoader = pictures.loader,
            contentDescription = stringResource(R.string.conversation_attachment_sending_description),
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(PictureWidth, PictureHeight).clip(shape),
        )
    }
}

@Composable
internal fun PickedImages(state: ConversationUiState, pictures: PickedPictures?, onRemove: (Int) -> Unit) {
    if (state.images.isEmpty()) return
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
        state.images.forEachIndexed { index, image ->
            HejtoAttachmentThumbnail(
                status = when (image.status) {
                    AttachmentStatus.Idle -> AttachmentStatusUi.Idle
                    AttachmentStatus.Uploading -> AttachmentStatusUi.Uploading
                    is AttachmentStatus.Uploaded -> AttachmentStatusUi.Uploaded
                    is AttachmentStatus.Failed -> AttachmentStatusUi.Failed
                },
                description = stringResource(R.string.compose_image_description, (index + 1).toString(), state.images.size.toString()),
                onRemove = { onRemove(image.id) },
                removeEnabled = !state.sending,
            ) {
                if (pictures != null) {
                    AsyncImage(model = image.uri, imageLoader = pictures.loader, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
            }
        }
    }
}
