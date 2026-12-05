package pl.hejtownik.designsystem.theme

import androidx.compose.material3.Shapes
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp

enum class HejtoPalette(val stored: String) {
    Hejto("hejto"),
    Amber("amber"),
    Forest("forest"),
    Sea("sea"),
    Violet("violet"),
    Graphite("graphite"),
    ;

    companion object {

        fun fromStored(value: String?): HejtoPalette = entries.firstOrNull { it.stored == value } ?: Hejto
    }
}

enum class CardDensity(val stored: String, val cardPadding: Dp, val blockGap: Dp, val cardGap: Dp) {
    Compact("compact", cardPadding = HejtoSpacing.m, blockGap = HejtoSpacing.s, cardGap = HejtoSpacing.xs),
    Comfortable("comfortable", cardPadding = HejtoSpacing.cardPadding, blockGap = HejtoSpacing.blockGap, cardGap = HejtoSpacing.cardGap),
    ;

    companion object {
        fun fromStored(value: String?): CardDensity = entries.firstOrNull { it.stored == value } ?: Comfortable
    }
}

enum class CornerStyle(val stored: String, val scale: Float) {
    Sharper("sharper", 0.5f),
    Standard("standard", 1f),
    Rounder("rounder", 1.5f),
    ;

    companion object {
        fun fromStored(value: String?): CornerStyle = entries.firstOrNull { it.stored == value } ?: Standard
    }
}

enum class AvatarShape(val stored: String, val shape: Shape) {
    Circle("circle", HejtoShapeRoles.avatarCircle),
    Squircle("squircle", HejtoShapeRoles.avatarSquircle),
    ;

    companion object {
        fun fromStored(value: String?): AvatarShape = entries.firstOrNull { it.stored == value } ?: Circle
    }
}

@Immutable
data class HejtoLook(
    val palette: HejtoPalette = HejtoPalette.Hejto,
    val density: CardDensity = CardDensity.Comfortable,
    val corners: CornerStyle = CornerStyle.Standard,
    val avatarShape: AvatarShape = AvatarShape.Circle,
    val showCounters: Boolean = true,
    val showRankBadges: Boolean = true,
    val naturalFeedImages: Boolean = true,
    val compactBars: Boolean = false,
    val mirrorBottomBar: Boolean = false,
    val doubleTapLike: Boolean = false,
) {
    companion object {
        val Default = HejtoLook()
    }
}

val LocalHejtoLook = staticCompositionLocalOf { HejtoLook.Default }

fun hejtoShapes(corners: CornerStyle): Shapes = if (corners == CornerStyle.Standard) HejtoShapes else HejtoShapeRoles.shapes(corners.scale)
