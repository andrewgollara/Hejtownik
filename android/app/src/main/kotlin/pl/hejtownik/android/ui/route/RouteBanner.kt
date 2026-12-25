package pl.hejtownik.android.ui.route

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import pl.hejtownik.android.R
import pl.hejtownik.android.route.RouteSwitcher
import pl.hejtownik.android.route.RouteView
import pl.hejtownik.android.route.WebViewGate
import pl.hejtownik.android.route.bannerLine
import pl.hejtownik.android.route.view
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
fun RouteBannerHost(
    modifier: Modifier = Modifier,
    switcher: RouteSwitcher = koinInject(),
    webViewGate: WebViewGate = koinInject(),
    content: @Composable () -> Unit,
) {
    val flow = remember(switcher) { switcher.policy.view() }
    val initial = remember(switcher) { RouteView(switcher.policy.mode, switcher.policy.state.value) }
    val view by flow.collectAsStateWithLifecycle(initial)
    val shown = bannerLine(view) != null
    Column(modifier.fillMaxSize()) {
        RouteBanner(view = view, onRetry = switcher::retry, onDisable = { switcher.disable() })

        Box(
            Modifier.weight(1f).fillMaxWidth().then(if (shown) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier),
            propagateMinConstraints = true,
        ) {

            CompositionLocalProvider(LocalRouteMode provides view.mode) {
                WebViewAccessHost(webViewGate) { RouteLeaveHost(switcher.policy) { content() } }
            }
        }
    }
}

@Composable
fun RouteBanner(view: RouteView, onRetry: () -> Unit, onDisable: () -> Unit, modifier: Modifier = Modifier) {
    val line = bannerLine(view) ?: return
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Column(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = HejtoSpacing.screenMargin, vertical = HejtoSpacing.s),
        ) {
            Text(
                text = line.text(),
                style = MaterialTheme.typography.titleSmall,

                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            Text(text = stringResource(R.string.route_banner_paused), style = MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.route_retry)) }
                TextButton(onClick = onDisable, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.route_disable)) }
            }
        }
    }
}
