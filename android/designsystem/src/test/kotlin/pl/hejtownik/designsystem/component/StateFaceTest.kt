package pl.hejtownik.designsystem.component

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StateFaceTest {

    @Test
    fun thereAreFiveKindsAndEachHasItsOwnFace() {
        assertEquals(5, HejtoStateKind.entries.size)
        val faces = HejtoStateKind.entries.map { it.face() }
        assertEquals(5, faces.toSet().size, "two moods share one expression: $faces")
    }

    @Test
    fun eachMoodReadsAsItsMeaning() {
        assertEquals(FaceEyes.Crossed, HejtoStateKind.Offline.face().eyes)
        assertEquals(FaceEyes.Sleepy, HejtoStateKind.Empty.face().eyes)
        assertEquals(FaceEyes.Happy, HejtoStateKind.Celebrating.face().eyes)
        assertEquals(FaceMouth.Grin, HejtoStateKind.Celebrating.face().mouth)
        assertTrue(HejtoStateKind.entries.filter { it != HejtoStateKind.Celebrating }.none { it.face().mouth == FaceMouth.Grin })
    }

    @Test
    fun theFaceStaysInsideItsBody() {
        for (kind in HejtoStateKind.entries) {
            assertTrue(kind.face().drop in 0f..0.15f, "$kind: the face sits too low for its body")
        }
    }
}
