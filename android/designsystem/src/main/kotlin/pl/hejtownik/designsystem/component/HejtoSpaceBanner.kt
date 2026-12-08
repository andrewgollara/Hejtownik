package pl.hejtownik.designsystem.component

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import pl.hejtownik.designsystem.motion.LocalReducedMotion
import pl.hejtownik.designsystem.theme.HejtownikTheme

internal data class SpaceStar(val x: Float, val y: Float, val radius: Float, val layer: Int, val twinkle: Float)

internal const val SpaceStarCount = 72

internal const val SpaceLayers = 3

internal fun spaceStars(seed: String, count: Int = SpaceStarCount): List<SpaceStar> {
    var state = seed.fold(-0x340d631b7bdddcdbL) { hash, ch -> (hash xor ch.code.toLong()) * 0x100000001b3L }
    fun unit(): Float {
        state += -0x61c8864680b583ebL
        var z = state
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return ((z xor (z ushr 31)) ushr 40).toInt() / 16777216f
    }
    return List(count) {
        val layer = (unit() * SpaceLayers).toInt().coerceAtMost(SpaceLayers - 1)
        SpaceStar(x = unit(), y = unit(), radius = 0.6f + 0.6f * layer + 0.5f * unit(), layer = layer, twinkle = unit())
    }
}

internal fun spaceShift(phase: Float, layer: Int): Float = (phase - 0.5f) * 2f * 0.003f * (layer + 1)

internal fun starAlpha(twinkle: Float, phase: Float): Float = 0.75f + 0.25f * cos(2.0 * PI * (twinkle + phase)).toFloat()

internal class SpaceLayout(width: Float, height: Float) {
    val astronautSide: Float = min(height * 0.52f, width * 0.42f)
    val astronautLeft: Float = width * 0.07f
    val astronautTop: Float = height * 0.14f
    val shipWidth: Float = width * 0.46f
    val shipLeft: Float = width - shipWidth - width * 0.03f
    val shipTop: Float = height * 0.2f
}

private val SpaceTop = Color(0xFF0E0C1A)
private val SpaceBottom = Color(0xFF2A1722)

@Composable
private fun rememberSpacePhase(animated: Boolean): State<Float> {
    if (!animated) return remember { mutableFloatStateOf(0.5f) }
    return rememberInfiniteTransition(label = "space").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(SpaceBannerPeriodMillis, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "space-phase",
    )
}

private const val SpaceBannerPeriodMillis = 5200

@Composable
fun HejtoSpaceBanner(
    modifier: Modifier = Modifier,
    seed: String = "hejtownik",
    animated: Boolean = true,
    caption: @Composable () -> Unit = {},
) {
    val phase = rememberSpacePhase(animated && !LocalReducedMotion.current)
    val stars = remember(seed) { spaceStars(seed) }
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier.clipToBounds().background(Brush.verticalGradient(listOf(SpaceTop, SpaceBottom)))) {
        BannerField(seed, Color.Transparent, cookieAlpha = 0.6f, modifier = Modifier.matchParentSize())
        Canvas(Modifier.matchParentSize().clearAndSetSemantics { }) {
            drawStars(stars, phase.value)
            val layout = SpaceLayout(size.width, size.height)
            val bob = sin(2.0 * PI * phase.value).toFloat()
            translate(layout.shipLeft, layout.shipTop + bob * size.height * 0.012f) {
                rotate(-6f + 2f * bob, pivot = Offset(layout.shipWidth * 0.5f, layout.shipWidth * 0.25f)) {
                    drawOrzel(layout.shipWidth, measurer, flame = 1f + 0.12f * sin(phase.value * 40f))
                }
            }
            translate(layout.astronautLeft, layout.astronautTop) { drawAstronaut(phase.value, layout.astronautSide) }
        }
        val layout = SpaceLayout(maxWidth.value, maxHeight.value)
        Box(Modifier.align(Alignment.TopStart).padding(start = layout.astronautLeft.dp, top = (layout.astronautTop + layout.astronautSide).dp)) {
            caption()
        }
    }
}

private fun DrawScope.drawStars(stars: List<SpaceStar>, phase: Float) {
    for (star in stars) {
        val centre = Offset((star.x + spaceShift(phase, star.layer)) * size.width, star.y * size.height)
        val radius = star.radius.dp.toPx()
        val color = Color.White.copy(alpha = starAlpha(star.twinkle, phase))
        drawCircle(color, radius, centre)
        if (star.radius > 1.7f) {
            drawLine(color, centre - Offset(radius * 2.6f, 0f), centre + Offset(radius * 2.6f, 0f), strokeWidth = radius * 0.5f)
            drawLine(color, centre - Offset(0f, radius * 2.6f), centre + Offset(0f, radius * 2.6f), strokeWidth = radius * 0.5f)
        }
    }
}

@PreviewLightDark
@Composable
private fun HejtoSpaceBannerPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            HejtoSpaceBanner(Modifier.fillMaxWidth().height(300.dp), animated = false)
        }
    }
}
