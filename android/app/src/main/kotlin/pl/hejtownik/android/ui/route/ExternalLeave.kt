package pl.hejtownik.android.ui.route

import android.content.ActivityNotFoundException
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import pl.hejtownik.android.R
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RoutePolicy
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget

enum class LeaveKind {
    Browser,

    Share,
}

class PendingLeave internal constructor(val kind: LeaveKind, val mode: RouteMode, internal val proceed: () -> Unit)

@Stable
class ExternalLeaveGate(private val mustAsk: () -> Boolean, private val modeNow: () -> RouteMode = { RouteMode.Tor }) {
    var pending: PendingLeave? by mutableStateOf(null)
        private set

    fun request(kind: LeaveKind, proceed: () -> Unit) {
        if (mustAsk()) pending = PendingLeave(kind, modeNow(), proceed) else proceed()
    }

    fun confirm() {
        val leave = pending ?: return
        pending = null
        leave.proceed()
    }

    fun dismiss() {
        pending = null
    }

    companion object {
        val Direct = ExternalLeaveGate(mustAsk = { false })
    }
}

val LocalExternalLeave = androidx.compose.runtime.staticCompositionLocalOf { ExternalLeaveGate.Direct }

class LeavingUriHandler(private val delegate: UriHandler, private val gate: ExternalLeaveGate) : UriHandler {
    override fun openUri(uri: String) {
        gate.request(LeaveKind.Browser) {
            try {
                delegate.openUri(uri)
            } catch (_: IllegalArgumentException) {

            } catch (_: ActivityNotFoundException) {

            }
        }
    }
}

@Composable
fun RouteLeaveHost(policy: RoutePolicy, content: @Composable () -> Unit) {
    val gate = remember(policy) { ExternalLeaveGate(mustAsk = { policy.mode == RouteMode.Tor || policy.mode == RouteMode.Proxy }, modeNow = { policy.mode }) }
    val delegate = LocalUriHandler.current
    val handler = remember(delegate, gate) { LeavingUriHandler(delegate, gate) }
    CompositionLocalProvider(LocalExternalLeave provides gate, LocalUriHandler provides handler) {
        content()
    }
    ExternalLeaveDialog(gate)
}

@Composable
fun ExternalLeaveDialog(gate: ExternalLeaveGate) {
    val pending = gate.pending ?: return
    LeaveAlertDialog(
        title = stringResource(if (pending.mode == RouteMode.Proxy) R.string.route_leave_title_proxy else R.string.route_leave_title),
        lines = listOf(
            stringResource(
                when (pending.kind) {
                    LeaveKind.Browser -> if (pending.mode == RouteMode.Proxy) R.string.route_leave_link_proxy else R.string.route_leave_link
                    LeaveKind.Share -> if (pending.mode == RouteMode.Proxy) R.string.route_leave_share_proxy else R.string.route_leave_share
                },
            ),
        ),
        confirmLabel = stringResource(if (pending.kind == LeaveKind.Browser) R.string.route_leave_open else R.string.route_leave_share_ok),
        cancelLabel = stringResource(R.string.route_leave_cancel),
        onConfirm = gate::confirm,
        onDismiss = gate::dismiss,
    )
}

@Composable
fun LeaveAlertDialog(
    title: String,
    lines: List<String>,
    confirmLabel: String,
    cancelLabel: String?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
                lines.forEach { Text(it) }
            }
        },
        confirmButton = { TextButton(onClick = onConfirm, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(confirmLabel) } },
        dismissButton = cancelLabel?.let { label -> { TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(label) } } },
    )
}
