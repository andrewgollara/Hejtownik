package pl.hejtownik.android.ui.stats

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import pl.hejtownik.android.R
import pl.hejtownik.android.stats.StatsLinks
import pl.hejtownik.android.ui.route.LeaveAlertDialog
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.designsystem.markdown.openCustomTab

internal fun isAddEntryUrl(url: String): Boolean = url.endsWith("/add") || url.endsWith("/add_custom")

@Composable
internal fun StatsLeaveDialog(
    url: String,
    mode: RouteMode,
    onDismiss: () -> Unit,
    open: ((String) -> Boolean)? = null,
) {
    val context = LocalContext.current
    var noBrowser by remember(url) { mutableStateOf(false) }
    val onConfirm = {
        val opened = (open ?: { address -> context.openCustomTab(address) })(url)
        if (opened) onDismiss() else noBrowser = true
    }
    if (noBrowser) {
        LeaveAlertDialog(
            title = stringResource(R.string.stats_leave_title),
            lines = listOf(stringResource(R.string.stats_leave_no_browser)),
            confirmLabel = stringResource(R.string.stats_leave_ok),
            cancelLabel = null,
            onConfirm = onDismiss,
            onDismiss = onDismiss,
        )
    } else {
        LeaveAlertDialog(
            title = stringResource(R.string.stats_leave_title),
            lines = listOfNotNull(
                stringResource(StatsLinks.leaveQuestion(mode)),
                if (isAddEntryUrl(url)) stringResource(R.string.stats_leave_add_note) else null,
            ),
            confirmLabel = stringResource(R.string.route_leave_open),
            cancelLabel = stringResource(R.string.route_leave_cancel),
            onConfirm = onConfirm,
            onDismiss = onDismiss,
        )
    }
}
