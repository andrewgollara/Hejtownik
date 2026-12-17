package pl.hejtownik.android.ui.profile

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Velocity
import kotlin.math.roundToInt

@Stable
internal class CollapsingHeaderState(initialOffset: Float = 0f) {
    var offset by mutableFloatStateOf(initialOffset)
        private set

    var range: Float = 0f
        internal set

    fun scrollBy(delta: Float): Float {
        val current = offset.coerceIn(0f, range.coerceAtLeast(0f))
        val target = (current - delta).coerceIn(0f, range.coerceAtLeast(0f))
        offset = target
        return current - target
    }

    companion object {
        val Saver: Saver<CollapsingHeaderState, Float> = Saver(save = { it.offset }, restore = { CollapsingHeaderState(it) })
    }
}

internal fun pinsControls(controlsHeight: Int, viewportHeight: Int): Boolean = controlsHeight * 3 <= viewportHeight

@Composable
internal fun CollapsingProfileLayout(
    state: CollapsingHeaderState,
    listState: LazyListState,
    header: @Composable () -> Unit,
    controls: @Composable () -> Unit,
    content: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dragState = rememberScrollableState { delta -> state.scrollBy(delta) }
    val connection = remember(state, listState) {
        object : NestedScrollConnection {

            var pulled = 0f

            private fun atTheTop(delta: Float) =
                !listState.canScrollBackward || (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < delta)

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val delta = available.y
                val fromFinger = source == NestedScrollSource.UserInput
                return when {
                    delta > 0f && atTheTop(delta) -> {
                        val used = state.scrollBy(delta)
                        if (fromFinger) pulled += delta - used
                        Offset(0f, used)
                    }
                    delta < 0f && fromFinger && pulled > 0f -> {
                        val undone = minOf(-delta, pulled)
                        pulled -= undone
                        val rest = -delta - undone
                        if (rest > 0f) Offset(0f, state.scrollBy(-rest)) else Offset.Zero
                    }
                    delta < 0f -> Offset(0f, state.scrollBy(delta))
                    else -> Offset.Zero
                }
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                pulled = 0f
                return Velocity.Zero
            }
        }
    }
    Layout(
        content = {
            Box(Modifier.scrollable(dragState, Orientation.Vertical)) { header() }
            Box(Modifier.scrollable(dragState, Orientation.Vertical)) { controls() }
            Box(Modifier.nestedScroll(connection).clipToBounds()) { content() }
        },
        modifier = modifier.clipToBounds(),
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val loose = Constraints(minWidth = width, maxWidth = width)
        val headerPlaceable = measurables[0].measure(loose)
        val controlsPlaceable = measurables[1].measure(loose)
        val pinned = pinsControls(controlsPlaceable.height, height)
        val range = headerPlaceable.height + if (pinned) 0 else controlsPlaceable.height
        state.range = range.toFloat()
        val collapsed = state.offset.coerceIn(0f, range.toFloat()).roundToInt()
        val controlsTop = headerPlaceable.height - collapsed
        val contentTop = controlsTop + controlsPlaceable.height
        val contentHeight = (height - contentTop).coerceAtLeast(0)
        val contentPlaceable = measurables[2].measure(Constraints.fixed(width, contentHeight))
        layout(width, height) {
            headerPlaceable.place(0, -collapsed)
            controlsPlaceable.place(0, controlsTop)
            contentPlaceable.place(0, contentTop)
        }
    }
}
