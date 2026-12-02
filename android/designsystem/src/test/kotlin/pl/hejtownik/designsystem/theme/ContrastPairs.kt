package pl.hejtownik.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver

internal fun channel(c: Float): Double = if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)

internal fun luminance(color: Color): Double = 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)

internal fun contrast(a: Color, b: Color): Double {
    val l1 = luminance(a)
    val l2 = luminance(b)
    return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
}

internal const val TextMin = 4.5
internal const val ShapeMin = 3.0
internal const val SkeletonMin = 1.3

internal class ContrastPair(val label: String, val a: Color, val b: Color, val min: Double)

private fun text(label: String, on: Color, over: Color) = ContrastPair(label, on, over, TextMin)

private fun shape(label: String, fg: Color, over: Color) = ContrastPair(label, fg, over, ShapeMin)

internal fun pairsOf(s: ColorScheme, accent: HejtoAccent, skeleton: Color = s.surfaceContainerHighest, wallpaper: Boolean = false): List<ContrastPair> {
    val surfaces = listOf(
        "background" to s.background,
        "surface" to s.surface,
        "surfaceContainerLowest" to s.surfaceContainerLowest,
        "surfaceContainerLow" to s.surfaceContainerLow,
        "surfaceContainer" to s.surfaceContainer,
        "surfaceContainerHigh" to s.surfaceContainerHigh,
        "surfaceContainerHighest" to s.surfaceContainerHighest,
        "surfaceDim" to s.surfaceDim,
        "surfaceBright" to s.surfaceBright,
        "surfaceVariant" to s.surfaceVariant,
    )
    val readOn = listOf(
        "background" to s.background,
        "surface" to s.surface,
        "surfaceContainerLowest" to s.surfaceContainerLowest,
        "surfaceContainerLow" to s.surfaceContainerLow,
        "surfaceContainer" to s.surfaceContainer,
    )
    val out = mutableListOf<ContrastPair>()
    out += listOf(
        text("onPrimary/primary", s.onPrimary, s.primary),
        text("onPrimaryContainer/primaryContainer", s.onPrimaryContainer, s.primaryContainer),
        text("onSecondary/secondary", s.onSecondary, s.secondary),
        text("onSecondaryContainer/secondaryContainer", s.onSecondaryContainer, s.secondaryContainer),
        text("onTertiary/tertiary", s.onTertiary, s.tertiary),
        text("onTertiaryContainer/tertiaryContainer", s.onTertiaryContainer, s.tertiaryContainer),
        text("onError/error", s.onError, s.error),
        text("onErrorContainer/errorContainer", s.onErrorContainer, s.errorContainer),
        text("inverseOnSurface/inverseSurface", s.inverseOnSurface, s.inverseSurface),
        text("inversePrimary/inverseSurface", s.inversePrimary, s.inverseSurface),
        text("onAccent/accent (label on the accent fill)", accent.onAccent, accent.accent),
        text("onSurface/primaryContainer", s.onSurface, s.primaryContainer),
        text("onSurface/secondaryContainer (selected row)", s.onSurface, s.secondaryContainer),
        text("onSurfaceVariant/secondaryContainer", s.onSurfaceVariant, s.secondaryContainer),
        text("onSurface/tertiaryContainer", s.onSurface, s.tertiaryContainer),
        text("onBackground/background", s.onBackground, s.background),

        text("bubble time: onPrimaryContainer 80%/primaryContainer", s.onPrimaryContainer.copy(alpha = 0.8f).compositeOver(s.primaryContainer), s.primaryContainer),
        text("bubble time: onSurface 80%/surface", s.onSurface.copy(alpha = 0.8f).compositeOver(s.surface), s.surface),
        text("pending bubble: onPrimaryContainer/primaryContainer 72% over background", s.onPrimaryContainer, s.primaryContainer.copy(alpha = 0.72f).compositeOver(s.background)),
        text("pending bubble: onSurface/surface 72% over background", s.onSurface, s.surface.copy(alpha = 0.72f).compositeOver(s.background)),
    )
    for ((name, surface) in surfaces) {
        out += text("onSurface/$name", s.onSurface, surface)
        out += text("onSurfaceVariant/$name", s.onSurfaceVariant, surface)
    }
    for ((name, surface) in readOn) {
        out += text("primary/$name (links, tags, text buttons)", s.primary, surface)
        out += text("secondary/$name", s.secondary, surface)
        out += text("tertiary/$name", s.tertiary, surface)
        out += text("error/$name", s.error, surface)

        out += shape("accent/$name (shape)", accent.accent, surface)
        out += shape("outline/$name (graphic)", s.outline, surface)
    }
    out += ContrastPair("skeleton fill/surface (skeleton on the card)", skeleton, s.surface, SkeletonMin)
    if (wallpaper) {

        out += ContrastPair("outlineVariant/surface (the card's hairline on a wallpaper scheme)", s.outlineVariant, s.surface, 1.2)
    } else {
        out += ContrastPair("surface/background (card on the floor)", s.surface, s.background, 1.1)
    }
    return out
}

internal fun failuresOf(s: ColorScheme, accent: HejtoAccent, name: String, skeleton: Color = s.surfaceContainerHighest, wallpaper: Boolean = false): List<String> =
    pairsOf(s, accent, skeleton, wallpaper).mapNotNull { p ->
        val ratio = contrast(p.a, p.b)
        if (ratio >= p.min) null else "$name ${p.label} = ${"%.2f".format(ratio)}:1 (needs ${p.min})"
    }
