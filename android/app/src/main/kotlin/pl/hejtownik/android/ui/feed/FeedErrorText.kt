package pl.hejtownik.android.ui.feed

import androidx.annotation.StringRes
import pl.hejtownik.android.R
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.designsystem.component.HejtoStateKind

val FeedError.messageRes: Int
    @StringRes get() = when (this) {
        FeedError.Network -> R.string.feed_error_network
        FeedError.RateLimited -> R.string.feed_error_rate_limited
        FeedError.Server -> R.string.feed_error_server
        FeedError.Decoding -> R.string.feed_error_decoding
        FeedError.Unauthorized -> R.string.feed_error_unauthorized
        FeedError.Forbidden -> R.string.feed_error_forbidden
        FeedError.NotFound -> R.string.feed_error_not_found
        FeedError.Other -> R.string.feed_error_other
    }

fun FeedError.stateKind(): HejtoStateKind = if (this == FeedError.Network) HejtoStateKind.Offline else HejtoStateKind.Waiting
