package pl.hejtownik.android.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import pl.hejtownik.android.R
import pl.hejtownik.android.settings.BannerSource
import pl.hejtownik.android.ui.profile.RankChip
import pl.hejtownik.designsystem.component.Avatar
import pl.hejtownik.designsystem.component.HejtoBrandMark
import pl.hejtownik.designsystem.component.HejtoModeratorChip
import pl.hejtownik.designsystem.component.SponsorMark
import pl.hejtownik.designsystem.component.VerifiedMark
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.LocalHejtoLook

private val BannerHeight = 112.dp
private val AvatarSize = 64.dp
private val AvatarRing = 4.dp

private val AvatarOverhang = (AvatarSize + AvatarRing * 2) / 2

@Composable
fun DrawerHeader(
    modifier: Modifier = Modifier,
    state: DrawerHeaderState = drawerHeaderState(viewer = null, source = BannerSource.Default),
) {
    val sheet = MaterialTheme.colorScheme.surfaceContainerLow
    val hasBanner = state.banner != DrawerBanner.None
    Column(modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().padding(bottom = if (hasBanner) AvatarOverhang else 0.dp)) {
            if (hasBanner) {
                Box(Modifier.fillMaxWidth().height(BannerHeight).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                    when (val banner = state.banner) {
                        is DrawerBanner.Picture -> {
                            val description = stringResource(R.string.profile_banner_description, state.name.orEmpty())
                            AsyncImage(
                                model = banner.url,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().semantics {
                                    contentDescription = description
                                    role = Role.Image
                                },
                            )
                        }
                        DrawerBanner.DefaultArt -> DefaultDrawerBanner(Modifier.fillMaxSize())
                        DrawerBanner.None -> Unit
                    }
                }
            }
            Box(
                Modifier
                    .then(if (hasBanner) Modifier.align(Alignment.BottomStart).offset(y = AvatarOverhang) else Modifier.padding(top = 20.dp))
                    .padding(start = 28.dp - AvatarRing)
                    .clip(LocalHejtoLook.current.avatarShape.shape)
                    .background(sheet)
                    .padding(AvatarRing),
            ) {
                if (state.isGuest) {
                    HejtoBrandMark(size = AvatarSize)
                } else {
                    Avatar(imageUrl = state.avatarUrl, name = state.name.orEmpty(), size = AvatarSize, decorative = true)
                }
            }
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(start = 28.dp, end = 28.dp, top = 12.dp, bottom = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = state.name ?: stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).semantics { heading() },
                )

                if (state.sponsor || state.exSponsor) SponsorMark(exSponsor = !state.sponsor)
                if (state.verified) VerifiedMark(size = 20.dp)
            }
            state.rank?.let { RankChip(rank = it, colorHex = state.rankColorHex) }
            if (state.moderator) HejtoModeratorChip(label = stringResource(R.string.moderation_chip))
        }
    }
}

@Composable
fun DefaultDrawerBanner(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Canvas(modifier) {
        drawRect(Brush.linearGradient(listOf(scheme.primaryContainer, scheme.tertiaryContainer), start = Offset.Zero, end = Offset(size.width, size.height)))
        drawCircle(scheme.primary.copy(alpha = 0.16f), radius = size.height * 0.9f, center = Offset(size.width * 0.88f, size.height * 0.05f))
        drawCircle(scheme.secondary.copy(alpha = 0.18f), radius = size.height * 0.55f, center = Offset(size.width * 0.12f, size.height * 0.85f))
        drawCircle(Color.White.copy(alpha = 0.12f), radius = size.height * 0.3f, center = Offset(size.width * 0.55f, size.height * 0.3f))
        val wave = Path().apply {
            moveTo(0f, size.height * 0.78f)
            cubicTo(size.width * 0.25f, size.height * 0.62f, size.width * 0.5f, size.height * 0.95f, size.width * 0.75f, size.height * 0.78f)
            cubicTo(size.width * 0.88f, size.height * 0.7f, size.width * 0.95f, size.height * 0.74f, size.width, size.height * 0.72f)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(wave, scheme.primary.copy(alpha = 0.22f))
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun DrawerHeaderPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                DrawerHeader()
                DrawerHeader(
                    state = DrawerHeaderState(
                        name = "kasia_k", avatarUrl = null, rank = "Lider", rankColorHex = "#2e7d32",
                        verified = true, sponsor = true, exSponsor = false, banner = DrawerBanner.DefaultArt,
                    ),
                )
                DrawerHeader(state = drawerHeaderState(viewer = null, source = BannerSource.None))
            }
        }
    }
}
