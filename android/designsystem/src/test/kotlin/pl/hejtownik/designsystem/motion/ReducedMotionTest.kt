package pl.hejtownik.designsystem.motion

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReducedMotionTest {

    @Test
    fun animationsSwitchedOffMeansReducedMotion() {

        assertTrue(isMotionReduced(0f))
    }

    @Test
    fun defaultScaleKeepsMotion() {
        assertFalse(isMotionReduced(1f))
    }

    @Test
    fun shortenedOrLengthenedAnimationsAreStillAnimations() {
        assertFalse(isMotionReduced(0.5f))
        assertFalse(isMotionReduced(10f))
    }

    @Test
    fun aBrokenNegativeValueIsTreatedAsOff() {

        assertTrue(isMotionReduced(-1f))
    }
}
