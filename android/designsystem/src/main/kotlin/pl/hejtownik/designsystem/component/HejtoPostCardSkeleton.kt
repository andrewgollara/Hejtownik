package pl.hejtownik.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.tooling.preview.PreviewLightDark
import pl.hejtownik.designsystem.theme.HejtoCardMetrics
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.LocalHejtoLook
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
fun HejtoPostCardSkeleton(modifier: Modifier = Modifier) {
    val shimmer = rememberHejtoShimmer()
    val density = LocalHejtoLook.current.density
    val padding = density.cardPadding
    val gap = density.blockGap
    val line = MaterialTheme.shapes.extraSmall
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clearAndSetSemantics { },
        shape = MaterialTheme.shapes.large,
        colors = HejtoCardDefaults.colors(),
        elevation = HejtoCardDefaults.elevation(),
        border = HejtoCardDefaults.border(),
    ) {
        Column {
            Column(Modifier.padding(start = padding, end = padding, top = padding), verticalArrangement = Arrangement.spacedBy(gap)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.m)) {

                    Box(Modifier.padding(HejtoCardMetrics.rankRing + HejtoCardMetrics.rankRingGap)) {
                        HejtoSkeletonBlock(Modifier.size(HejtoCardMetrics.avatar), LocalHejtoLook.current.avatarShape.shape, shimmer)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
                        HejtoSkeletonLine(0.45f, HejtoCardMetrics.skeletonName, line, shimmer)
                        HejtoSkeletonLine(0.3f, HejtoCardMetrics.skeletonMeta, line, shimmer)
                    }
                }
                HejtoSkeletonLine(0.85f, HejtoCardMetrics.skeletonTitle, line, shimmer)
                Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
                    HejtoSkeletonLine(1f, HejtoCardMetrics.skeletonMeta, line, shimmer)
                    HejtoSkeletonLine(1f, HejtoCardMetrics.skeletonMeta, line, shimmer)
                    HejtoSkeletonLine(0.6f, HejtoCardMetrics.skeletonMeta, line, shimmer)
                }
            }

            HejtoSkeletonBlock(
                Modifier.padding(top = gap).fillMaxWidth().aspectRatio(HejtoCardMetrics.PictureAspectRatio),
                RectangleShape,
                shimmer,
            )

            Row(
                modifier = Modifier
                    .padding(start = padding, end = padding, top = HejtoSpacing.xs)
                    .heightIn(min = MinTouchTarget),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.m),
            ) {
                HejtoSkeletonBlock(Modifier.size(width = HejtoCardMetrics.skeletonPill, height = HejtoCardMetrics.skeletonMeta + HejtoSpacing.xs), line, shimmer)
                HejtoSkeletonBlock(Modifier.size(width = HejtoCardMetrics.skeletonPillWide, height = HejtoCardMetrics.skeletonMeta + HejtoSpacing.xs), line, shimmer)
            }
            Row(
                modifier = Modifier
                    .padding(start = padding, end = padding, bottom = padding - HejtoSpacing.xs)
                    .heightIn(min = MinTouchTarget),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
            ) {
                HejtoSkeletonBlock(Modifier.size(width = HejtoCardMetrics.skeletonPillWide, height = HejtoCardMetrics.skeletonPillHeight), CircleShape, shimmer)
                HejtoSkeletonBlock(Modifier.size(width = HejtoCardMetrics.skeletonPill, height = HejtoCardMetrics.skeletonPillHeight), CircleShape, shimmer)
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun HejtoPostCardSkeletonPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Column(Modifier.padding(HejtoSpacing.l), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m)) {
                HejtoPostCardSkeleton()
                HejtoPostCardSkeleton()
            }
        }
    }
}
