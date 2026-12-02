package pl.hejtownik.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget

enum class AttachmentStatusUi { Idle, Uploading, Uploaded, Failed }

object HejtoAttachmentDefaults {

    val ThumbnailSize: Dp = 96.dp
}

@Composable
fun HejtoAttachmentThumbnail(
    status: AttachmentStatusUi,
    description: String,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    removeEnabled: Boolean = true,
    image: @Composable BoxScope.() -> Unit,
) {
    val statusText = stringResource(
        when (status) {
            AttachmentStatusUi.Idle -> R.string.ds_attachment_state_idle
            AttachmentStatusUi.Uploading -> R.string.ds_attachment_state_uploading
            AttachmentStatusUi.Uploaded -> R.string.ds_attachment_state_uploaded
            AttachmentStatusUi.Failed -> R.string.ds_attachment_state_failed
        },
    )
    val removeText = stringResource(R.string.ds_attachment_remove) + ": " + description
    val canRemove = removeEnabled && status != AttachmentStatusUi.Uploading
    Box(modifier.size(HejtoAttachmentDefaults.ThumbnailSize)) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(top = HejtoSpacing.s, end = HejtoSpacing.s)
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .semantics(mergeDescendants = true) {
                    contentDescription = description
                    stateDescription = statusText
                },
        ) {
            image()
            when (status) {
                AttachmentStatusUi.Idle -> Unit
                AttachmentStatusUi.Uploading -> Scrim { CircularProgressIndicator(strokeWidth = 3.dp, modifier = Modifier.size(32.dp)) }
                AttachmentStatusUi.Uploaded -> Badge(HejtoIcons.Check, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary)
                AttachmentStatusUi.Failed -> Scrim {
                    Icon(
                        imageVector = HejtoIcons.Error,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(32.dp),
                    )
                }
            }
        }
        IconButton(
            onClick = onRemove,
            enabled = canRemove,
            modifier = Modifier.align(Alignment.TopEnd).size(MinTouchTarget).semantics { contentDescription = removeText },
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = if (canRemove) 1f else DimmedAlpha),
                modifier = Modifier.size(24.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = HejtoIcons.Close,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.inverseOnSurface,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

private const val DimmedAlpha = 0.5f

@Composable
private fun BoxScope.Scrim(content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f)),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun BoxScope.Badge(icon: ImageVector, container: Color, content: Color) {
    Surface(
        shape = CircleShape,
        color = container,
        modifier = Modifier.align(Alignment.BottomEnd).padding(HejtoSpacing.s).size(24.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(imageVector = icon, contentDescription = null, tint = content, modifier = Modifier.size(14.dp))
        }
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun HejtoAttachmentThumbnailPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Row(Modifier.padding(HejtoSpacing.l), horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
                for ((index, status) in AttachmentStatusUi.entries.withIndex()) {
                    HejtoAttachmentThumbnail(status = status, description = "Zdjęcie ${index + 1} z 4", onRemove = {}) {

                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.tertiaryContainer))
                    }
                }
            }
        }
    }
}
