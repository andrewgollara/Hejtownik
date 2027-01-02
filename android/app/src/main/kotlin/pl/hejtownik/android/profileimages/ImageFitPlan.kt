package pl.hejtownik.android.profileimages

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class FitMode { Crop, Whole }

class FitPlan(
    val srcLeft: Int,
    val srcTop: Int,
    val srcWidth: Int,
    val srcHeight: Int,
    val outWidth: Int,
    val outHeight: Int,
    val dstLeft: Int,
    val dstTop: Int,
    val dstWidth: Int,
    val dstHeight: Int,
)

fun planFit(srcWidth: Int, srcHeight: Int, targetWidth: Int, targetHeight: Int, mode: FitMode): FitPlan {
    val sw = max(srcWidth, 1)
    val sh = max(srcHeight, 1)
    val tw = max(targetWidth, 1)
    val th = max(targetHeight, 1)
    val wider = sw.toLong() * th > sh.toLong() * tw
    return when (mode) {
        FitMode.Crop -> {
            val regionWidth = if (wider) max(1, (sh.toLong() * tw / th).toInt()) else sw
            val regionHeight = if (wider) sh else max(1, (sw.toLong() * th / tw).toInt())
            val left = (sw - regionWidth) / 2
            val top = (sh - regionHeight) / 2
            val scale = min(1.0, tw.toDouble() / regionWidth)
            val outWidth = min(tw, max(1, (regionWidth * scale).roundToInt()))
            val outHeight = min(th, max(1, (regionHeight * scale).roundToInt()))
            FitPlan(left, top, regionWidth, regionHeight, outWidth, outHeight, 0, 0, outWidth, outHeight)
        }
        FitMode.Whole -> {
            val canvasWidth = if (wider) sw else max(1, (sh.toLong() * tw / th).toInt())
            val canvasHeight = if (wider) max(1, (sw.toLong() * th / tw).toInt()) else sh
            val scale = min(1.0, tw.toDouble() / canvasWidth)
            val outWidth = min(tw, max(1, (canvasWidth * scale).roundToInt()))
            val outHeight = min(th, max(1, (canvasHeight * scale).roundToInt()))
            val dstWidth = min(outWidth, max(1, (sw * scale).roundToInt()))
            val dstHeight = min(outHeight, max(1, (sh * scale).roundToInt()))
            FitPlan(0, 0, sw, sh, outWidth, outHeight, (outWidth - dstWidth) / 2, (outHeight - dstHeight) / 2, dstWidth, dstHeight)
        }
    }
}
