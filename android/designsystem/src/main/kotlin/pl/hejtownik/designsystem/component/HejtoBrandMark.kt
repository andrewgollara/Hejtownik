package pl.hejtownik.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.theme.HejtoStateMetrics
import pl.hejtownik.designsystem.theme.HejtoTheme
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.HejtoSpacing

internal object BrandMarkGeometry {
    const val Lobes: Int = 9
    const val LobeDepth: Float = 0.075f
    const val PointsPerLobe: Int = 8

    const val LetterHeightPerRadius: Float = 26f / 27f
    const val LetterWidth: Float = 0.84f
    const val LetterStem: Float = 0.25f
    const val LetterBar: Float = 0.22f

    fun baseRadius(side: Float): Float = side / 2f / (1f + LobeDepth)

    fun cookiePoints(cx: Float, cy: Float, radius: Float): List<Offset> {
        val n = Lobes * PointsPerLobe
        return List(n) { k ->
            val t = (2.0 * PI * k / n - PI / 2).toFloat()
            val r = radius * (1f + LobeDepth * cos(Lobes * (t + (PI / 2).toFloat())))
            Offset(cx + r * cos(t), cy + r * sin(t))
        }
    }

    fun letterPoints(cx: Float, cy: Float, h: Float): List<Offset> {
        val w = h * LetterWidth
        val stem = h * LetterStem
        val bar = h * LetterBar
        val x0 = cx - w / 2
        val x1 = x0 + stem
        val x3 = cx + w / 2
        val x2 = x3 - stem
        val y0 = cy - h / 2
        val y3 = cy + h / 2
        val yb0 = cy - bar / 2
        val yb1 = cy + bar / 2
        return listOf(
            Offset(x0, y0), Offset(x1, y0), Offset(x1, yb0), Offset(x2, yb0), Offset(x2, y0), Offset(x3, y0),
            Offset(x3, y3), Offset(x2, y3), Offset(x2, yb1), Offset(x1, yb1), Offset(x1, y3), Offset(x0, y3),
        )
    }

    fun smoothPath(points: List<Offset>): Path = Path().apply {
        val n = points.size
        moveTo(points[0].x, points[0].y)
        for (k in 0 until n) {
            val p0 = points[(k - 1 + n) % n]
            val p1 = points[k]
            val p2 = points[(k + 1) % n]
            val p3 = points[(k + 2) % n]
            cubicTo(
                p1.x + (p2.x - p0.x) / 6f, p1.y + (p2.y - p0.y) / 6f,
                p2.x - (p3.x - p1.x) / 6f, p2.y - (p3.y - p1.y) / 6f,
                p2.x, p2.y,
            )
        }
        close()
    }

    fun polygonPath(points: List<Offset>): Path = Path().apply {
        moveTo(points[0].x, points[0].y)
        for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
        close()
    }
}

@Composable
fun HejtoBrandMark(
    modifier: Modifier = Modifier,
    size: Dp = HejtoStateMetrics.mark,
    container: Color = HejtoTheme.accent.accent,
    content: Color = HejtoTheme.accent.onAccent,
    decorative: Boolean = false,
) {
    val description = stringResource(R.string.ds_brand_mark)
    Canvas(
        modifier = modifier
            .size(size)
            .clearAndSetSemantics {
                if (!decorative) {
                    contentDescription = description
                    role = Role.Image
                }
            },
    ) {
        val radius = BrandMarkGeometry.baseRadius(this.size.minDimension)
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        drawPath(BrandMarkGeometry.smoothPath(BrandMarkGeometry.cookiePoints(c.x, c.y, radius)), container)
        drawPath(
            BrandMarkGeometry.polygonPath(BrandMarkGeometry.letterPoints(c.x, c.y, radius * BrandMarkGeometry.LetterHeightPerRadius)),
            content,
        )
    }
}

@PreviewLightDark
@Composable
private fun HejtoBrandMarkPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface { HejtoBrandMark(Modifier.padding(HejtoSpacing.l), size = HejtoStateMetrics.loginMark) }
    }
}
