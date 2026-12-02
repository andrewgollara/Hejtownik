package pl.hejtownik.designsystem.component

import androidx.compose.animation.core.animate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import pl.hejtownik.designsystem.motion.LocalReducedMotion

@Stable
class BottomBarScrollState {
    private var measuredHeight by mutableFloatStateOf(0f)

    var heightPx: Float
        get() = measuredHeight
        set(value) {
            measuredHeight = value
            if (hiddenPx > value) hiddenPx = value
        }

    var hiddenPx by mutableFloatStateOf(0f)
        private set

    val visiblePx: Float get() = (heightPx - hiddenPx).coerceAtLeast(0f)

    val isHidden: Boolean get() = heightPx > 0f && hiddenPx >= heightPx

    fun onContentScrolled(consumedY: Float) {
        if (consumedY == 0f) return
        hiddenPx = (hiddenPx - consumedY).coerceIn(0f, heightPx.coerceAtLeast(0f))
    }

    fun settleTarget(): Float = if (heightPx > 0f && hiddenPx > heightPx / 2f) heightPx else 0f

    fun setHidden(hidden: Float) {
        hiddenPx = hidden.coerceIn(0f, heightPx.coerceAtLeast(0f))
    }

    fun show() {
        hiddenPx = 0f
    }
}

val LocalBottomBarState = staticCompositionLocalOf<BottomBarScrollState?> { null }

class BottomBarScrollConnection(
    private val state: BottomBarScrollState,
    private val reducedMotion: () -> Boolean,
) : NestedScrollConnection {

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {

        state.onContentScrolled(consumed.y)

        if (available.y > 0f && consumed.y == 0f) state.show()
        return Offset.Zero
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {

        settle()
        return Velocity.Zero
    }

    private suspend fun settle() {
        val target = state.settleTarget()
        if (state.hiddenPx == target) return
        if (reducedMotion()) {
            state.setHidden(target)
        } else {
            animate(initialValue = state.hiddenPx, targetValue = target) { value, _ -> state.setHidden(value) }
        }
    }
}

@Composable
fun rememberBottomBarScroll(): Pair<BottomBarScrollState, BottomBarScrollConnection> {
    val state = remember { BottomBarScrollState() }
    val reduced by rememberUpdatedState(LocalReducedMotion.current)
    val connection = remember(state) { BottomBarScrollConnection(state) { reduced } }
    return state to connection
}
