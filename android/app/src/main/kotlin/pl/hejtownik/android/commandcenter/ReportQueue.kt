package pl.hejtownik.android.commandcenter

import androidx.compose.runtime.Immutable
import pl.hejtownik.core.livewatch.source.LiveReport
import pl.hejtownik.core.livewatch.source.ReportsState
import kotlin.time.Instant

enum class BotStance {
    Agrees,

    Disagrees,

    Split,
}

@Immutable
data class BotSuggestion(val stance: BotStance, val confidencePercent: Int?)

@Immutable
data class ReportQueueRow(
    val key: String,
    val type: String?,
    val identifier: String?,
    val reportCount: Int,
    val reasons: List<Pair<String?, Int>>,
    val oldestAt: Instant?,
    val bot: BotSuggestion?,
    val automoderator: Boolean,
) {
    override fun toString(): String = "ReportQueueRow(type=$type, reports=$reportCount)"
}

@Immutable
data class ReportQueueView(val total: Int?, val rows: List<ReportQueueRow>, val moreGroups: Int)

object ReportQueueModel {
    const val TOP = 5

    fun build(state: ReportsState): ReportQueueView {
        val groups = groups(state.items)
        return ReportQueueView(total = state.total, rows = groups.take(TOP), moreGroups = (groups.size - TOP).coerceAtLeast(0))
    }

    internal fun groups(reports: List<LiveReport>): List<ReportQueueRow> =
        reports.groupBy { it.groupKey }.map { (key, members) -> row(key, members) }

    private fun row(key: String, members: List<LiveReport>): ReportQueueRow {
        val reasons = members.groupingBy { it.reason }.eachCount().entries.sortedByDescending { it.value }.map { it.key to it.value }
        val leading = reasons.firstOrNull()?.first
        return ReportQueueRow(
            key = key,
            type = members.first().targetType,
            identifier = members.first().identifier,
            reportCount = members.size,
            reasons = reasons,
            oldestAt = members.mapNotNull { it.at }.minOrNull(),
            bot = botFor(members.filter { it.reason == leading }),
            automoderator = members.any { it.fromAutomoderator },
        )
    }

    private fun botFor(leadingReports: List<LiveReport>): BotSuggestion? {
        val said = leadingReports.filter { it.botDecision != null }
        if (said.isEmpty()) return null
        val rejects = said.count { it.botDecision.equals("rejected", ignoreCase = true) }
        val stance = when (rejects) {
            0 -> BotStance.Agrees
            said.size -> BotStance.Disagrees
            else -> BotStance.Split
        }
        return BotSuggestion(stance, said.mapNotNull { it.botConfidence }.maxOrNull())
    }
}
