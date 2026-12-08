package pl.hejtownik.designsystem.component

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class SpaceBannerTest {

    @Test
    fun theSameSeedGivesTheSameStarsAndAnotherSeedGivesOthers() {
        assertEquals(spaceStars("hejtownik"), spaceStars("hejtownik"))
        assertNotEquals(spaceStars("hejtownik"), spaceStars("kasia"))
    }

    @Test
    fun everyStarSitsInsideTheBannerWithAUsableSizeAndLayer() {
        val stars = spaceStars("hejtownik")
        assertEquals(SpaceStarCount, stars.size)
        for (star in stars) {
            assertTrue(star.x in 0f..1f && star.y in 0f..1f, "$star")
            assertTrue(star.radius in 0.5f..2.5f, "$star")
            assertTrue(star.layer in 0 until SpaceLayers, "$star")
            assertTrue(star.twinkle in 0f..1f, "$star")
        }
    }

    @Test
    fun theDriftIsCentredOnTheStaticFrameAndFartherLayersMoveLess() {
        assertEquals(0f, spaceShift(0.5f, layer = 0), 1e-6f)
        assertEquals(0f, spaceShift(0.5f, layer = SpaceLayers - 1), 1e-6f)
        val far = kotlin.math.abs(spaceShift(1f, layer = 0))
        val near = kotlin.math.abs(spaceShift(1f, layer = SpaceLayers - 1))
        assertTrue(far < near, "far $far near $near")
        assertTrue(near <= 0.01f, "the whole parallax stays tiny: $near")
    }

    @Test
    fun theTwinkleStaysVisible() {
        for (i in 0..50) assertTrue(starAlpha(0.3f, i / 50f) in 0.4f..1f)
    }

    @Test
    fun theShipCarriesItsNameAsBlockLetters() {
        assertEquals("ORZEŁ 3", OrzelLabel)
    }
}
