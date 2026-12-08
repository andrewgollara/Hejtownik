package pl.hejtownik.android.ui.profile

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import pl.hejtownik.android.memorial.MEMORIAL_GHOST_DP
import pl.hejtownik.android.memorial.MemorialBody
import pl.hejtownik.android.memorial.MemorialKind
import pl.hejtownik.android.memorial.MemorialSprite
import pl.hejtownik.android.memorial.memorialSprites
import pl.hejtownik.android.memorial.memorialSpritesStatic
import pl.hejtownik.android.memorial.toBody
import pl.hejtownik.designsystem.motion.LocalReducedMotion
import kotlin.math.min
import kotlin.random.Random

private const val MAX_STEP_SECONDS = 0.05f

@Stable
internal class MemorialScene(
    val sprites: List<MemorialSprite>,
    bodies: List<MemorialBody>,
    val layouts: List<TextLayoutResult?>,
    val width: Float,
    val height: Float,
) {
    var bodies: List<MemorialBody> = bodies
        private set
    var frame: Long by mutableLongStateOf(0L)
        private set

    fun step(deltaSeconds: Float) {
        bodies = bodies.map { it.step(deltaSeconds, width, height) }
        frame++
    }
}

internal fun buildMemorialScene(
    sprites: List<MemorialSprite>,
    area: IntSize,
    measurer: TextMeasurer,
    style: TextStyle,
    density: Float,
    fontScale: Float,
): MemorialScene {
    val layouts = sprites.map { sprite ->
        if (sprite.kind == MemorialKind.Text) {
            measurer.measure(sprite.text, style.copy(fontSize = (sprite.sizeSp * fontScale).sp), overflow = TextOverflow.Clip, softWrap = false, maxLines = 1)
        } else {
            null
        }
    }
    val bodies = sprites.mapIndexed { index, sprite ->
        val layout = layouts[index]
        val (w, h) = if (layout != null) layout.size.width.toFloat() to layout.size.height.toFloat() else (MEMORIAL_GHOST_DP * density) to (MEMORIAL_GHOST_DP * density)
        sprite.toBody(widthPx = w, heightPx = h, density = density, areaWidth = area.width.toFloat(), areaHeight = area.height.toFloat())
    }
    return MemorialScene(sprites, bodies, layouts, area.width.toFloat(), area.height.toFloat())
}

@Composable
fun MemorialOverlay(texts: List<String>, modifier: Modifier = Modifier) {
    val reduced = LocalReducedMotion.current
    val sprites = remember(texts, reduced) {
        val random = Random(Random.nextInt())
        if (reduced) memorialSpritesStatic(texts, random) else memorialSprites(texts, random)
    }
    var area by remember { mutableStateOf(IntSize.Zero) }
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.bodyMedium
    val density = LocalDensity.current
    val scene = remember(sprites, area, style, density.density, density.fontScale) {
        if (area.width <= 0 || area.height <= 0) null else buildMemorialScene(sprites, area, measurer, style, density.density, density.fontScale)
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(scene, reduced) {
        val running = scene ?: return@LaunchedEffect
        if (reduced) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var last = 0L
            while (true) {
                withFrameNanos { now ->
                    val seconds = if (last == 0L) 0f else min((now - last) / 1_000_000_000f, MAX_STEP_SECONDS)
                    last = now
                    running.step(seconds)
                }
            }
        }
    }
    MemorialCanvas(scene = scene, modifier = modifier.onSizeChanged { area = it })
}

@Composable
internal fun MemorialCanvas(scene: MemorialScene?, modifier: Modifier = Modifier) {
    val ink = MaterialTheme.colorScheme.onSurface
    val paper = MaterialTheme.colorScheme.surface
    Canvas(modifier.fillMaxSize().clearAndSetSemantics {}) {
        val current = scene ?: return@Canvas

        current.frame
        for (index in current.sprites.indices) {
            val sprite = current.sprites[index]
            val body = current.bodies[index]
            val layout = current.layouts[index]
            if (layout != null) {
                drawText(layout, color = ink.copy(alpha = sprite.alpha), topLeft = Offset(body.x, body.y))
            } else {
                drawGhost(topLeft = Offset(body.x, body.y), side = body.width, ink = ink.copy(alpha = sprite.alpha), paper = paper)
            }
        }
    }
}

internal fun DrawScope.drawGhost(topLeft: Offset, side: Float, ink: Color, paper: Color) {
    val w = side
    val body = Path().apply {
        moveTo(topLeft.x, topLeft.y + w * 0.5f)
        arcTo(androidx.compose.ui.geometry.Rect(topLeft.x, topLeft.y, topLeft.x + w, topLeft.y + w), 180f, 180f, false)
        lineTo(topLeft.x + w, topLeft.y + w)
        val third = w / 3f

        for (i in 0 until 3) {
            val right = topLeft.x + w - i * third
            quadraticTo(right - third / 2f, topLeft.y + w * 0.78f, right - third, topLeft.y + w)
        }
        close()
    }
    drawPath(body, ink)
    val eyeY = topLeft.y + w * 0.42f
    val eyeR = w * 0.07f
    drawCircle(paper, eyeR, Offset(topLeft.x + w * 0.35f, eyeY))
    drawCircle(paper, eyeR, Offset(topLeft.x + w * 0.65f, eyeY))

    drawArc(
        color = paper,
        startAngle = 200f,
        sweepAngle = 140f,
        useCenter = false,
        topLeft = Offset(topLeft.x + w * 0.38f, topLeft.y + w * 0.6f),
        size = Size(w * 0.24f, w * 0.18f),
        style = Stroke(width = w * 0.045f),
    )

    drawCircle(paper.copy(alpha = 0.9f), w * 0.035f, Offset(topLeft.x + w * 0.32f, eyeY + w * 0.16f))
}
