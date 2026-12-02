package pl.hejtownik.designsystem.theme

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class HejtoTokensTest {

    @Test
    fun theTypeScaleIsTheTable() {
        val t = HejtoTypography
        data class Row(val name: String, val size: Float, val line: Float, val weight: Int, val display: Boolean)
        val table = listOf(
            Row("displaySmall", 32f, 38f, 800, true),
            Row("headlineSmall", 24f, 30f, 700, true),
            Row("titleLarge", 20f, 26f, 700, true),
            Row("titleMedium", 18f, 24f, 600, true),
            Row("bodyLarge", 16f, 25f, 400, false),
            Row("bodyMedium", 15f, 22f, 400, false),
            Row("labelLarge", 14f, 20f, 600, false),
            Row("labelMedium", 12f, 16f, 500, false),
            Row("labelSmall", 11f, 16f, 500, false),
        )
        val styles = mapOf(
            "displaySmall" to t.displaySmall, "headlineSmall" to t.headlineSmall, "titleLarge" to t.titleLarge, "titleMedium" to t.titleMedium,
            "bodyLarge" to t.bodyLarge, "bodyMedium" to t.bodyMedium, "labelLarge" to t.labelLarge, "labelMedium" to t.labelMedium, "labelSmall" to t.labelSmall,
        )
        for (row in table) {
            val style = styles.getValue(row.name)
            assertEquals(row.size, style.fontSize.value, "${row.name} size")
            assertEquals(row.line, style.lineHeight.value, "${row.name} line height")
            assertEquals(FontWeight(row.weight), style.fontWeight, "${row.name} weight")
            assertEquals(if (row.display) HejtoDisplayFontFamily else HejtoTextFontFamily, style.fontFamily, "${row.name} face")
        }

        assertTrue(styles.values.all { it.fontSize.isSp && it.lineHeight.isSp })
        assertTrue(t.titleMedium.fontSize.value - t.bodyMedium.fontSize.value >= 3f, "the feed title is 3 sp above the excerpt")
        assertNotEquals(t.titleMedium.fontFamily, t.bodyMedium.fontFamily, "and in another face")
    }

    @Test
    fun everyStyleOfTheScaleHasOneOfTheTwoFaces() {
        val t = HejtoTypography
        val all = listOf(
            t.displayLarge, t.displayMedium, t.displaySmall, t.headlineLarge, t.headlineMedium, t.headlineSmall, t.titleLarge, t.titleMedium, t.titleSmall,
            t.bodyLarge, t.bodyMedium, t.bodySmall, t.labelLarge, t.labelMedium, t.labelSmall,
            t.displayLargeEmphasized, t.headlineMediumEmphasized, t.titleLargeEmphasized, t.bodyLargeEmphasized, t.labelLargeEmphasized,
        )
        for (style in all) assertTrue(style.fontFamily == HejtoDisplayFontFamily || style.fontFamily == HejtoTextFontFamily, "$style has a face of its own")
    }

    private fun corner(shape: androidx.compose.ui.graphics.Shape): Float = (shape as CornerBasedShape).topStart.toPx(Size(1000f, 1000f), Density(1f))

    @Test
    fun theShapesAreTheTable() {
        assertEquals(listOf(8f, 12f, 16f, 24f, 32f), listOf(HejtoShapes.extraSmall, HejtoShapes.small, HejtoShapes.medium, HejtoShapes.large, HejtoShapes.extraLarge).map(::corner))
        assertEquals(HejtoShapes, hejtoShapes(CornerStyle.Standard))
    }

    @Test
    fun theCornerStylesAreScalesOfTheSameRoles() {
        val roles = { s: androidx.compose.material3.Shapes -> listOf(s.extraSmall, s.small, s.medium, s.large, s.extraLarge).map(::corner) }
        val standard = roles(HejtoShapes)
        assertEquals(standard.map { it * CornerStyle.Sharper.scale }, roles(hejtoShapes(CornerStyle.Sharper)))
        assertEquals(standard.map { it * CornerStyle.Rounder.scale }, roles(hejtoShapes(CornerStyle.Rounder)))
    }

    @Test
    fun theSpacingIsOnTheFourDpGridAndTheTableValues() {
        val s = HejtoSpacing
        assertEquals(listOf(16f, 16f, 8f, 12f, 8f, 24f), listOf(s.screenMargin, s.cardPadding, s.cardGap, s.blockGap, s.chipGap, s.sectionGap).map { it.value })
        val steps = listOf(s.xs, s.s, s.m, s.l, s.xl, s.xxl, s.xxxl).map { it.value }
        assertEquals(listOf(4f, 8f, 12f, 16f, 24f, 32f, 48f), steps)
        assertTrue(steps.all { it % 4f == 0f })
    }

    @Test
    fun theDensityPicksStepsOfTheSpacingGrid() {
        val comfortable = CardDensity.Comfortable
        assertEquals(HejtoSpacing.cardPadding, comfortable.cardPadding)
        assertEquals(HejtoSpacing.blockGap, comfortable.blockGap)
        assertEquals(HejtoSpacing.cardGap, comfortable.cardGap)
        val compact = CardDensity.Compact

        assertEquals(listOf(12f, 8f, 4f), listOf(compact.cardPadding, compact.blockGap, compact.cardGap).map { it.value })
        assertEquals(listOf(16f, 12f, 8f), listOf(comfortable.cardPadding, comfortable.blockGap, comfortable.cardGap).map { it.value })
        for (density in CardDensity.entries) {
            for (gap in listOf(density.cardPadding, density.blockGap, density.cardGap)) assertEquals(0f, gap.value % 4f, "$density $gap is on the 4 dp grid")
        }
    }

    @Test
    fun aPictureInsetInACardIsConcentricWithTheCardInEveryCornerStyle() {

        assertEquals(8f, HejtoShapeRoles.concentric(HejtoShapeRoles.large, HejtoSpacing.l).value)
        assertEquals(16f, HejtoShapeRoles.concentric(HejtoShapeRoles.large, HejtoSpacing.s).value)

        assertEquals(20f, HejtoShapeRoles.concentric(HejtoShapeRoles.large, HejtoSpacing.l, CornerStyle.Rounder).value)
        assertEquals(4f, HejtoShapeRoles.concentric(HejtoShapeRoles.large, HejtoSpacing.l, CornerStyle.Sharper).value)
        for (style in CornerStyle.entries) {
            val inset = HejtoShapeRoles.concentric(HejtoShapeRoles.large, HejtoSpacing.l, style)
            assertTrue(inset >= HejtoShapeRoles.extraSmall * style.scale, "$style never goes below its smallest role")
        }
    }

    @Test
    fun theElevationLevelsMapToTheRolesOfTheTable() {
        for ((scheme, name) in listOf(HejtoLightColorScheme to "light", HejtoDarkColorScheme to "dark")) {
            assertEquals(scheme.background, HejtoElevation.Floor.container(scheme), "$name floor")
            assertEquals(scheme.surface, HejtoElevation.Card.container(scheme), "$name card")
            assertEquals(scheme.surfaceContainer, HejtoElevation.Sticky.container(scheme), "$name sticky")
            assertEquals(scheme.surfaceContainerHigh, HejtoElevation.Floating.container(scheme), "$name floating")
            assertEquals(scheme.surfaceContainer, HejtoElevation.Sheet.container(scheme), "$name sheet")
        }

        assertEquals(HejtoLightColorScheme.background, HejtoElevation.Floating.container(HejtoLightColorScheme))
        assertTrue(HejtoElevation.Floating.shadow.value > 0f)
        assertTrue(luminance(HejtoElevation.Sheet.container(HejtoDarkColorScheme)) < luminance(HejtoElevation.Card.container(HejtoDarkColorScheme)))
    }

    @Test
    fun theElevationLevelsAreTheTable() {
        assertEquals(0f, HejtoElevation.Floor.shadow.value)
        assertEquals(0f, HejtoElevation.Card.shadow.value)
        assertEquals(0f, HejtoElevation.Sticky.shadow.value)
        assertEquals(3f, HejtoElevation.Floating.shadow.value)
        assertEquals(0f, HejtoElevation.Sheet.shadow.value)
        assertEquals(1f, HejtoElevation.Card.hairline.value, "a card has a 1 dp outlineVariant hairline")
        assertEquals(0f, HejtoElevation.Floor.hairline.value)
        assertEquals(0.32f, HejtoElevation.Sheet.scrim, "sheets, drawers and dialogs sit under a 32 percent scrim")
    }
}
