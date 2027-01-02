package pl.hejtownik.android.ui

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.interact.SnackbarLength
import pl.hejtownik.android.route.viaProxy
import pl.hejtownik.android.ui.route.LocalRouteMode

val LocalSnackbarHostState = staticCompositionLocalOf<SnackbarHostState?> { null }

@Composable
fun ShellSnackbarHost(modifier: Modifier = Modifier) {
    val state = LocalSnackbarHostState.current ?: remember { SnackbarHostState() }
    SnackbarHost(hostState = state, modifier = modifier)
}

@Composable
fun ShellSnackbarEffect(controller: SnackbarController, hostState: SnackbarHostState) {
    val message by controller.current.collectAsStateWithLifecycle()
    val resources = LocalContext.current.resources
    val ban by koinInject<ViewerStore>().ban.collectAsStateWithLifecycle()
    val viaProxy = LocalRouteMode.current.viaProxy
    LaunchedEffect(message) {
        val shown = message ?: return@LaunchedEffect
        val strings = StringSource { id, args -> resources.getString(id, *args) }
        val result = hostState.showSnackbar(
            message = shown.text.render(strings, ban, viaProxy = viaProxy),
            actionLabel = shown.action?.let { resources.getString(it.label.labelRes) },
            duration = if (shown.length == SnackbarLength.Long) SnackbarDuration.Long else SnackbarDuration.Short,
        )
        when (result) {
            SnackbarResult.ActionPerformed -> controller.performAction(shown)
            SnackbarResult.Dismissed -> controller.dismissed(shown)
        }
    }
}
