package pl.hejtownik.designsystem.theme

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Density
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class HejtoLookTest {

    @Test
    fun theStoredWordsAreFixedAndAnythingElseIsTheDefault() {

        assertEquals(listOf("hejto", "amber", "forest", "sea", "violet", "graphite"), HejtoPalette.entries.map { it.stored })
        assertEquals(listOf("compact", "comfortable"), CardDensity.entries.map { it.stored })
        assertEquals(listOf("sharper", "standard", "rounder"), CornerStyle.entries.map { it.stored })
        assertEquals(listOf("circle", "squircle"), AvatarShape.entries.map { it.stored })
        for (palette in HejtoPalette.entries) assertEquals(palette, HejtoPalette.fromStored(palette.stored))
        for (density in CardDensity.entries) assertEquals(density, CardDensity.fromStored(density.stored))
        for (corners in CornerStyle.entries) assertEquals(corners, CornerStyle.fromStored(corners.stored))
        for (shape in AvatarShape.entries) assertEquals(shape, AvatarShape.fromStored(shape.stored))
        for (stored in listOf(null, "", "neon", "HEJTO", " sea")) {
            assertEquals(HejtoPalette.Hejto, HejtoPalette.fromStored(stored), "palette, stored=$stored")
            assertEquals(CardDensity.Comfortable, CardDensity.fromStored(stored), "density, stored=$stored")
            assertEquals(CornerStyle.Standard, CornerStyle.fromStored(stored), "corners, stored=$stored")
            assertEquals(AvatarShape.Circle, AvatarShape.fromStored(stored), "avatar, stored=$stored")
        }
    }

    @Test
    fun theDefaultLookIsTheAppsOwn() {
        val look = HejtoLook.Default
        assertEquals(HejtoPalette.Hejto, look.palette)
        assertEquals(CardDensity.Comfortable, look.density)
        assertEquals(CornerStyle.Standard, look.corners)
        assertEquals(AvatarShape.Circle, look.avatarShape)
        assertTrue(look.showCounters && look.showRankBadges)
        assertTrue(look.naturalFeedImages)
        assertTrue(!look.compactBars && !look.mirrorBottomBar && !look.doubleTapLike)
        assertEquals(HejtoShapes, hejtoShapes(look.corners), "the standard corners are the shape table")
        assertEquals(HejtoLightColorScheme, look.palette.colorScheme(dark = false))
        assertEquals(HejtoDarkColorScheme, look.palette.colorScheme(dark = true))
        assertEquals(16f, look.density.cardPadding.value, "the comfortable card is the card of the direction")
        assertEquals(12f, look.density.blockGap.value)
        assertEquals(8f, look.density.cardGap.value, "the floor shows 8 dp between cards")
    }

    @Test
    fun theCompactCardIsTighterAndTheStepsOfTheCornersGrow() {
        assertTrue(CardDensity.Compact.cardPadding < CardDensity.Comfortable.cardPadding)
        assertTrue(CardDensity.Compact.cardPadding < CardDensity.Comfortable.cardPadding)
        assertTrue(CardDensity.Compact.blockGap < CardDensity.Comfortable.blockGap)
        assertTrue(CardDensity.Compact.cardGap < CardDensity.Comfortable.cardGap)
        val density = Density(1f)
        val box = Size(1000f, 1000f)
        fun corner(style: CornerStyle, pick: (androidx.compose.material3.Shapes) -> androidx.compose.ui.graphics.Shape): Float =
            (pick(hejtoShapes(style)) as CornerBasedShape).topStart.toPx(box, density)
        for (pick in listOf<(androidx.compose.material3.Shapes) -> androidx.compose.ui.graphics.Shape>({ it.extraSmall }, { it.small }, { it.medium }, { it.large }, { it.extraLarge })) {
            val sharper = corner(CornerStyle.Sharper, pick)
            val standard = corner(CornerStyle.Standard, pick)
            val rounder = corner(CornerStyle.Rounder, pick)
            assertTrue(sharper < standard && standard < rounder, "$sharper < $standard < $rounder")
        }
    }

    @Test
    fun theAvatarShapesDiffer() {
        assertNotEquals(AvatarShape.Circle.shape, AvatarShape.Squircle.shape)
    }
}
