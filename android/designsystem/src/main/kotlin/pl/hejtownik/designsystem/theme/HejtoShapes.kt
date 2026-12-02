package pl.hejtownik.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object HejtoShapeRoles {
    val extraSmall: Dp = 8.dp
    val small: Dp = 12.dp
    val medium: Dp = 16.dp
    val large: Dp = 24.dp
    val extraLarge: Dp = 32.dp

    fun concentric(card: Dp, padding: Dp, corners: CornerStyle = CornerStyle.Standard): Dp =
        maxOf(card * corners.scale - padding, extraSmall * corners.scale)

    fun shapes(scale: Float): Shapes = Shapes(
        extraSmall = RoundedCornerShape(extraSmall * scale),
        small = RoundedCornerShape(small * scale),
        medium = RoundedCornerShape(medium * scale),
        large = RoundedCornerShape(large * scale),
        extraLarge = RoundedCornerShape(extraLarge * scale),
    )

    val avatarCircle: Shape = RoundedCornerShape(percent = 50)

    val avatarSquircle: Shape = RoundedCornerShape(percent = 30)
}

val HejtoShapes: Shapes = HejtoShapeRoles.shapes(1f)
