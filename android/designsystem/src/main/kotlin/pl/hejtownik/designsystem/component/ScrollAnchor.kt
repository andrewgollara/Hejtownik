package pl.hejtownik.designsystem.component

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.launch

@Composable
fun Modifier.keepsScrollAnchor(state: LazyListState, key: Any): Modifier {
    val lastHeight = remember(key) { intArrayOf(-1) }
    val scope = rememberCoroutineScope()
    return this.onSizeChanged { size ->
        val previous = lastHeight[0]
        lastHeight[0] = size.height
        val delta = size.height - previous
        if (previous < 0 || delta == 0) return@onSizeChanged
        val info = state.layoutInfo
        val row = info.visibleItemsInfo.firstOrNull { it.key == key } ?: return@onSizeChanged
        val partlyScrolledAway = row.index == state.firstVisibleItemIndex && state.firstVisibleItemScrollOffset > 0
        val middle = (info.viewportStartOffset + info.viewportEndOffset) / 2
        if (partlyScrolledAway && row.offset + previous <= middle) {
            scope.launch { state.dispatchRawDelta(delta.toFloat()) }
        }
    }
}
