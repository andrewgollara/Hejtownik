package pl.hejtownik.android.commandcenter

import androidx.compose.runtime.Immutable
import pl.hejtownik.core.livewatch.source.LiveFeed
import pl.hejtownik.core.livewatch.source.ReportsState
import pl.hejtownik.core.livewatch.source.StreamState
import pl.hejtownik.core.livewatch.source.LiveComment
import pl.hejtownik.core.livewatch.source.LiveDecision
import pl.hejtownik.core.livewatch.source.LivePost

@Immutable
data class LiveWidgets(
    val reports: ReportsState = ReportsState(),
    val posts: StreamState<LivePost> = StreamState(),
    val comments: StreamState<LiveComment> = StreamState(),
    val decisions: StreamState<LiveDecision> = StreamState(),
) {
    companion object {
        val Empty = LiveWidgets()

        fun of(feed: LiveFeed): LiveWidgets = LiveWidgets(feed.reports.value, feed.posts.value, feed.comments.value, feed.decisions.value)
    }
}
