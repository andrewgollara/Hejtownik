package pl.hejtownik.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.launch
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.motion.LocalReducedMotion
import pl.hejtownik.designsystem.theme.HejtoControlMetrics
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtoTheme
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget
import kotlin.math.roundToInt

@Composable
fun HejtoFilterGroup(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    groupLabel: String? = null,
    contentPadding: PaddingValues = PaddingValues(),
    quiet: Boolean = false,
) {
    val requester = remember { BringIntoViewRequester() }

    val bounds = remember(options) { mutableStateMapOf<Int, IntRect>() }
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val margin = with(density) {
        maxOf(contentPadding.calculateStartPadding(direction), contentPadding.calculateEndPadding(direction)).toPx()
    }
    LaunchedEffect(selectedIndex, options.size) {
        if (selectedIndex !in options.indices) return@LaunchedEffect

        withFrameNanos { }
        val size = bounds[selectedIndex]?.size ?: IntSize.Zero
        requester.bringIntoView(Rect(-margin, 0f, size.width + margin, size.height.toFloat()))
    }
    val selectedWord = stringResource(R.string.ds_filter_selected)

    val insetPx = with(density) { ((MinTouchTarget - HejtoControlMetrics.chipHeight) / 2).roundToPx() }
    val pill = rememberPillMotion(bounds[selectedIndex]?.let { IntRect(it.left, it.top + insetPx, it.right, it.bottom - insetPx) })
    Box(
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .selectableGroup()
            .semantics { groupLabel?.let { contentDescription = it } }
            .padding(contentPadding),
    ) {
        PillLayer(pill, Modifier.matchParentSize())
        Row(horizontalArrangement = Arrangement.spacedBy(if (quiet) HejtoSpacing.xs else HejtoSpacing.chipGap)) {
            options.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                ChoiceChipBody(
                    label = label,
                    selected = selected,
                    onClick = { if (!selected) onSelect(index) },
                    quiet = quiet,

                    pillCoverage = { pill.coverage(bounds[index]) },
                    selectedWord = selectedWord,
                    modifier = Modifier
                        .onPlaced { coordinates ->
                            val at = coordinates.positionInParent()
                            bounds[index] = IntRect(IntOffset(at.x.roundToInt(), at.y.roundToInt()), coordinates.size)
                        }
                        .then(if (selected) Modifier.bringIntoViewRequester(requester) else Modifier),
                )
            }
        }
    }
}

@Stable
private class PillMotion {
    val x = Animatable(0f)
    val y = Animatable(0f)
    val width = Animatable(0f)
    val height = Animatable(0f)
    var placed by mutableStateOf(false)

    fun coverage(chip: IntRect?): Float {
        if (!placed || chip == null || chip.width <= 0) return 0f
        val left = maxOf(x.value, chip.left.toFloat())
        val right = minOf(x.value + width.value, chip.right.toFloat())
        return ((right - left) / chip.width).coerceIn(0f, 1f)
    }
}

@Composable
private fun rememberPillMotion(target: IntRect?): PillMotion {
    val reduced = LocalReducedMotion.current
    val spec = if (reduced) snap() else MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val motion = remember { PillMotion() }
    LaunchedEffect(target, reduced) {
        if (target == null) {
            motion.placed = false
            return@LaunchedEffect
        }
        if (!motion.placed) {
            motion.x.snapTo(target.left.toFloat())
            motion.y.snapTo(target.top.toFloat())
            motion.width.snapTo(target.width.toFloat())
            motion.height.snapTo(target.height.toFloat())
            motion.placed = true
        } else {
            launch { motion.x.animateTo(target.left.toFloat(), spec) }
            launch { motion.y.animateTo(target.top.toFloat(), spec) }
            launch { motion.width.animateTo(target.width.toFloat(), spec) }
            motion.height.animateTo(target.height.toFloat(), spec)
        }
    }
    return motion
}

@Composable
private fun PillLayer(pill: PillMotion, modifier: Modifier) {
    val color = HejtoTheme.accent.accent
    Box(
        modifier.drawBehind {
            if (!pill.placed) return@drawBehind
            val h = pill.height.value.coerceAtLeast(0f)
            drawRoundRect(
                color = color,
                topLeft = Offset(pill.x.value, pill.y.value),
                size = Size(pill.width.value.coerceAtLeast(0f), h),
                cornerRadius = CornerRadius(h / 2f),
            )
        },
    )
}

@Composable
fun HejtoChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    quiet: Boolean = false,
) {
    ChoiceChipBody(
        label = label,
        selected = selected,
        onClick = onClick,
        quiet = quiet,
        pillCoverage = null,
        selectedWord = stringResource(R.string.ds_filter_selected),
        modifier = modifier,
    )
}

@Composable
private fun ChoiceChipBody(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    quiet: Boolean,
    pillCoverage: (() -> Float)?,
    selectedWord: String,
    modifier: Modifier = Modifier,
) {
    val reduced = LocalReducedMotion.current
    val accent = HejtoTheme.accent
    val colors = MaterialTheme.colorScheme
    val colorSpec = if (reduced) snap<Color>() else MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
    val restInk = if (quiet) colors.onSurfaceVariant else colors.onSurface
    val restOutline = if (quiet) Color.Transparent else colors.outline
    val ink: Color
    val outline: Color
    val fill: Color
    if (pillCoverage == null) {
        ink = animateColorAsState(if (selected) accent.onAccent else restInk, colorSpec, label = "chipText").value
        outline = animateColorAsState(if (selected) Color.Transparent else restOutline, colorSpec, label = "chipOutline").value
        fill = animateColorAsState(if (selected) accent.accent else Color.Transparent, colorSpec, label = "chipFill").value
    } else {
        val covered = pillCoverage()
        ink = lerp(restInk, accent.onAccent, covered)
        outline = lerp(restOutline, Color.Transparent, covered)
        fill = Color.Transparent
    }

    val inset = (MinTouchTarget - HejtoControlMetrics.chipHeight) / 2
    Box(
        modifier = modifier
            .heightIn(min = MinTouchTarget)
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .semantics { if (selected) stateDescription = selectedWord }
            .padding(vertical = inset),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier

                .heightIn(min = HejtoControlMetrics.chipHeight)
                .background(fill, CircleShape)
                .border(HejtoControlMetrics.chipOutline, outline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = HejtoSpacing.l, vertical = HejtoSpacing.xs),
            )
        }
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun HejtoFilterGroupPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Column(Modifier.padding(HejtoSpacing.l), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m)) {
                HejtoFilterGroup(
                    options = listOf("Gorące", "Najnowsze", "Najlepsze", "Komentowane"),
                    selectedIndex = 1,
                    onSelect = {},
                    groupLabel = "Sortowanie",
                )
                HejtoFilterGroup(
                    options = listOf("3 godz.", "6 godz.", "12 godz.", "Dzień", "Tydzień", "Miesiąc", "Wszystko"),
                    selectedIndex = 3,
                    onSelect = {},
                    groupLabel = "Okres",
                    quiet = true,
                )
            }
        }
    }
}
