package pl.hejtownik.android.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import pl.hejtownik.android.R
import pl.hejtownik.designsystem.component.HejtoGeneratedBanner
import pl.hejtownik.designsystem.component.HejtoProfileAvatar
import pl.hejtownik.designsystem.theme.HejtoProfileMetrics
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme

@Composable
internal fun ProfileBanner(
    username: String,
    backgroundUrl: String?,
    avatarUrl: String?,
    rank: String?,
    rankColorHex: String?,
    modifier: Modifier = Modifier,
) {

    val page = MaterialTheme.colorScheme.background
    val description = stringResource(R.string.profile_banner_description, username)
    var pictureLoaded by remember(backgroundUrl) { mutableStateOf(false) }
    Column(modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(HejtoProfileMetrics.bannerHeight)) {
            HejtoGeneratedBanner(seed = username, modifier = Modifier.matchParentSize())
            if (backgroundUrl != null) {
                AsyncImage(
                    model = backgroundUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onSuccess = { pictureLoaded = true },
                    onError = { pictureLoaded = false },
                    modifier = Modifier
                        .matchParentSize()
                        .then(
                            if (pictureLoaded) {
                                Modifier.semantics {
                                    contentDescription = description
                                    role = Role.Image
                                }
                            } else {
                                Modifier
                            },
                        ),
                )

                if (pictureLoaded) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .background(Brush.verticalGradient(listOf(Color.Transparent, page.copy(alpha = 0.7f)))),
                    )
                }
            }

            HejtoProfileAvatar(
                imageUrl = avatarUrl,
                name = username,
                ringColor = profileRingColor(rankColorHex, page),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .offset(x = HejtoSpacing.screenMargin - HejtoProfileMetrics.halo, y = HejtoProfileMetrics.avatarOverhang),
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = HejtoProfileMetrics.avatarOverhang)
                .padding(horizontal = HejtoSpacing.screenMargin),
            verticalAlignment = Alignment.CenterVertically,
        ) {

            Spacer(Modifier.width(HejtoProfileMetrics.avatarFrame))
            Spacer(Modifier.weight(1f))
            if (rank != null) RankChip(rank = rank, colorHex = rankColorHex)
        }
    }
}

@Composable
internal fun Userbar(url: String, username: String, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.profile_userbar_description, username)
    AsyncImage(
        model = url,
        contentDescription = description,
        contentScale = ContentScale.Fit,
        alignment = Alignment.CenterStart,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = 96.dp)
            .clip(MaterialTheme.shapes.extraSmall),
    )
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun ProfileBannerPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
                ProfileBanner(username = "kasia_k", backgroundUrl = null, avatarUrl = null, rank = "Lider", rankColorHex = "#B266FF")
                ProfileBanner(username = "bez_rangi", backgroundUrl = null, avatarUrl = null, rank = null, rankColorHex = null)
            }
        }
    }
}
