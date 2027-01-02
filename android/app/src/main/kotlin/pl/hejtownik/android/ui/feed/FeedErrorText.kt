package pl.hejtownik.android.ui.feed

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import pl.hejtownik.android.R
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.route.viaProxy
import pl.hejtownik.android.ui.route.LocalRouteMode
import pl.hejtownik.designsystem.component.HejtoStateKind

val FeedError.messageRes: Int
    @Composable
    @StringRes
    get() = messageRes(LocalRouteMode.current.viaProxy)

@StringRes
fun FeedError.messageRes(viaProxy: Boolean): Int = when {
    viaProxy && refusesRoute -> R.string.route_refused_feed
    else -> when (this) {
        FeedError.Network -> R.string.feed_error_network
        FeedError.RateLimited -> R.string.feed_error_rate_limited
        FeedError.Server, FeedError.Challenge -> R.string.feed_error_server
        FeedError.Decoding -> R.string.feed_error_decoding
        FeedError.Unauthorized -> R.string.feed_error_unauthorized
        FeedError.Forbidden -> R.string.feed_error_forbidden
        FeedError.NotFound -> R.string.feed_error_not_found
        FeedError.Other -> R.string.feed_error_other
    }
}

val FeedError.refusesRoute: Boolean get() = this == FeedError.Forbidden || this == FeedError.Challenge

fun FeedError.stateKind(): HejtoStateKind = if (this == FeedError.Network) HejtoStateKind.Offline else HejtoStateKind.Waiting
