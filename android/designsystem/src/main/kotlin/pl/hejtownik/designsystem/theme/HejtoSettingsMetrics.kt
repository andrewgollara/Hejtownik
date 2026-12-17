package pl.hejtownik.designsystem.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object HejtoSettingsMetrics {
    val rowMinHeight: Dp
        @Composable
        @ReadOnlyComposable
        get() = MinTouchTarget

    val rowGap: Dp = 0.dp

    val rowTextPadding: Dp = HejtoSpacing.xs

    val rowPartsGap: Dp = HejtoSpacing.l

    val segmentedHeight: Dp = 40.dp

    val infoIcon: Dp = 20.dp

    val controlGap: Dp = HejtoSpacing.xs

    val controlRowPadding: Dp = HejtoSpacing.xs

    val groupPaddingVertical: Dp = HejtoSpacing.xs

    val groupPaddingHorizontal: Dp = HejtoSpacing.l

    val groupMargin: Dp = HejtoSpacing.l

    val headerIndent: Dp = HejtoSpacing.xxl

    val chevronBadge: Dp = 32.dp

    val subheadingTop: Dp = HejtoSpacing.s
    val subheadingBottom: Dp = HejtoSpacing.xs

    val noteVerticalPadding: Dp = HejtoSpacing.xs
}
