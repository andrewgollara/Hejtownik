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
}
