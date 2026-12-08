package pl.hejtownik.android.memorial

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MemorialPhysicsTest {

    private fun body(x: Float, y: Float, vx: Float, vy: Float, w: Float = 10f, h: Float = 10f) = MemorialBody(x, y, vx, vy, w, h)

    @Test
    fun aBodyInTheMiddleJustDrifts() {
        val next = body(50f, 50f, 10f, -5f).step(deltaSeconds = 1f, areaWidth = 200f, areaHeight = 200f)
        assertEquals(60f, next.x, 1e-4f)
        assertEquals(45f, next.y, 1e-4f)
        assertEquals(10f, next.vx)
        assertEquals(-5f, next.vy)
    }

    @Test
    fun theRightEdgeBouncesTheBodyBackAndTurnsItsVelocity() {

        val next = body(85f, 20f, 10f, 0f).step(1f, 100f, 100f)
        assertEquals(85f, next.x, 1e-4f)
        assertEquals(-10f, next.vx, 1e-4f)
    }

    @Test
    fun theLeftAndTopEdgesBounceToo() {
        val next = body(3f, 4f, -10f, -10f).step(1f, 100f, 100f)
        assertEquals(7f, next.x, 1e-4f)
        assertEquals(6f, next.y, 1e-4f)
        assertEquals(10f, next.vx, 1e-4f)
        assertEquals(10f, next.vy, 1e-4f)
    }

    @Test
    fun aLongPauseBouncesSeveralTimesAndTheBodyStaysInside() {

        var b = body(10f, 10f, 37f, -23f)
        repeat(50) { b = b.step(deltaSeconds = 7.3f, areaWidth = 120f, areaHeight = 80f) }
        assertTrue(b.x in 0f..110f, "x=${b.x}")
        assertTrue(b.y in 0f..70f, "y=${b.y}")
    }

    @Test
    fun speedNeverChangesOnlyItsSign() {
        var b = body(10f, 10f, 12.5f, -7.25f)
        repeat(1000) { b = b.step(0.016f, 150f, 300f) }
        assertEquals(12.5f, kotlin.math.abs(b.vx), 1e-6f)
        assertEquals(7.25f, kotlin.math.abs(b.vy), 1e-6f)
    }

    @Test
    fun aBodyBiggerThanTheAreaIsPinnedToTheEdgeInsteadOfFlying() {
        val next = body(0f, 0f, 10f, 10f, w = 300f, h = 300f).step(1f, 100f, 100f)
        assertEquals(0f, next.x)
        assertEquals(0f, next.y)
    }

    @Test
    fun noTimeNoMovementAndNegativeTimeIsIgnored() {
        val b = body(5f, 5f, 3f, 3f)
        assertEquals(b, b.step(0f, 100f, 100f))
        assertEquals(b, b.step(-1f, 100f, 100f))
    }

    @Test
    fun aBodyOutsideTheAreaIsBroughtBackInside() {

        val next = body(500f, 500f, 1f, 1f).step(0.016f, 100f, 100f)
        assertTrue(next.x in 0f..90f && next.y in 0f..90f, "${next.x},${next.y}")
    }

    @Test
    fun reflectFoldsAPositionIntoTheRange() {
        assertEquals(4f to 5f, reflect(4f, 5f, 90f).let { (p, v) -> p to v })
        val (pos, vel) = reflect(94f, 5f, 90f)
        assertEquals(86f, pos, 1e-4f)
        assertEquals(-5f, vel)
        val (pos2, vel2) = reflect(-4f, -5f, 90f)
        assertEquals(4f, pos2, 1e-4f)
        assertEquals(5f, vel2)
    }
}
