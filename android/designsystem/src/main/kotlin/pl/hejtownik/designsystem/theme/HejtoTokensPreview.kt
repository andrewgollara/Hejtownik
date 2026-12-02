package pl.hejtownik.designsystem.theme

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp

private const val Specimen = "Zażółć gęślą jaźń"
private const val SpecimenLong = "Zażółć gęślą jaźń, ZAŻÓŁĆ GĘŚLĄ JAŹŃ, 0123456789"

@Preview(name = "Tokens light", widthDp = 420, heightDp = 1900, showBackground = true)
@Preview(name = "Tokens dark", widthDp = 420, heightDp = 1900, uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Preview(name = "Tokens font 1.3", widthDp = 420, heightDp = 2400, fontScale = 1.3f, showBackground = true)
@Composable
private fun HejtoTokensPreview() {
    val dark = Configuration.UI_MODE_NIGHT_YES == (androidx.compose.ui.platform.LocalConfiguration.current.uiMode and Configuration.UI_MODE_NIGHT_MASK)
    HejtownikTheme(themeMode = if (dark) ThemeMode.Dark else ThemeMode.Light, dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(HejtoSpacing.screenMargin),
                verticalArrangement = Arrangement.spacedBy(HejtoSpacing.sectionGap),
            ) {
                ColourRoles()
                TypeScale()
                ShapeRoles()
                SpacingSteps()
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) = Text(text, style = MaterialTheme.typography.headlineSmall)

@Composable
private fun Swatch(name: String, fill: Color, ink: Color) {
    Box(
        Modifier.width(HejtoSpacing.xxxl * 2).height(HejtoSpacing.xxxl).background(fill, MaterialTheme.shapes.small).padding(HejtoSpacing.xs),
        contentAlignment = Alignment.BottomStart,
    ) { Text(name, style = MaterialTheme.typography.labelSmall, color = ink) }
}

@Composable
private fun ColourRoles() {
    val c = MaterialTheme.colorScheme
    val accent = HejtoTheme.accent
    SectionTitle("Kolory")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
        Swatch("background", c.background, c.onBackground)
        Swatch("surface (karta)", c.surface, c.onSurface)
        Swatch("container", c.surfaceContainer, c.onSurface)
        Swatch("highest", c.surfaceContainerHighest, c.onSurface)
        Swatch("primary", c.primary, c.onPrimary)
        Swatch("accent", accent.accent, accent.onAccent)
        Swatch("secondary-cont.", c.secondaryContainer, c.onSecondaryContainer)
        Swatch("tertiary", c.tertiary, c.onTertiary)
        Swatch("outline", c.outline, c.background)
        Swatch("error", c.error, c.onError)
    }
}

@Composable
private fun TypeScale() {
    val t = MaterialTheme.typography
    SectionTitle("Skala pisma")
    val rows = listOf(
        "displaySmall 32/38" to t.displaySmall,
        "headlineSmall 24/30" to t.headlineSmall,
        "titleLarge 20/26" to t.titleLarge,
        "titleMedium 18/24 (tytuł karty)" to t.titleMedium,
        "bodyLarge 16/25 (wpis)" to t.bodyLarge,
        "bodyMedium 15/22 (zajawka)" to t.bodyMedium,
        "labelLarge 14/20" to t.labelLarge,
        "labelMedium 12/16" to t.labelMedium,
        "labelSmall 11/16" to t.labelSmall,
    )
    Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
        for ((name, style) in rows) {
            Text(name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(Specimen, style = style)
        }
        Text(SpecimenLong, style = t.bodyMedium)
        Text(SpecimenLong, style = t.titleMedium)
    }
}

@Composable
private fun ShapeBox(name: String, shape: Shape) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(HejtoSpacing.xxxl + HejtoSpacing.l).background(MaterialTheme.colorScheme.surface, shape))
        Text(name, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun ShapeRoles() {
    val s = MaterialTheme.shapes
    SectionTitle("Kształty")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.m), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
        ShapeBox("8", s.extraSmall)
        ShapeBox("12", s.small)
        ShapeBox("16", s.medium)
        ShapeBox("24", s.large)
        ShapeBox("32", s.extraLarge)
        ShapeBox("awatar", HejtoShapeRoles.avatarCircle)
    }
    Surface(
        shape = s.large,
        color = HejtoElevation.Card.container(),
        border = BorderStroke(HejtoElevation.Card.hairline, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Karta: surface i 1 dp outlineVariant", Modifier.padding(HejtoSpacing.cardPadding), style = MaterialTheme.typography.bodyMedium) }
}

@Composable
private fun SpacingBar(name: String, size: Dp) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
        Box(Modifier.width(size).height(HejtoSpacing.s).background(HejtoTheme.accent.accent))
        Text("$name ${size.value.toInt()} dp", style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun SpacingSteps() {
    SectionTitle("Odstępy")
    Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
        SpacingBar("xs", HejtoSpacing.xs)
        SpacingBar("s (cardGap, chipGap)", HejtoSpacing.s)
        SpacingBar("m (blockGap)", HejtoSpacing.m)
        SpacingBar("l (screenMargin, cardPadding)", HejtoSpacing.l)
        SpacingBar("xl (sectionGap)", HejtoSpacing.xl)
        SpacingBar("xxl", HejtoSpacing.xxl)
        SpacingBar("xxxl", HejtoSpacing.xxxl)
    }
}
