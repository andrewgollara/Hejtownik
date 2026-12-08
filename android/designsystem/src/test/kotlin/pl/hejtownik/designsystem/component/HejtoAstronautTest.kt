package pl.hejtownik.designsystem.component

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HejtoAstronautTest {

    @Test
    fun theFloatStaysSmallAndTheStaticFrameIsItsMiddle() {
        val (riseAtRest, turnAtRest) = astronautDrift(0.5f)
        assertEquals(0f, riseAtRest, 1e-6f)
        assertEquals(0f, turnAtRest, 1e-6f)
        for (i in 0..100) {
            val (rise, turn) = astronautDrift(i / 100f)
            assertTrue(rise in -0.06f..0.06f, "rise $rise")
            assertTrue(turn in -7f..7f, "turn $turn")
        }
    }

    @Test
    fun theThrobberAstronautTurnsOnceAroundPerLoopAndBobsLittle() {
        assertEquals(0f, astronautSpin(0f).second, 1e-6f)
        assertEquals(360f, astronautSpin(1f).second, 1e-3f)
        assertTrue(astronautSpin(0.5f).second > astronautSpin(0.25f).second)
        for (i in 0..100) {
            val (bob, _) = astronautSpin(i / 100f)
            assertTrue(bob in -0.05f..0.05f, "bob $bob")
        }
    }

    @Test
    fun theStillThrobberAstronautIsUpright() {
        assertEquals(0f, AstronautStillSpin, 1e-6f)
    }
}
