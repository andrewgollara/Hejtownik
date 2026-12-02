package pl.hejtownik.android.ui.settings

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import pl.hejtownik.designsystem.motion.LocalReducedMotion
import kotlin.random.Random

internal const val REWARD_ORIGIN_X = 0.5f
internal const val REWARD_ORIGIN_Y = 0.22f

private const val Gravity = 1.5f
private const val FadeStart = 0.6f
private const val BurstMillis = 1_800
private const val DefaultCount = 36

internal enum class RewardShape { Square, Circle, Bolt }

internal data class RewardParticle(
    val shape: RewardShape,
    val colorIndex: Int,
    val velocityX: Float,
    val velocityY: Float,
    val sizeDp: Float,
    val spinTurns: Float,
)

internal data class RewardPose(val x: Float, val y: Float, val rotationDegrees: Float, val alpha: Float)

internal fun rewardParticles(count: Int = DefaultCount, seed: Int = 28): List<RewardParticle> {
    val random = Random(seed)
    return List(count) { index ->
        RewardParticle(
            shape = RewardShape.entries[index % RewardShape.entries.size],
            colorIndex = index,
            velocityX = random.nextFloat() * 1.4f - 0.7f,
            velocityY = -(random.nextFloat() * 0.7f + 0.2f),
            sizeDp = random.nextFloat() * 8f + 8f,
            spinTurns = random.nextFloat() * 3f - 1.5f,
        )
    }
}

internal fun RewardParticle.at(progress: Float): RewardPose {
    val t = progress.coerceIn(0f, 1f)
    val fade = ((t - FadeStart) / (1f - FadeStart)).coerceIn(0f, 1f)
    return RewardPose(
        x = REWARD_ORIGIN_X + velocityX * t,
        y = REWARD_ORIGIN_Y + velocityY * t + Gravity * t * t,
        rotationDegrees = spinTurns * 360f * t,
        alpha = 1f - fade * fade * (3f - 2f * fade),
    )
}

@Composable
internal fun LoreRewardBurst(onStarted: () -> Unit, onFinished: () -> Unit, modifier: Modifier = Modifier) {
    val started by rememberUpdatedState(onStarted)
    val finished by rememberUpdatedState(onFinished)
    if (LocalReducedMotion.current) {
        LaunchedEffect(Unit) {
            started()
            finished()
        }
        return
    }
    val particles = remember { rewardParticles() }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        started()
        progress.animateTo(1f, tween(durationMillis = BurstMillis, easing = LinearEasing))
        finished()
    }
    val colors = listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.tertiary)
    Canvas(modifier.fillMaxSize()) {
        val now = progress.value
        particles.forEach { piece ->
            val pose = piece.at(now)
            val center = Offset(pose.x * size.width, pose.y * size.height)
            val color = if (piece.shape == RewardShape.Bolt) Gold else colors[piece.colorIndex % colors.size]
            rotate(pose.rotationDegrees, pivot = center) {
                drawPiece(piece.shape, center, piece.sizeDp.dp.toPx(), color.copy(alpha = pose.alpha))
            }
        }
    }
}

private val Gold = Color(0xFFFFC107)

private fun DrawScope.drawPiece(shape: RewardShape, center: Offset, size: Float, color: Color) {
    val topLeft = Offset(center.x - size / 2, center.y - size / 2)
    when (shape) {
        RewardShape.Square -> drawRect(color, topLeft, Size(size, size * 0.6f))
        RewardShape.Circle -> drawCircle(color, radius = size / 2.5f, center = center)
        RewardShape.Bolt -> drawPath(boltPath(topLeft, size * 1.4f), color)
    }
}

private fun boltPath(origin: Offset, side: Float): Path = Path().apply {
    BoltOutline.forEachIndexed { index, (x, y) ->
        val point = Offset(origin.x + x * side, origin.y + y * side)
        if (index == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y)
    }
    close()
}

private val BoltOutline = listOf(
    0.60f to 0.00f, 0.15f to 0.55f, 0.45f to 0.55f, 0.35f to 1.00f, 0.85f to 0.40f, 0.55f to 0.40f,
)
