package pl.hejtownik.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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

@Composable
fun HejtoPostSkeleton(modifier: Modifier = Modifier) {
    val shimmer = rememberHejtoShimmer()
    val line = MaterialTheme.shapes.extraSmall
    Column(modifier = modifier.fillMaxWidth().clearAndSetSemantics { }) {
        Column(
            modifier = Modifier.padding(horizontal = HejtoSpacing.screenMargin, vertical = HejtoSpacing.s),
            verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.m)) {
                Box(Modifier.padding(HejtoCardMetrics.rankRing + HejtoCardMetrics.rankRingGap)) {
                    HejtoSkeletonBlock(Modifier.size(HejtoCardMetrics.avatar), LocalHejtoLook.current.avatarShape.shape, shimmer)
                }
                Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
                    HejtoSkeletonLine(0.45f, HejtoCardMetrics.skeletonName, line, shimmer)
                    HejtoSkeletonLine(0.3f, HejtoCardMetrics.skeletonMeta, line, shimmer)
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
                HejtoSkeletonLine(0.9f, HejtoCardMetrics.skeletonHeadline, line, shimmer)
                HejtoSkeletonLine(0.55f, HejtoCardMetrics.skeletonHeadline, line, shimmer)
            }
            Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
                HejtoSkeletonLine(1f, HejtoCardMetrics.skeletonTitle, line, shimmer)
                HejtoSkeletonLine(1f, HejtoCardMetrics.skeletonTitle, line, shimmer)
                HejtoSkeletonLine(0.95f, HejtoCardMetrics.skeletonTitle, line, shimmer)
                HejtoSkeletonLine(0.7f, HejtoCardMetrics.skeletonTitle, line, shimmer)
            }
        }

        HejtoSkeletonBlock(
            Modifier.padding(vertical = HejtoSpacing.s).fillMaxWidth().aspectRatio(HejtoCardMetrics.DetailPictureAspectRatio),
            RectangleShape,
            shimmer,
        )
    }
}

@PreviewLightDark
@Composable
private fun HejtoPostSkeletonPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface { HejtoPostSkeleton() }
    }
}
