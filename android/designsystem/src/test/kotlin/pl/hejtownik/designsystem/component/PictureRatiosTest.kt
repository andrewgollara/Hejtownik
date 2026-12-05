package pl.hejtownik.designsystem.component

import pl.hejtownik.designsystem.theme.HejtoCardMetrics
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PictureRatiosTest {

    @AfterTest
    fun reset() = PictureRatios.clear()

    @Test
    fun aPictureNotLoadedYetHasNoRatioAndTheCardUsesTheStandardOne() {
        assertNull(PictureRatios.of("https://img.example/a.jpg"))
        assertEquals(HejtoCardMetrics.PictureAspectRatio, HejtoCardMetrics.pictureRatio(null))
    }

    @Test
    fun aMeasuredRatioIsRememberedByAddress() {
        PictureRatios.put("https://img.example/a.jpg", 0.75f)
        assertEquals(0.75f, PictureRatios.of("https://img.example/a.jpg"))
        assertNull(PictureRatios.of("https://img.example/b.jpg"))
    }

    @Test
    fun anUnusableRatioIsNotRemembered() {
        for (bad in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY)) PictureRatios.put("https://img.example/bad.jpg", bad)
        assertNull(PictureRatios.of("https://img.example/bad.jpg"))
    }

    @Test
    fun theOldestAddressesGoFirstWhenTheMemoryIsFull() {
        repeat(300) { PictureRatios.put("https://img.example/$it.jpg", 1f) }
        assertNull(PictureRatios.of("https://img.example/0.jpg"))
        assertEquals(1f, PictureRatios.of("https://img.example/299.jpg"))
    }

    @Test
    fun aVeryTallOrVeryWidePictureIsHeldToTheLimits() {
        assertEquals(HejtoCardMetrics.MinPictureRatio, HejtoCardMetrics.pictureRatio(0.1f))
        assertEquals(HejtoCardMetrics.MaxPictureRatio, HejtoCardMetrics.pictureRatio(10f))
        assertEquals(1.5f, HejtoCardMetrics.pictureRatio(1.5f))
        assertEquals(HejtoCardMetrics.PictureAspectRatio, HejtoCardMetrics.pictureRatio(0f))
        assertEquals(HejtoCardMetrics.PictureAspectRatio, HejtoCardMetrics.pictureRatio(Float.NaN))
    }
}
