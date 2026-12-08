package pl.hejtownik.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CardElevation
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import pl.hejtownik.designsystem.theme.HejtoBarMetrics
import pl.hejtownik.designsystem.theme.HejtoElevation
import pl.hejtownik.designsystem.theme.LocalHejtoLook

object HejtoTopAppBarDefaults {
    @Composable
    fun colors(): TopAppBarColors = TopAppBarDefaults.topAppBarColors(
        containerColor = HejtoElevation.Floor.container(),
        scrolledContainerColor = HejtoElevation.Sticky.container(),
    )
}

object HejtoSheetDefaults {
    val containerColor: Color
        @Composable get() = HejtoElevation.Sheet.container()

    val tonalElevation: Dp = 0.dp

    val scrimColor: Color
        @Composable get() = MaterialTheme.colorScheme.scrim.copy(alpha = HejtoElevation.Sheet.scrim)

    const val ListHeightFraction: Float = 0.6f
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberHejtoSheetState() = rememberBottomSheetState(
    initialValue = SheetValue.Hidden,
    enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
)

fun Modifier.hejtoSheetMinHeight(fraction: Float = HejtoSheetDefaults.ListHeightFraction): Modifier = layout { measurable, constraints ->
    val floor = if (constraints.hasBoundedHeight) (constraints.maxHeight * fraction).roundToInt() else 0
    val placeable = measurable.measure(constraints.copy(minHeight = maxOf(constraints.minHeight, floor)))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

object HejtoCardDefaults {
    @Composable
    fun colors(): CardColors = CardDefaults.cardColors(containerColor = HejtoElevation.Card.container())

    @Composable
    fun border(): BorderStroke = BorderStroke(HejtoElevation.Card.hairline, MaterialTheme.colorScheme.outlineVariant)

    @Composable
    fun elevation(): CardElevation = CardDefaults.cardElevation(
        defaultElevation = HejtoElevation.Card.shadow,
        pressedElevation = HejtoElevation.Card.shadow,
        focusedElevation = HejtoElevation.Card.shadow,
        hoveredElevation = HejtoElevation.Card.shadow,
        draggedElevation = HejtoElevation.Card.shadow,
        disabledElevation = HejtoElevation.Card.shadow,
    )
}

@Composable
fun hejtoTopBarHeight(): Dp =
    if (LocalHejtoLook.current.compactBars) HejtoBarMetrics.compactTopBarHeight else TopAppBarDefaults.TopAppBarExpandedHeight
