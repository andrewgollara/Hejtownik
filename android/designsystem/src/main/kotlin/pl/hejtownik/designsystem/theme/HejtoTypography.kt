package pl.hejtownik.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import pl.hejtownik.designsystem.R

private fun display(weight: Int) = Font(
    resId = R.font.bricolage_grotesque_variable,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

private fun text(weight: Int) = Font(
    resId = R.font.roboto_flex_variable,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

val HejtoDisplayFontFamily: FontFamily = FontFamily(display(600), display(700), display(800))

val HejtoTextFontFamily: FontFamily = FontFamily(text(400), text(500), text(600), text(700))

private val Base = Typography()

private fun TextStyle.display(size: Int, line: Int, weight: Int): TextStyle =
    copy(fontFamily = HejtoDisplayFontFamily, fontWeight = FontWeight(weight), fontSize = size.sp, lineHeight = line.sp)

private fun TextStyle.text(size: Int, line: Int, weight: Int): TextStyle =
    copy(fontFamily = HejtoTextFontFamily, fontWeight = FontWeight(weight), fontSize = size.sp, lineHeight = line.sp)

private fun TextStyle.face(family: FontFamily): TextStyle = copy(fontFamily = family)

val HejtoTypography: Typography = Base.copy(
    displayLarge = Base.displayLarge.face(HejtoDisplayFontFamily).copy(fontWeight = FontWeight.ExtraBold),
    displayMedium = Base.displayMedium.face(HejtoDisplayFontFamily).copy(fontWeight = FontWeight.ExtraBold),
    displaySmall = Base.displaySmall.display(32, 38, 800),
    headlineLarge = Base.headlineLarge.display(32, 40, 700),
    headlineMedium = Base.headlineMedium.display(28, 36, 700),
    headlineSmall = Base.headlineSmall.display(24, 30, 700),
    titleLarge = Base.titleLarge.display(20, 26, 700),
    titleMedium = Base.titleMedium.display(18, 24, 600),
    titleSmall = Base.titleSmall.face(HejtoTextFontFamily).copy(fontWeight = FontWeight.SemiBold),
    bodyLarge = Base.bodyLarge.text(16, 25, 400),
    bodyMedium = Base.bodyMedium.text(15, 22, 400),
    bodySmall = Base.bodySmall.face(HejtoTextFontFamily),
    labelLarge = Base.labelLarge.text(14, 20, 600),
    labelMedium = Base.labelMedium.text(12, 16, 500),
    labelSmall = Base.labelSmall.text(11, 16, 500),
    displayLargeEmphasized = Base.displayLargeEmphasized.face(HejtoDisplayFontFamily),
    displayMediumEmphasized = Base.displayMediumEmphasized.face(HejtoDisplayFontFamily),
    displaySmallEmphasized = Base.displaySmallEmphasized.face(HejtoDisplayFontFamily),
    headlineLargeEmphasized = Base.headlineLargeEmphasized.face(HejtoDisplayFontFamily),
    headlineMediumEmphasized = Base.headlineMediumEmphasized.face(HejtoDisplayFontFamily),
    headlineSmallEmphasized = Base.headlineSmallEmphasized.face(HejtoDisplayFontFamily),
    titleLargeEmphasized = Base.titleLargeEmphasized.face(HejtoDisplayFontFamily),
    titleMediumEmphasized = Base.titleMediumEmphasized.face(HejtoDisplayFontFamily),
    titleSmallEmphasized = Base.titleSmallEmphasized.face(HejtoTextFontFamily),
    bodyLargeEmphasized = Base.bodyLargeEmphasized.face(HejtoTextFontFamily),
    bodyMediumEmphasized = Base.bodyMediumEmphasized.face(HejtoTextFontFamily),
    bodySmallEmphasized = Base.bodySmallEmphasized.face(HejtoTextFontFamily),
    labelLargeEmphasized = Base.labelLargeEmphasized.face(HejtoTextFontFamily),
    labelMediumEmphasized = Base.labelMediumEmphasized.face(HejtoTextFontFamily),
    labelSmallEmphasized = Base.labelSmallEmphasized.face(HejtoTextFontFamily),
)
