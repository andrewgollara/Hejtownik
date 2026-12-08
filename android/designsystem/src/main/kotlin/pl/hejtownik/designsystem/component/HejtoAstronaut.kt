package pl.hejtownik.designsystem.component

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin
import pl.hejtownik.designsystem.motion.LocalReducedMotion
import pl.hejtownik.designsystem.theme.HejtownikTheme

private val SuitInk = Color(0xFF2B2A33)
private val Suit = Color(0xFFF4F1EA)
private val Visor = Color(0xFF2E4A78)
private val Glint = Color(0xFFBFD6F5)
private val Patch = Color(0xFFE8685A)

internal fun astronautDrift(phase: Float): Pair<Float, Float> {

    val centred = phase - 0.5f
    return -0.05f * centred * 2f to 6f * centred * 2f
}

internal fun DrawScope.drawAstronaut(phase: Float, box: Float) {
    fun p(x: Float, y: Float) = Offset(x * box, y * box)
    val line = box * 0.07f
    val (rise, turn) = astronautDrift(phase)
    translate(top = rise * box) {
        rotate(turn, pivot = p(0.5f, 0.55f)) {

            drawRoundRect(SuitInk, p(0.2f, 0.48f), Size(box * 0.6f, box * 0.34f), CornerRadius(box * 0.08f))

            drawLine(SuitInk, p(0.30f, 0.55f), p(0.10f, 0.42f), strokeWidth = line * 1.5f, cap = StrokeCap.Round)
            drawLine(Suit, p(0.30f, 0.55f), p(0.10f, 0.42f), strokeWidth = line, cap = StrokeCap.Round)
            drawLine(SuitInk, p(0.70f, 0.55f), p(0.92f, 0.66f), strokeWidth = line * 1.5f, cap = StrokeCap.Round)
            drawLine(Suit, p(0.70f, 0.55f), p(0.92f, 0.66f), strokeWidth = line, cap = StrokeCap.Round)
            drawLine(SuitInk, p(0.42f, 0.74f), p(0.34f, 0.95f), strokeWidth = line * 1.5f, cap = StrokeCap.Round)
            drawLine(Suit, p(0.42f, 0.74f), p(0.34f, 0.95f), strokeWidth = line, cap = StrokeCap.Round)
            drawLine(SuitInk, p(0.58f, 0.74f), p(0.70f, 0.92f), strokeWidth = line * 1.5f, cap = StrokeCap.Round)
            drawLine(Suit, p(0.58f, 0.74f), p(0.70f, 0.92f), strokeWidth = line, cap = StrokeCap.Round)

            drawRoundRect(SuitInk, p(0.28f, 0.47f), Size(box * 0.44f, box * 0.38f), CornerRadius(box * 0.12f))
            drawRoundRect(Suit, p(0.30f, 0.49f), Size(box * 0.40f, box * 0.34f), CornerRadius(box * 0.10f))
            drawCircle(Patch, radius = box * 0.04f, center = p(0.5f, 0.66f))

            drawCircle(SuitInk, radius = box * 0.27f, center = p(0.5f, 0.30f))
            drawCircle(Suit, radius = box * 0.245f, center = p(0.5f, 0.30f))
            drawRoundRect(Visor, p(0.33f, 0.20f), Size(box * 0.34f, box * 0.22f), CornerRadius(box * 0.11f))
            drawCircle(Glint, radius = box * 0.025f, center = p(0.40f, 0.26f))
        }
    }
}

internal fun astronautSpin(phase: Float): Pair<Float, Float> =
    -0.04f * sin(2.0 * PI * phase).toFloat() to 360f * phase

internal const val AstronautStillSpin: Float = 0f

@Composable
private fun rememberAstronautPhase(animated: Boolean): State<Float> {
    if (!animated) return remember { mutableFloatStateOf(0.5f) }
    val transition = rememberInfiniteTransition(label = "astronaut")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(AstronautPeriodMillis, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "astronaut-phase",
    )
}

private const val AstronautPeriodMillis = 2600

private const val AstronautSpinMillis = 2400

@Composable
fun HejtoAstronautThrobber(modifier: Modifier = Modifier, size: Dp = SheepMetrics.throbber, animated: Boolean = true) {
    val moving = animated && !LocalReducedMotion.current
    val phase: State<Float> = if (moving) {
        rememberInfiniteTransition(label = "astronaut-throbber").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(AstronautSpinMillis, easing = LinearEasing), RepeatMode.Restart),
            label = "astronaut-throbber-phase",
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }
    Canvas(modifier = modifier.size(size).clearAndSetSemantics { }) {
        val box = this.size.minDimension
        val (rise, turn) = if (moving) astronautSpin(phase.value) else 0f to AstronautStillSpin
        translate(top = rise * box) {
            rotate(turn, pivot = Offset(box * 0.5f, box * 0.55f)) {

                scale(0.78f, pivot = Offset(box * 0.5f, box * 0.5f)) { drawAstronaut(0.5f, box) }
            }
        }
    }
}

@Composable
fun HejtoAstronaut(modifier: Modifier = Modifier, size: Dp = 96.dp, animated: Boolean = true) {
    val phase = rememberAstronautPhase(animated && !LocalReducedMotion.current)
    Canvas(modifier = modifier.size(size).clearAndSetSemantics { }) {
        drawAstronaut(phase.value, this.size.minDimension)
    }
}

@PreviewLightDark
@Composable
private fun HejtoAstronautPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface { Box(Modifier.padding(16.dp)) { HejtoAstronaut(size = 160.dp, animated = false) } }
    }
}
