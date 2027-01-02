package pl.hejtownik.android.profileimages

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ImageFitPlanTest {

    private fun FitPlan.aspect(): Double = outWidth.toDouble() / outHeight

    @Test
    fun aWidePhotoCroppedToASquareKeepsItsCentreAndIsScaledDown() {
        val plan = planFit(srcWidth = 4000, srcHeight = 3000, targetWidth = 512, targetHeight = 512, mode = FitMode.Crop)

        assertEquals(500, plan.srcLeft)
        assertEquals(0, plan.srcTop)
        assertEquals(3000, plan.srcWidth)
        assertEquals(3000, plan.srcHeight)
        assertEquals(512, plan.outWidth)
        assertEquals(512, plan.outHeight)
        assertEquals(0, plan.dstLeft)
        assertEquals(0, plan.dstTop)
        assertEquals(512, plan.dstWidth)
        assertEquals(512, plan.dstHeight)
    }

    @Test
    fun aTallPhotoCroppedToABannerKeepsItsMiddleBand() {
        val plan = planFit(srcWidth = 3000, srcHeight = 4000, targetWidth = 1500, targetHeight = 500, mode = FitMode.Crop)

        assertEquals(0, plan.srcLeft)
        assertEquals(1500, plan.srcTop)
        assertEquals(3000, plan.srcWidth)
        assertEquals(1000, plan.srcHeight)
        assertEquals(1500, plan.outWidth)
        assertEquals(500, plan.outHeight)
    }

    @Test
    fun aSmallPictureIsNeverBlownUp() {
        val plan = planFit(srcWidth = 200, srcHeight = 100, targetWidth = 512, targetHeight = 512, mode = FitMode.Crop)

        assertEquals(100, plan.srcWidth)
        assertEquals(100, plan.srcHeight)
        assertEquals(100, plan.outWidth)
        assertEquals(100, plan.outHeight)
    }

    @Test
    fun aPictureAlreadyOfTheRightShapeIsKeptWhole() {
        val plan = planFit(srcWidth = 300, srcHeight = 300, targetWidth = 512, targetHeight = 512, mode = FitMode.Crop)

        assertEquals(0, plan.srcLeft)
        assertEquals(0, plan.srcTop)
        assertEquals(300, plan.srcWidth)
        assertEquals(300, plan.outWidth)
    }

    @Test
    fun fittingWholeSetsAWideCanvasAroundASquarePicture() {
        val plan = planFit(srcWidth = 1000, srcHeight = 1000, targetWidth = 1000, targetHeight = 200, mode = FitMode.Whole)

        assertEquals(0, plan.srcLeft)
        assertEquals(0, plan.srcTop)
        assertEquals(1000, plan.srcWidth)
        assertEquals(1000, plan.srcHeight)
        assertEquals(1000, plan.outWidth)
        assertEquals(200, plan.outHeight)
        assertEquals(200, plan.dstWidth)
        assertEquals(200, plan.dstHeight)
        assertEquals(400, plan.dstLeft)
        assertEquals(0, plan.dstTop)
    }

    @Test
    fun fittingWholeSetsATallCanvasAroundAWidePicture() {
        val plan = planFit(srcWidth = 2000, srcHeight = 500, targetWidth = 512, targetHeight = 512, mode = FitMode.Whole)

        assertEquals(512, plan.outWidth)
        assertEquals(512, plan.outHeight)
        assertEquals(512, plan.dstWidth)
        assertEquals(128, plan.dstHeight)
        assertEquals(0, plan.dstLeft)
        assertEquals(192, plan.dstTop)
    }

    @Test
    fun theOutputAlwaysHasTheShapeOfTheTargetWithinOnePixel() {
        val sizes = listOf(1 to 1, 7 to 3, 640 to 480, 480 to 640, 4032 to 3024, 3000 to 100, 100 to 3000, 1 to 5000)
        val targets = listOf(512 to 512, 1500 to 500, 1000 to 200)
        for ((w, h) in sizes) for ((tw, th) in targets) for (mode in FitMode.entries) {
            val plan = planFit(w, h, tw, th, mode)
            assertTrue(plan.outWidth in 1..tw && plan.outHeight in 1..th, "$w x $h to $tw x $th $mode: ${plan.outWidth} x ${plan.outHeight}")
            val small = minOf(plan.outWidth, plan.outHeight)
            if (small >= 20) assertTrue(kotlin.math.abs(plan.aspect() - tw.toDouble() / th) < 0.06, "$w x $h to $tw x $th $mode")
            assertTrue(plan.srcLeft >= 0 && plan.srcTop >= 0 && plan.srcLeft + plan.srcWidth <= w && plan.srcTop + plan.srcHeight <= h, "source inside")
            assertTrue(plan.dstLeft >= 0 && plan.dstTop >= 0 && plan.dstLeft + plan.dstWidth <= plan.outWidth && plan.dstTop + plan.dstHeight <= plan.outHeight, "destination inside")
        }
    }

    @Test
    fun aDegenerateSourceGivesAOnePixelPlanInsteadOfThrowing() {
        val plan = planFit(srcWidth = 0, srcHeight = 0, targetWidth = 512, targetHeight = 512, mode = FitMode.Crop)
        assertEquals(1, plan.outWidth)
        assertEquals(1, plan.outHeight)
    }
}
