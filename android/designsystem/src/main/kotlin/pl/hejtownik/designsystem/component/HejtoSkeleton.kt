package pl.hejtownik.designsystem.component

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Dp
import pl.hejtownik.designsystem.motion.LocalReducedMotion
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtoStateMetrics
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.skeletonBand
import pl.hejtownik.designsystem.theme.skeletonFill

internal const val ShimmerMillis = 1200

internal const val ShimmerBandWidths = 1.2f

internal const val StillPosition = 0.5f

@Stable
class HejtoShimmer internal constructor(internal val fill: Color, internal val band: Color, internal val position: () -> Float)

@Composable
fun rememberHejtoShimmer(animated: Boolean = true): HejtoShimmer {

    val scheme = MaterialTheme.colorScheme
    val fill = remember(scheme) { scheme.skeletonFill() }
    val band = remember(scheme) { scheme.skeletonBand() }
    if (!animated || LocalReducedMotion.current) return remember(fill, band) { HejtoShimmer(fill, band) { StillPosition } }
    val transition = rememberInfiniteTransition(label = "skeleton")
    val position = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = ShimmerMillis, easing = LinearEasing), RepeatMode.Restart),
        label = "skeletonShimmer",
    )
    return remember(fill, band, position) { HejtoShimmer(fill, band) { position.value } }
}

@Composable
fun HejtoSkeletonBlock(modifier: Modifier, shape: Shape, shimmer: HejtoShimmer) {
    Box(
        modifier
            .clip(shape)
            .drawBehind {

                val width = size.width * ShimmerBandWidths
                val start = -width + (size.width + width) * shimmer.position()
                drawRect(
                    Brush.horizontalGradient(
                        colors = listOf(shimmer.fill, shimmer.band, shimmer.fill),
                        startX = start,
                        endX = start + width,
                    ),
                )
            },
    )
}

@Composable
fun HejtoSkeletonLine(fraction: Float, height: Dp, shape: Shape, shimmer: HejtoShimmer) {
    HejtoSkeletonBlock(Modifier.fillMaxWidth(fraction).height(height), shape, shimmer)
}

@Composable
fun HejtoProfileSkeleton(modifier: Modifier = Modifier, animated: Boolean = true) {
    val shimmer = rememberHejtoShimmer(animated)
    val line = MaterialTheme.shapes.extraSmall
    Column(modifier.fillMaxWidth().clearAndSetSemantics { }) {
        HejtoSkeletonBlock(Modifier.fillMaxWidth().height(HejtoStateMetrics.skeletonBanner), MaterialTheme.shapes.medium, shimmer)
        Column(
            Modifier.padding(horizontal = HejtoSpacing.l),
            verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
        ) {
            Box(Modifier.padding(top = HejtoSpacing.s)) {
                HejtoSkeletonBlock(Modifier.size(HejtoStateMetrics.skeletonAvatar), CircleShape, shimmer)
            }
            HejtoSkeletonLine(0.5f, HejtoStateMetrics.skeletonLine, line, shimmer)
            HejtoSkeletonLine(0.3f, HejtoStateMetrics.skeletonLine, line, shimmer)
            Row(
                Modifier.padding(top = HejtoSpacing.s),
                horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.m),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(3) {
                    HejtoSkeletonBlock(Modifier.size(HejtoStateMetrics.skeletonStat), MaterialTheme.shapes.small, shimmer)
                }
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun HejtoProfileSkeletonPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface { HejtoProfileSkeleton(Modifier.padding(HejtoSpacing.l), animated = false) }
    }
}
