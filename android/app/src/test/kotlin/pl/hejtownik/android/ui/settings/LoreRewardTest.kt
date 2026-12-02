package pl.hejtownik.android.ui.settings

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LoreRewardTest {

    @Test
    fun theSameSeedGivesTheSameBurstAndEveryKindOfPieceIsInIt() {
        val burst = rewardParticles(count = 30, seed = 7)
        assertEquals(30, burst.size)
        assertEquals(burst, rewardParticles(count = 30, seed = 7))
        assertEquals(RewardShape.entries.toSet(), burst.map { it.shape }.toSet())
    }

    @Test
    fun everyPieceStartsOnTheSamePointFullyVisible() {
        rewardParticles().forEach { piece ->
            val start = piece.at(0f)
            assertEquals(REWARD_ORIGIN_X, start.x, 1e-6f)
            assertEquals(REWARD_ORIGIN_Y, start.y, 1e-6f)
            assertEquals(1f, start.alpha, 1e-6f)
        }
    }

    @Test
    fun everyPieceHasFadedAndFallenBelowTheOriginWhenTheBurstEnds() {
        rewardParticles().forEach { piece ->
            val end = piece.at(1f)
            assertEquals(0f, end.alpha, 1e-6f)
            assertTrue(end.y > REWARD_ORIGIN_Y, "gravity wins in the end")
        }
    }

    @Test
    fun opacityStaysBetweenNothingAndFullAndNeverComesBackUp() {
        rewardParticles().forEach { piece ->
            var previous = 1f
            for (step in 0..100) {
                val alpha = piece.at(step / 100f).alpha
                assertTrue(alpha in 0f..1f, "alpha $alpha at step $step")
                assertTrue(alpha <= previous + 1e-6f, "alpha rose at step $step")
                previous = alpha
            }
        }
    }

    @Test
    fun progressOutsideTheBurstIsClamped() {
        val piece = rewardParticles().first()
        assertEquals(piece.at(0f), piece.at(-3f))
        assertEquals(piece.at(1f), piece.at(5f))
    }
}
