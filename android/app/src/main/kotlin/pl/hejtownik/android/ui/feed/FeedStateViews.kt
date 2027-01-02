package pl.hejtownik.android.ui.feed

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import pl.hejtownik.android.R
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.route.viaProxy
import pl.hejtownik.android.ui.route.LocalOpenRouteSettings
import pl.hejtownik.android.ui.route.LocalRouteMode
import pl.hejtownik.designsystem.component.HejtoLoadingIndicator
import pl.hejtownik.designsystem.component.HejtoState
import pl.hejtownik.designsystem.component.HejtoStateAction
import pl.hejtownik.designsystem.component.HejtoStateKind
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
fun FeedEmptyState(
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = stringResource(R.string.feed_empty_title),
    body: String = stringResource(R.string.feed_empty_body),
    kind: HejtoStateKind = HejtoStateKind.Empty,
) {
    HejtoState(
        kind = kind,
        title = title,
        body = body,
        modifier = modifier,
        action = { HejtoStateAction(text = stringResource(R.string.feed_retry), onClick = onRefresh) },
    )
}

@Composable
fun LoginRequiredState(message: String, onLogin: () -> Unit, modifier: Modifier = Modifier) {
    HejtoState(
        kind = HejtoStateKind.Locked,
        title = stringResource(R.string.feed_login_required_title),
        body = message,
        modifier = modifier,
        action = { HejtoStateAction(text = stringResource(R.string.feed_login_button), onClick = onLogin) },
    )
}

@Composable
fun FeedErrorState(
    kind: FeedError,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    message: String = stringResource(kind.messageRes),
) {
    val offline = kind == FeedError.Network
    HejtoState(
        kind = kind.stateKind(),
        title = stringResource(if (offline) R.string.feed_error_network_title else R.string.feed_error_title),
        body = if (offline) stringResource(R.string.feed_error_network_body) else message,
        modifier = modifier,
        action = {
            HejtoStateAction(text = stringResource(R.string.feed_retry), onClick = onRetry)
            RouteRefusedAction(kind)
        },
    )
}

@Composable
fun RouteRefusedAction(kind: FeedError, modifier: Modifier = Modifier) {
    val open = LocalOpenRouteSettings.current ?: return
    if (!LocalRouteMode.current.viaProxy || !kind.refusesRoute) return
    TextButton(onClick = open, modifier = modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.route_refused_action)) }
}

@Composable
fun FeedRefreshErrorBar(kind: FeedError, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            ) {
                Text(text = stringResource(R.string.feed_refresh_failed), style = MaterialTheme.typography.labelLarge)
                Text(text = stringResource(kind.messageRes), style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                Text(stringResource(R.string.feed_retry))
            }
        }
    }
}

@Composable
fun FeedFooter(
    appending: Boolean,
    appendError: FeedError?,
    endReached: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {

    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top,
    ) {
        when {
            appendError != null -> {
                Text(
                    text = stringResource(appendError.messageRes),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .padding(horizontal = 32.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                )
                TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                    Text(stringResource(R.string.feed_retry))
                }
            }
            appending -> HejtoLoadingIndicator()
            endReached -> Text(
                text = stringResource(R.string.feed_end),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun FeedStateViewsPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                FeedEmptyState(onRefresh = {})
                LoginRequiredState(message = stringResource(R.string.feed_login_required_followed), onLogin = {})
                FeedErrorState(kind = FeedError.Network, onRetry = {})
                FeedRefreshErrorBar(kind = FeedError.Server, onRetry = {})
                FeedFooter(appending = false, appendError = FeedError.RateLimited, endReached = false, onRetry = {})
                FeedFooter(appending = true, appendError = null, endReached = false, onRetry = {})
                FeedFooter(appending = false, appendError = null, endReached = true, onRetry = {})
            }
        }
    }
}
