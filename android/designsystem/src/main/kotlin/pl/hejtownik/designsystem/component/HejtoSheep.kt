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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.motion.LocalReducedMotion
import pl.hejtownik.designsystem.theme.HejtoStateMetrics
import pl.hejtownik.designsystem.theme.HejtownikTheme

object SheepMetrics {

    val indicator: Dp = 48.dp

    const val ThrobberScale: Float = ThrobberMetrics.Scale

    val throbber: Dp = indicator * ThrobberScale

    val hero: Dp = HejtoStateMetrics.loginMark

    const val PeriodMillis: Int = 900

    const val CalmPeriodMillis: Int = 4500
}

internal data class SheepPose(

    val hop: Float,

    val tiltDegrees: Float,

    val leftArm: Float,
    val rightArm: Float,

    val leftFoot: Float,
    val rightFoot: Float,

    val elbow: Float = 0f,
) {
    companion object {

        const val StillPhase: Float = 0.25f

        fun at(phase: Float): SheepPose {
            val turn = 2.0 * PI * phase
            val swing = sin(turn).toFloat()
            return SheepPose(
                hop = abs(sin(2.0 * turn).toFloat()),
                tiltDegrees = 7f * swing,
                leftArm = max(0f, swing),
                rightArm = max(0f, -swing),
                leftFoot = max(0f, -swing),
                rightFoot = max(0f, swing),
            )
        }

        val Still: SheepPose = at(StillPhase)

        fun calm(phase: Float): SheepPose = SheepPose(
            hop = 0f,
            tiltDegrees = 0f,
            leftArm = 0f,
            rightArm = 0f,
            leftFoot = 0f,
            rightFoot = 0f,
            elbow = 0.35f + 0.65f * phase.coerceIn(0f, 1f),
        )

        val CalmStill: SheepPose = calm(1f)
    }
}

private fun abs(value: Float): Float = if (value < 0f) -value else value

private val Ink = Color(0xFF2B2A33)
private val Wool = Color(0xFFF7F2E8)
private val Eye = Color(0xFFFFFFFF)
private val Lens = Color(0xFF000000)
private val Frame = Color(0xFFB9BCC8)
private val Cheek = Color(0xFFF2A9A0)

private val Fleece = listOf(
    floatArrayOf(0.50f, 0.62f, 0.18f),
    floatArrayOf(0.35f, 0.58f, 0.13f),
    floatArrayOf(0.65f, 0.58f, 0.13f),
    floatArrayOf(0.39f, 0.72f, 0.12f),
    floatArrayOf(0.61f, 0.72f, 0.12f),
)

internal fun DrawScope.drawSheep(pose: SheepPose, box: Float) {
    val outline = box * 0.035f
    fun p(x: Float, y: Float) = Offset(x * box, y * box)
    translate(top = -pose.hop * box * 0.06f) {
        rotate(pose.tiltDegrees, pivot = p(0.5f, 0.9f)) {
            val limb = Stroke(width = box * 0.075f, cap = StrokeCap.Round)

            for ((x, lift, side) in listOf(Triple(0.42f, pose.leftFoot, -1f), Triple(0.58f, pose.rightFoot, 1f))) {
                val foot = p(x + side * 0.05f * lift, 0.80f + 0.14f * (1f - 0.6f * lift))
                drawLine(Ink, p(x, 0.78f), foot, strokeWidth = limb.width, cap = limb.cap)
            }

            for ((side, raise) in listOf(-1f to pose.leftArm, 1f to pose.rightArm)) {
                if (side > 0f && pose.elbow > 0f) {
                    drawElbowOutArm(pose.elbow, box, limb)
                    continue
                }
                val angle = Math.toRadians((35.0 + 115.0 * raise))
                val from = p(0.5f + side * 0.2f, 0.6f)
                val to = Offset(
                    from.x + side * sin(angle).toFloat() * box * 0.22f,
                    from.y + cos(angle).toFloat() * box * 0.22f,
                )
                drawLine(Ink, from, to, strokeWidth = limb.width, cap = limb.cap)
            }

            for (c in Fleece) drawCircle(Ink, radius = (c[2] * box) + outline, center = p(c[0], c[1]))
            for (c in Fleece) drawCircle(Wool, radius = c[2] * box, center = p(c[0], c[1]))

            drawOval(Ink, topLeft = p(0.27f, 0.36f), size = Size(box * 0.14f, box * 0.08f))
            drawOval(Ink, topLeft = p(0.59f, 0.36f), size = Size(box * 0.14f, box * 0.08f))
            drawOval(Ink, topLeft = p(0.36f, 0.27f), size = Size(box * 0.28f, box * 0.29f))
            drawCircle(Ink, radius = box * 0.085f + outline, center = p(0.5f, 0.25f))
            drawCircle(Wool, radius = box * 0.085f, center = p(0.5f, 0.25f))
            drawSunglasses(box)
            drawCircle(Cheek, radius = box * 0.025f, center = p(0.40f, 0.46f))
            drawCircle(Cheek, radius = box * 0.025f, center = p(0.60f, 0.46f))
            drawPath(
                Path().apply {
                    moveTo(p(0.45f, 0.45f).x, p(0.45f, 0.45f).y)
                    quadraticTo(p(0.5f, 0.50f).x, p(0.5f, 0.50f).y, p(0.55f, 0.45f).x, p(0.55f, 0.45f).y)
                },
                color = Eye,
                style = Stroke(width = box * 0.015f, cap = StrokeCap.Round),
            )
        }
    }
}

