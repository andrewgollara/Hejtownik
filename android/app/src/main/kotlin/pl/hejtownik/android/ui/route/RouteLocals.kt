package pl.hejtownik.android.ui.route

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.collectAsState
import pl.hejtownik.android.route.WebViewAccess
import pl.hejtownik.android.route.WebViewGate
import pl.hejtownik.core.route.RouteMode

val LocalWebViewAccess = staticCompositionLocalOf<WebViewAccess> { WebViewAccess.Allowed(0) }

val LocalWebViewGate = staticCompositionLocalOf<WebViewGate> { WebViewGate.Open }

val LocalRouteMode = staticCompositionLocalOf { RouteMode.Off }

val LocalOpenRouteSettings = staticCompositionLocalOf<(() -> Unit)?> { null }

@Composable
fun WebViewAccessHost(gate: WebViewGate, content: @Composable () -> Unit) {

    val access by gate.access.collectAsState()
    CompositionLocalProvider(LocalWebViewAccess provides access, LocalWebViewGate provides gate) { content() }
}
