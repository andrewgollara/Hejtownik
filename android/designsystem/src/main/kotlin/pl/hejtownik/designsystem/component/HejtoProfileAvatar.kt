package pl.hejtownik.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import pl.hejtownik.designsystem.theme.HejtoProfileMetrics
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.LocalHejtoLook

@Composable
fun HejtoProfileAvatar(
    imageUrl: String?,
    name: String,
    ringColor: Color?,
    modifier: Modifier = Modifier,
) {
    val shape = LocalHejtoLook.current.avatarShape.shape
    val inset = HejtoProfileMetrics.ringStroke + HejtoProfileMetrics.ringGap
    val ring = if (ringColor != null) Modifier.border(HejtoProfileMetrics.ringStroke, ringColor, shape) else Modifier
    Box(
        modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.background)
            .padding(HejtoProfileMetrics.halo),
    ) {
        Box(ring.padding(inset)) {
            Avatar(imageUrl = imageUrl, name = name, size = HejtoProfileMetrics.avatar)
        }
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun HejtoProfileAvatarPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Row(Modifier.padding(HejtoSpacing.l), horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.l)) {
                HejtoProfileAvatar(imageUrl = null, name = "kasia_k", ringColor = Color(0xFFB266FF))
                HejtoProfileAvatar(imageUrl = null, name = "bez_rangi", ringColor = null)
            }
        }
    }
}
