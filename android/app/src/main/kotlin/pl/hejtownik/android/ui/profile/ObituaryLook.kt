package pl.hejtownik.android.ui.profile

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas

internal val ObituaryGreyFilter: ColorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })

internal const val RIBBON_FAR_DP = 76f
internal const val RIBBON_NEAR_DP = 52f

fun Modifier.obituaryLook(): Modifier = drawWithContent { drawObituary { this@drawWithContent.drawContent() } }

internal fun DrawScope.drawObituary(content: DrawScope.() -> Unit) {
    val paint = Paint().apply { colorFilter = ObituaryGreyFilter }
    drawIntoCanvas { canvas ->
        canvas.saveLayer(Rect(Offset.Zero, size), paint)
        content()
        canvas.restore()
    }
    drawRibbon(Color.Black, farPx = RIBBON_FAR_DP * density, nearPx = RIBBON_NEAR_DP * density)
}

internal fun DrawScope.drawRibbon(color: Color, farPx: Float, nearPx: Float) {
    val path = Path().apply {
        moveTo(size.width - farPx, 0f)
        lineTo(size.width - nearPx, 0f)
        lineTo(size.width, nearPx)
        lineTo(size.width, farPx)
        close()
    }
    drawPath(path, color)
}
