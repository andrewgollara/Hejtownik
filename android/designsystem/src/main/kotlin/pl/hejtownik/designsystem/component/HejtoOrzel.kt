package pl.hejtownik.designsystem.component

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight

internal const val OrzelLabel = "ORZEŁ 3"

private val Outline = Color(0xFF15131A)
private val HullDark = Color(0xFF6C7480)
private val HullMid = Color(0xFF98A0AB)
private val HullLight = Color(0xFFC6CCD4)
private val Orange = Color(0xFFF08A24)
private val OrangeDark = Color(0xFFC4661A)
private val LetterRed = Color(0xFFD92B2B)
private val FlameYellow = Color(0xFFFFD23F)
private val Glass = Color(0xFF3E78C2)
private val Tooth = Color(0xFFFFFFFF)

internal fun DrawScope.drawOrzel(width: Float, measurer: TextMeasurer, flame: Float = 1f) {
    val w = width
    fun p(x: Float, y: Float) = Offset(x * w, y * w)
    val line = Stroke(width = w * 0.012f, join = StrokeJoin.Round, cap = StrokeCap.Round)
    val thin = Stroke(width = w * 0.005f, cap = StrokeCap.Round)

    fun polygon(vararg points: Pair<Float, Float>) = Path().apply {
        moveTo(points[0].first * w, points[0].second * w)
        for (i in 1 until points.size) lineTo(points[i].first * w, points[i].second * w)
        close()
    }

    fun inked(path: Path, fill: Color) {
        drawPath(path, fill)
        drawPath(path, Outline, style = line)
    }

    val tip = 0.82f + 0.18f * flame
    inked(
        Path().apply {
            moveTo(p(0.80f, 0.22f).x, p(0.80f, 0.22f).y)
            quadraticTo(p(0.95f, 0.22f).x, p(0.95f, 0.22f).y, p(tip, 0.30f).x, p(tip, 0.30f).y)
            quadraticTo(p(0.95f, 0.38f).x, p(0.95f, 0.38f).y, p(0.80f, 0.38f).x, p(0.80f, 0.38f).y)
            close()
        },
        Orange,
    )
    drawPath(
        Path().apply {
            moveTo(p(0.80f, 0.25f).x, p(0.80f, 0.25f).y)
            quadraticTo(p(0.90f, 0.25f).x, p(0.90f, 0.25f).y, p(0.82f + 0.12f * flame, 0.30f).x, p(0.82f + 0.12f * flame, 0.30f).y)
            quadraticTo(p(0.90f, 0.35f).x, p(0.90f, 0.35f).y, p(0.80f, 0.35f).x, p(0.80f, 0.35f).y)
            close()
        },
        FlameYellow,
    )

    inked(polygon(0.60f to 0.19f, 0.68f to 0.035f, 0.84f to 0.035f, 0.80f to 0.20f), Orange)
    inked(polygon(0.62f to 0.40f, 0.70f to 0.49f, 0.84f to 0.49f, 0.80f to 0.40f), OrangeDark)

    val hull = Path().apply { addRoundRect(RoundRect(0.10f * w, 0.18f * w, 0.82f * w, 0.42f * w, CornerRadius(0.12f * w))) }
    drawPath(hull, HullMid)
    clipPath(hull) {
        drawRect(HullDark, p(0.0f, 0.345f), Size(w, 0.1f * w))
        drawRect(HullLight, p(0.0f, 0.19f), Size(w, 0.03f * w))
    }
    drawPath(hull, Outline, style = line)

    for (x in listOf(0.325f, 0.725f)) drawLine(Outline, p(x, 0.185f), p(x, 0.415f), strokeWidth = thin.width)
    drawLine(Outline, p(0.325f, 0.345f), p(0.725f, 0.345f), strokeWidth = thin.width)
    for (i in 0..9) {
        val x = 0.355f + i * 0.04f
        drawCircle(HullLight, radius = w * 0.0065f, center = p(x, 0.215f))
        drawCircle(Outline, radius = w * 0.0065f, center = p(x, 0.215f), style = Stroke(width = w * 0.002f))
    }
    for (y in listOf(0.22f, 0.26f, 0.30f, 0.34f, 0.38f)) {
        for (x in listOf(0.325f, 0.725f)) {
            drawCircle(HullLight, radius = w * 0.0065f, center = p(x, y))
            drawCircle(Outline, radius = w * 0.0065f, center = p(x, y), style = Stroke(width = w * 0.002f))
        }
    }

    inked(Path().apply { addRoundRect(RoundRect(0.74f * w, 0.19f * w, 0.86f * w, 0.41f * w, CornerRadius(0.05f * w))) }, Orange)
    drawLine(Outline, p(0.78f, 0.215f), p(0.78f, 0.385f), strokeWidth = thin.width)
    drawLine(Outline, p(0.82f, 0.215f), p(0.82f, 0.385f), strokeWidth = thin.width)
    inked(Path().apply { addRoundRect(RoundRect(0.50f * w, 0.405f * w, 0.74f * w, 0.475f * w, CornerRadius(0.035f * w))) }, Orange)
    drawLine(Outline, p(0.56f, 0.42f), p(0.56f, 0.46f), strokeWidth = thin.width)
    drawLine(Outline, p(0.62f, 0.42f), p(0.62f, 0.46f), strokeWidth = thin.width)
    drawLine(Outline, p(0.68f, 0.42f), p(0.68f, 0.46f), strokeWidth = thin.width)

    drawCircle(Outline, radius = w * 0.04f, center = p(0.26f, 0.235f))
    drawCircle(Glass, radius = w * 0.031f, center = p(0.26f, 0.235f))
    drawCircle(Color(0xFFBFD6F5), radius = w * 0.009f, center = p(0.25f, 0.225f))
    drawCircle(Outline, radius = w * 0.027f, center = p(0.17f, 0.24f))
    drawCircle(Tooth, radius = w * 0.02f, center = p(0.17f, 0.24f))
    drawCircle(Outline, radius = w * 0.009f, center = p(0.165f, 0.243f))
    drawLine(Outline, p(0.135f, 0.205f), p(0.205f, 0.225f), strokeWidth = w * 0.014f, cap = StrokeCap.Round)

    val mouth = Path().apply {
        moveTo(p(0.104f, 0.295f).x, p(0.104f, 0.295f).y)
        quadraticTo(p(0.20f, 0.33f).x, p(0.20f, 0.33f).y, p(0.30f, 0.30f).x, p(0.30f, 0.30f).y)
        quadraticTo(p(0.26f, 0.395f).x, p(0.26f, 0.395f).y, p(0.165f, 0.385f).x, p(0.165f, 0.385f).y)
        quadraticTo(p(0.115f, 0.375f).x, p(0.115f, 0.375f).y, p(0.104f, 0.295f).x, p(0.104f, 0.295f).y)
        close()
    }
    drawPath(mouth, Outline)
    for (x in listOf(0.13f, 0.17f, 0.21f, 0.25f, 0.285f)) {
        val top = 0.305f + (x - 0.104f) * 0.02f
        val tooth = polygon((x - 0.017f) to (top - 0.004f), (x + 0.017f) to (top - 0.004f), x to (top + 0.032f))
        drawPath(tooth, Tooth)
        drawPath(tooth, Outline, style = thin)
    }
    for (x in listOf(0.15f, 0.19f, 0.23f, 0.265f)) {
        val bottom = 0.378f
        val tooth = polygon((x - 0.015f) to (bottom + 0.004f), (x + 0.015f) to (bottom + 0.004f), x to (bottom - 0.03f))
        drawPath(tooth, Tooth)
        drawPath(tooth, Outline, style = thin)
    }
    drawPath(mouth, Outline, style = line)

    rotate(-9f, pivot = p(0.085f, 0.30f)) {
        drawOval(Color(0xCCC6CCD4), p(0.072f, 0.14f), Size(w * 0.026f, w * 0.32f))
        drawOval(Outline, p(0.072f, 0.14f), Size(w * 0.026f, w * 0.32f), style = thin)
    }
    rotate(9f, pivot = p(0.085f, 0.30f)) {
        drawOval(Color(0xB398A0AB), p(0.072f, 0.16f), Size(w * 0.026f, w * 0.28f))
        drawOval(Outline, p(0.072f, 0.16f), Size(w * 0.026f, w * 0.28f), style = thin)
    }
    drawCircle(Outline, radius = w * 0.026f, center = p(0.085f, 0.30f))
    drawCircle(Orange, radius = w * 0.019f, center = p(0.085f, 0.30f))

    fun letters(text: String, fontSize: Float, centre: Offset, fit: Float) {
        val shadow = measurer.measure(text, TextStyle(fontSize = fontSize.toSp(), fontWeight = FontWeight.Black, color = LetterRed))
        val edge = measurer.measure(text, TextStyle(fontSize = fontSize.toSp(), fontWeight = FontWeight.Black, color = Outline, drawStyle = Stroke(width = fontSize * 0.09f, join = StrokeJoin.Round)))
        val fill = measurer.measure(text, TextStyle(fontSize = fontSize.toSp(), fontWeight = FontWeight.Black, color = Tooth))
        val factor = minOf(1f, fit / fill.size.width)
        val half = Offset(fill.size.width / 2f, fill.size.height / 2f)
        scale(factor, pivot = centre) {
            val topLeft = centre - half
            val shift = fontSize * 0.05f
            drawText(shadow, topLeft = topLeft + Offset(shift, shift))
            drawText(edge, topLeft = topLeft)
            drawText(fill, topLeft = topLeft)
        }
    }
    letters(OrzelLabel, fontSize = w * 0.086f, centre = p(0.525f, 0.285f), fit = w * 0.37f)
    letters("3", fontSize = w * 0.085f, centre = p(0.735f, 0.115f), fit = w * 0.1f)
}
