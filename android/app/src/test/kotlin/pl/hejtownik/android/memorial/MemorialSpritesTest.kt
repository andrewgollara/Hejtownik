package pl.hejtownik.android.memorial

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class MemorialSpritesTest {

    private val texts = MemorialTexts.Defaults

    @Test
    fun theDefaultTextsAreExactlyTheFourOfTheProductOwner() {
        assertEquals(
            listOf("wpisujecie miasta...", "takim go zapamiętała...", "[*]", "dobry chłopak był i mało piłam..."),
            MemorialTexts.Defaults,
        )
    }

    @Test
    fun aboutTwentyTextsAndOneGhost() {
        val cloud = memorialSprites(texts, Random(1))
        assertEquals(MEMORIAL_TEXT_COUNT, cloud.count { it.kind == MemorialKind.Text })
        assertEquals(1, cloud.count { it.kind == MemorialKind.Ghost })
        assertTrue(MEMORIAL_TEXT_COUNT in 18..22, "about 20")
    }

    @Test
    fun everyTextIsTranslucentButReadableAndTheSizesDiffer() {
        val cloud = memorialSprites(texts, Random(2)).filter { it.kind == MemorialKind.Text }
        for (sprite in cloud) {
            assertTrue(sprite.alpha in MEMORIAL_ALPHA_MIN..MEMORIAL_ALPHA_MAX, "alpha ${sprite.alpha}")
            assertTrue(sprite.sizeSp in MEMORIAL_SIZE_MIN_SP..MEMORIAL_SIZE_MAX_SP, "size ${sprite.sizeSp}")
        }
        assertTrue(cloud.map { it.sizeSp }.toSet().size > 5, "different sizes")
        assertEquals(0.25f, MEMORIAL_ALPHA_MIN)
        assertEquals(0.8f, MEMORIAL_ALPHA_MAX)
    }

    @Test
    fun theTextsComeOnlyFromTheListAndEveryOneOfItAppears() {
        val cloud = memorialSprites(texts, Random(3)).filter { it.kind == MemorialKind.Text }.map { it.text }
        assertTrue(cloud.all { it in texts })
        assertEquals(texts.toSet(), cloud.toSet())
    }

    @Test
    fun noTextRepeatsRightAfterItselfWhenThereIsAChoice() {
        for (seed in 0..30) {
            val picked = pickMemorialTexts(texts, 40, Random(seed))
            picked.zipWithNext().forEach { (a, b) -> assertNotEquals(a, b, "seed $seed") }
        }
        assertEquals(listOf("[*]", "[*]", "[*]"), pickMemorialTexts(listOf("[*]"), 3, Random(0)), "one text has no choice")
    }

    @Test
    fun anEmptyListGivesNoTextsButTheGhostStillFloats() {
        assertEquals(emptyList(), pickMemorialTexts(emptyList(), 20, Random(0)))
        val cloud = memorialSprites(emptyList(), Random(0))
        assertEquals(listOf(MemorialKind.Ghost), cloud.map { it.kind })
    }

    @Test
    fun theSameSeedGivesTheSameCloudAndAnotherSeedAnotherOne() {
        assertEquals(memorialSprites(texts, Random(9)), memorialSprites(texts, Random(9)))
        assertNotEquals(memorialSprites(texts, Random(9)), memorialSprites(texts, Random(10)))
    }

    @Test
    fun theyDriftSlowlyAndStartAnywhereOnTheScreen() {
        for (sprite in memorialSprites(texts, Random(4))) {
            val speed = kotlin.math.hypot(sprite.vxDpPerSecond, sprite.vyDpPerSecond)
            assertTrue(speed in 3f..45f, "speed $speed")
            assertTrue(sprite.startX in 0f..1f && sprite.startY in 0f..1f)
        }
    }

    @Test
    fun reducedMotionShowsAFewStaticTextsAndAGhostThatStandsStill() {
        val cloud = memorialSpritesStatic(texts, Random(5))
        assertEquals(MEMORIAL_STATIC_TEXT_COUNT, cloud.count { it.kind == MemorialKind.Text })
        assertTrue(MEMORIAL_STATIC_TEXT_COUNT in 3..6, "a few")
        assertTrue(cloud.all { it.vxDpPerSecond == 0f && it.vyDpPerSecond == 0f })
        assertEquals(1, cloud.count { it.kind == MemorialKind.Ghost })
    }

    @Test
    fun placingASpriteUsesItsMeasuredSizeAndStaysInsideTheArea() {
        val sprite = MemorialSprite(MemorialKind.Text, "x", 16f, 0.5f, 10f, -10f, startX = 1f, startY = 1f)
        val body = sprite.toBody(widthPx = 40f, heightPx = 20f, density = 2f, areaWidth = 400f, areaHeight = 300f)
        assertEquals(360f, body.x, 1e-3f)
        assertEquals(280f, body.y, 1e-3f)
        assertEquals(20f, body.vx, 1e-3f)
        assertEquals(-20f, body.vy, 1e-3f)
    }
}
