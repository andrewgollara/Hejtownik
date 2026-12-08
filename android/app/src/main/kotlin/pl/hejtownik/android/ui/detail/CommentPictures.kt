package pl.hejtownik.android.ui.detail

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import coil3.compose.AsyncImage
import pl.hejtownik.android.R
import pl.hejtownik.android.comment.CommentComposerUiState
import pl.hejtownik.android.comment.CommentImageProblem
import pl.hejtownik.android.newpost.AttachmentStatus
import pl.hejtownik.android.newpost.UploadFailure
import pl.hejtownik.android.ui.messages.PickedPictures
import pl.hejtownik.designsystem.component.AttachmentStatusUi
import pl.hejtownik.designsystem.component.HejtoAttachmentThumbnail
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
fun rememberCommentImagePicker(remaining: Int, onPicked: (List<String>) -> Unit): () -> Unit {
    val pickSeveral = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = remaining.coerceAtLeast(2)),
    ) { uris -> onPicked(uris.map { it.toString() }) }
    val pickOne = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onPicked(listOf(uri.toString()))
    }
    return {
        val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        if (remaining >= 2) pickSeveral.launch(request) else pickOne.launch(request)
    }
}

@Composable
internal fun CommentAttachButton(enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, enabled = enabled, modifier = modifier.sizeIn(minWidth = MinTouchTarget, minHeight = MinTouchTarget)) {
        Icon(HejtoIcons.AddPhoto, contentDescription = stringResource(R.string.comment_attach))
    }
}

@Composable
internal fun CommentPicturesStrip(
    state: CommentComposerUiState,
    pictures: PickedPictures?,
    onRemoveImage: (Int) -> Unit,
    onRemoveKept: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.imageCount == 0) return
    val total = state.imageCount.toString()
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
        state.keptImages.forEachIndexed { index, kept ->
            HejtoAttachmentThumbnail(
                status = AttachmentStatusUi.Uploaded,
                description = stringResource(R.string.compose_image_description, (index + 1).toString(), total),
                onRemove = { onRemoveKept(kept.uuid) },
                removeEnabled = !state.sending,
            ) {
                kept.url?.let { AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
            }
        }
        state.images.forEachIndexed { index, image ->
            HejtoAttachmentThumbnail(
                status = when (image.status) {
                    AttachmentStatus.Idle -> AttachmentStatusUi.Idle
                    AttachmentStatus.Uploading -> AttachmentStatusUi.Uploading
                    is AttachmentStatus.Uploaded -> AttachmentStatusUi.Uploaded
                    is AttachmentStatus.Failed -> AttachmentStatusUi.Failed
                },
                description = stringResource(R.string.compose_image_description, (state.keptImages.size + index + 1).toString(), total),
                onRemove = { onRemoveImage(image.id) },
                removeEnabled = !state.sending,
            ) {
                if (pictures != null) {
                    AsyncImage(model = image.uri, imageLoader = pictures.loader, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
            }
        }
    }
}

@Composable
internal fun CommentImageProblemLine(problem: CommentImageProblem, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val text = if (problem is CommentImageProblem.TextRequired && problem.detail.isNotBlank()) {
        stringResource(R.string.comment_image_text_required_detail, problem.detail)
    } else stringResource(
        when (problem) {
            CommentImageProblem.UnsupportedType -> R.string.comment_image_unsupported
            is CommentImageProblem.TextRequired -> R.string.comment_image_text_required
            is CommentImageProblem.Upload -> when (problem.failure) {
                UploadFailure.Unreadable -> R.string.comment_image_unreadable
                UploadFailure.TooLarge -> R.string.comment_image_too_large
                UploadFailure.Network -> R.string.comment_image_network
                UploadFailure.Server -> R.string.comment_image_server
                UploadFailure.Rejected -> R.string.comment_image_rejected
                UploadFailure.Unconfirmed -> R.string.comment_image_unconfirmed
            }
        },
    )
    val retriable = problem is CommentImageProblem.Upload && problem.failure in setOf(UploadFailure.Network, UploadFailure.Server, UploadFailure.Unconfirmed)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(text = text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
        if (retriable) TextButton(onClick = onRetry) { Text(stringResource(R.string.comment_image_retry)) }
    }
}
