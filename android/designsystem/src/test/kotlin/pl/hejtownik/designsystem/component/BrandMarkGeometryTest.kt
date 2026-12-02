package pl.hejtownik.designsystem.component

import java.io.File
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BrandMarkGeometryTest {

    private val script: String = run {
        val root = checkNotNull(File(checkNotNull(System.getProperty("user.dir"))).parentFile?.parentFile)
        File(root, "scripts/generate-brand-mark.mjs").readText()
    }

    private fun has(pattern: String): Boolean = Regex(pattern).containsMatchIn(script)

    @Test
    fun theCookieHasNineLobesThatTouchTheBoxAndNeverLeaveIt() {
        val side = 100f
        val radius = BrandMarkGeometry.baseRadius(side)
        val points = BrandMarkGeometry.cookiePoints(side / 2, side / 2, radius)
        assertEquals(BrandMarkGeometry.Lobes * BrandMarkGeometry.PointsPerLobe, points.size)
        val distances = points.map { hypot(it.x - side / 2, it.y - side / 2) }
        assertTrue(distances.max() <= side / 2 + 0.01f, "a lobe leaves the box: ${distances.max()}")
        assertTrue(distances.max() >= side / 2 - 0.5f, "the lobes do not reach the box edge: ${distances.max()}")

        val lobes = distances.indices.count { i ->
            val before = distances[(i - 1 + distances.size) % distances.size]
            val after = distances[(i + 1) % distances.size]
            distances[i] > before && distances[i] >= after
        }
        assertEquals(BrandMarkGeometry.Lobes, lobes)
    }

    @Test
    fun theLetterIsInsideTheCookieAtEveryLobeAndDip() {
        val side = 100f
        val radius = BrandMarkGeometry.baseRadius(side)
        val inner = radius * (1f - BrandMarkGeometry.LobeDepth)
        val letter = BrandMarkGeometry.letterPoints(side / 2, side / 2, radius * BrandMarkGeometry.LetterHeightPerRadius)
        assertEquals(12, letter.size)
        for (p in letter) {
            assertTrue(hypot(p.x - side / 2, p.y - side / 2) < inner, "a corner of the letter is outside the cookie's dips: $p")
        }
    }

    @Test
    fun theNumbersAreTheLauncherIconsNumbers() {

        val eq = """\s*=\s*"""
        val ws = """\s*"""
        assertTrue(has("lobeDepth$eq${BrandMarkGeometry.LobeDepth}"), "lobe depth differs from scripts/generate-brand-mark.mjs")
        assertTrue(has("""\blobes$eq${BrandMarkGeometry.Lobes}\b"""), "lobe count differs from scripts/generate-brand-mark.mjs")
        assertTrue(has("""\bperLobe$eq${BrandMarkGeometry.PointsPerLobe}\b"""), "sampling differs from scripts/generate-brand-mark.mjs")
        assertTrue(
            has("""letterH\(${ws}C$ws,${ws}C$ws,${ws}26$ws\)""") && has("""cookie\(${ws}C$ws,${ws}C$ws,${ws}27$ws\)"""),
            "the letter or cookie size changed in the script",
        )
        assertEquals(26f / 27f, BrandMarkGeometry.LetterHeightPerRadius)
        assertTrue(has("""\bw$eq\bh$ws\*$ws${BrandMarkGeometry.LetterWidth}"""), "letter width differs")
        assertTrue(has("""\bstem$eq\bh$ws\*$ws${BrandMarkGeometry.LetterStem}"""), "stem differs")
        assertTrue(has("""\bbar$eq\bh$ws\*$ws${BrandMarkGeometry.LetterBar}"""), "bar differs")
    }
}
