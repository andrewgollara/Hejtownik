package pl.hejtownik.android.ui.common

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember

private const val PrefetchDistance = 4

@Composable
fun LoadNextNearTheEnd(listState: LazyListState, keys: List<Any?>, onLoadNext: () -> Unit) {
    val nearEnd by remember(listState) {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            info.totalItemsCount > 0 && lastVisible >= info.totalItemsCount - 1 - PrefetchDistance
        }
    }
    LaunchedEffect(nearEnd, keys) {
        if (nearEnd) onLoadNext()
    }
}
