package pl.hejtownik.android.commandcenter

import androidx.compose.runtime.Immutable
import pl.hejtownik.core.livewatch.TrendMetric
import pl.hejtownik.core.livewatch.TrendPeriod
import pl.hejtownik.core.livewatch.hits.WatchFeedItem
import pl.hejtownik.core.livewatch.hot.Heat
import pl.hejtownik.core.watch.WatchSeverity
import pl.hejtownik.designsystem.component.HejtoAgeThresholds
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

@Immutable
class NeedsYou private constructor(private val keys: Set<String>, private val unlimited: Boolean = false) {
    operator fun contains(key: String): Boolean = unlimited || key in keys

    val size: Int get() = keys.size

    override fun toString(): String = "NeedsYou(${if (unlimited) "unlimited" else keys.size.toString()})"

    companion object {
        const val MAX = 3

        val None = NeedsYou(emptySet())

        val Unlimited = NeedsYou(emptySet(), unlimited = true)

        const val PENDING = "pending"
        const val TREND_PENDING = "trend:pending"

        fun report(key: String) = "report:$key"

        fun watch(key: String) = "watch:$key"

        fun thread(slug: String) = "thread:$slug"

        fun spot(kind: String, name: String) = "spot:$kind:$name"

        fun stream(key: String) = "stream:$key"

        fun of(candidates: Sequence<String>): NeedsYou = NeedsYou(candidates.distinct().take(MAX).toCollection(LinkedHashSet()))

        fun of(vararg candidates: String): NeedsYou = of(candidates.asSequence())
    }
}

fun needsYouNow(order: List<CommandCenterWidget>, state: CommandCenterState, widgets: LiveWidgets, now: Instant): NeedsYou =
    NeedsYou.of(order.asSequence().flatMap { candidatesOf(it, state, widgets, now) })

private fun candidatesOf(widget: CommandCenterWidget, state: CommandCenterState, widgets: LiveWidgets, now: Instant): Sequence<String> = when (widget) {
    CommandCenterWidget.Pulse -> {
        val pending = state.pulse.pending
        val change = pending.deltaHour ?: pending.deltaSinceOpen ?: 0
        if ((pending.value ?: 0) > 0 && change > 0) sequenceOf(NeedsYou.PENDING) else emptySequence()
    }
    CommandCenterWidget.ReportQueue -> ReportQueueModel.build(widgets.reports).rows.asSequence()
        .filter { row -> row.oldestAt?.let { (now - it) >= LateAge } == true }
        .map { NeedsYou.report(it.key) }
    CommandCenterWidget.WatchFeed -> state.watch.items.asSequence().filter(::isAlert).map { NeedsYou.watch(it.key) }
    CommandCenterWidget.HotThreads -> state.hotThreads.threads.asSequence().filter { it.heat == Heat.Burning || it.reports > 0 }.map { NeedsYou.thread(it.slug) }
    CommandCenterWidget.NewContent -> NewContentStream.rows(widgets.posts.items, widgets.comments.items, StreamFilter()).asSequence()
        .take(NewContentStream.SHOWN)
        .filter { it.flags.pendingReports > 0 || it.flags.deleted }
        .map { NeedsYou.stream(it.key) }
    CommandCenterWidget.HotSpots -> state.hotSpots.spots.asSequence().filter { it.hot || it.reports > 0 }.map { NeedsYou.spot(it.kind.name, it.name) }
    CommandCenterWidget.Trends ->
        if ((state.trends.of(TrendPeriod.Day, TrendMetric.PendingReports)?.delta ?: 0) > 0) sequenceOf(NeedsYou.TREND_PENDING) else emptySequence()
    CommandCenterWidget.StaffActivity, CommandCenterWidget.ActionLog -> emptySequence()
}

private fun isAlert(item: WatchFeedItem): Boolean = item.severity == WatchSeverity.Alert

private val LateAge: Duration = HejtoAgeThresholds.LateMillis.milliseconds
