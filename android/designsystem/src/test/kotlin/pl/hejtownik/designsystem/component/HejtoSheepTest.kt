package pl.hejtownik.designsystem.component

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicatorDefaults
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
class HejtoSheepTest {

    @Test
    fun theThrobberIsExactlyOneAndAHalfTimesTheIndicatorItReplaces() {
        assertEquals(LoadingIndicatorDefaults.ContainerHeight, SheepMetrics.indicator)
        assertEquals(LoadingIndicatorDefaults.ContainerWidth, SheepMetrics.indicator)
        assertEquals(1.5f, SheepMetrics.ThrobberScale)
        assertEquals(72f, SheepMetrics.throbber.value)
    }

    @Test
    fun theDanceRepeatsAfterOneLoop() {
        for (phase in listOf(0f, 0.1f, 0.37f, 0.5f, 0.9f)) {
            val a = SheepPose.at(phase)
            val b = SheepPose.at(phase + 1f)
            assertEquals(a.tiltDegrees, b.tiltDegrees, 1e-3f)
            assertEquals(a.hop, b.hop, 1e-3f)
            assertEquals(a.leftArm, b.leftArm, 1e-3f)
        }
    }

    @Test
    fun everyLimbStaysInItsRangeAndArmsTakeTurns() {
        for (i in 0..200) {
            val pose = SheepPose.at(i / 200f)
            for (v in listOf(pose.hop, pose.leftArm, pose.rightArm, pose.leftFoot, pose.rightFoot)) assertTrue(v in 0f..1f, "limb $v at $i")
            assertTrue(pose.tiltDegrees in -8f..8f)
            assertTrue(pose.leftArm == 0f || pose.rightArm == 0f, "both arms up at once at $i")
        }
    }

    @Test
    fun theStaticFrameIsAPoseOfTheDanceNotAnEmptyOne() {
        val still = SheepPose.Still
        assertEquals(SheepPose.at(SheepPose.StillPhase), still)
        assertTrue(still.leftArm > 0.9f, "the still sheep has an arm up")
        assertTrue(still.tiltDegrees != 0f)
    }

    @Test
    fun theDanceKeepsBothElbowsDown() {
        for (i in 0..50) assertEquals(0f, SheepPose.at(i / 50f).elbow, "the dance has no elbow out at $i")
    }

    @Test
    fun theCalmPoseDoesNotHopOrLeanAndOnlyTheElbowSlidesOut() {
        for (i in 0..100) {
            val pose = SheepPose.calm(i / 100f)
            assertEquals(0f, pose.hop)
            assertEquals(0f, pose.tiltDegrees)
            assertEquals(0f, pose.leftArm)
            assertEquals(0f, pose.rightArm)
            assertEquals(0f, pose.leftFoot)
            assertEquals(0f, pose.rightFoot)
            assertTrue(pose.elbow in 0.3f..1f, "elbow ${pose.elbow}")
        }
    }

    @Test
    fun theCalmElbowSlidesOutAsThePhaseGrowsAndTheStillFrameIsFullyOut() {
        assertTrue(SheepPose.calm(0f).elbow < SheepPose.calm(0.5f).elbow)
        assertTrue(SheepPose.calm(0.5f).elbow < SheepPose.calm(1f).elbow)
        assertEquals(1f, SheepPose.CalmStill.elbow)
        assertEquals(SheepPose.calm(1f), SheepPose.CalmStill)
    }
}
