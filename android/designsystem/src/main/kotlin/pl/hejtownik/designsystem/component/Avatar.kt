package pl.hejtownik.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.LocalHejtoLook

@Composable
fun Avatar(
    imageUrl: String?,
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    decorative: Boolean = false,
) {
    val description = stringResource(R.string.ds_avatar_of, name)
    Box(
        modifier = modifier
            .size(size)
            .clip(LocalHejtoLook.current.avatarShape.shape)
            .background(MaterialTheme.colorScheme.primaryContainer)
            .clearAndSetSemantics {
                if (!decorative) {
                    contentDescription = description
                    role = Role.Image
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val baseStyle = if (size >= 56.dp) MaterialTheme.typography.titleLarge else MaterialTheme.typography.labelLarge

        val fontSize = if (baseStyle.fontSize.isSp) {
            initialsFontSizeSp(baseStyle.fontSize.value, size.value, LocalDensity.current.fontScale).sp
        } else {
            baseStyle.fontSize
        }
        Text(
            text = initialsOf(name),
            style = baseStyle.copy(fontSize = fontSize, lineHeight = if (fontSize.isSp) fontSize * 1.25f else baseStyle.lineHeight),
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            maxLines = 1,
        )
        if (!imageUrl.isNullOrBlank()) {
            AsyncImage(
                model = imageUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size),
            )
        }
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun AvatarPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Avatar(imageUrl = null, name = "jan_kowalski")
                Avatar(imageUrl = null, name = "łucja", size = 64.dp)
                Avatar(imageUrl = "https://example.invalid/avatar.png", name = "kasia")
            }
        }
    }
}