private fun DrawScope.drawElbowOutArm(elbow: Float, box: Float, limb: Stroke) {
    val shoulder = Offset(0.7f * box, 0.6f * box)
    val upper = Math.toRadians(35.0 + 55.0 * elbow)
    val joint = Offset(shoulder.x + sin(upper).toFloat() * box * 0.2f, shoulder.y + cos(upper).toFloat() * box * 0.2f)
    val fore = Math.toRadians(35.0 + 115.0 * elbow)
    val hand = Offset(joint.x + sin(fore).toFloat() * box * 0.14f, joint.y + cos(fore).toFloat() * box * 0.14f)
    drawLine(Ink, shoulder, joint, strokeWidth = limb.width, cap = limb.cap)
    drawLine(Ink, joint, hand, strokeWidth = limb.width, cap = limb.cap)
}

private fun DrawScope.drawSunglasses(box: Float) {
    val width = 0.105f
    val height = 0.08f
    val centreY = 0.385f
    val rim = 0.008f
    for (centreX in listOf(0.435f, 0.565f)) {
        drawRoundRect(
            Frame,
            topLeft = Offset((centreX - width / 2 - rim) * box, (centreY - height / 2 - rim) * box),
            size = Size((width + 2 * rim) * box, (height + 2 * rim) * box),
            cornerRadius = CornerRadius(box * 0.03f),
        )
        drawRoundRect(
            Lens,
            topLeft = Offset((centreX - width / 2) * box, (centreY - height / 2) * box),
            size = Size(width * box, height * box),
            cornerRadius = CornerRadius(box * 0.025f),
        )
        drawLine(
            Color(0x88FFFFFF),
            Offset((centreX - 0.03f) * box, (centreY + 0.018f) * box),
            Offset((centreX - 0.006f) * box, (centreY - 0.018f) * box),
            strokeWidth = box * 0.012f,
            cap = StrokeCap.Round,
        )
    }
    drawLine(Frame, Offset(0.4875f * box, 0.372f * box), Offset(0.5125f * box, 0.372f * box), strokeWidth = box * 0.012f)
}

@Composable
private fun rememberSheepPhase(animated: Boolean, calm: Boolean): State<Float> {
    if (!animated) return remember(calm) { mutableFloatStateOf(if (calm) 1f else SheepPose.StillPhase) }
    if (calm) {
        val slow = rememberInfiniteTransition(label = "sheep-calm")
        return slow.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(SheepMetrics.CalmPeriodMillis, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "sheep-calm-phase",
        )
    }
    val transition = rememberInfiniteTransition(label = "sheep")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(SheepMetrics.PeriodMillis, easing = LinearEasing), RepeatMode.Restart),
        label = "sheep-phase",
    )
}

@Composable
fun HejtoSheep(
    modifier: Modifier = Modifier,
    size: Dp = SheepMetrics.hero,
    animated: Boolean = true,
    description: String? = null,
    calm: Boolean = false,
) {
    val phase = rememberSheepPhase(animated && !LocalReducedMotion.current, calm)
    Canvas(
        modifier = modifier
            .size(size)
            .clearAndSetSemantics {
                if (description != null) {
                    contentDescription = description
                    role = Role.Image
                }
            },
    ) {
        drawSheep(if (calm) SheepPose.calm(phase.value) else SheepPose.at(phase.value), this.size.minDimension)
    }
}

@Composable
fun HejtoSheepHero(modifier: Modifier = Modifier, size: Dp = SheepMetrics.hero, decorative: Boolean = false, calm: Boolean = false) {
    HejtoSheep(modifier, size, description = if (decorative) null else stringResource(R.string.ds_sheep), calm = calm)
}

@PreviewLightDark
@Composable
private fun HejtoSheepPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Box(Modifier.padding(16.dp)) { HejtoSheep(size = SheepMetrics.hero * 2, animated = false) }
        }
    }
}

fun DrawScope.drawStillSheep(box: Float, calm: Boolean = false) = drawSheep(if (calm) SheepPose.CalmStill else SheepPose.Still, box)
