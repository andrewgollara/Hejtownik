package pl.hejtownik.core.livewatch.hot

import pl.hejtownik.core.livewatch.source.HejtoLiveFetcher
import pl.hejtownik.core.livewatch.source.LiveDecision
import pl.hejtownik.core.model.ModeratorLevel
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

object StaffActivityRules {
    val WINDOW: Duration = 24.hours

    val BIN: Duration = 2.hours
    const val BINS: Int = 12

    const val MIN_WAITS: Int = 3

    const val TOP_MODERATORS: Int = 8

    val BREAKDOWN_MIN_LEVEL: ModeratorLevel = ModeratorLevel.Admin

    const val PAGE: Int = HejtoLiveFetcher.DECISIONS_LIMIT
}

enum class StaffAction { Delete, Ban, Warn, Note, Other }

data class StaffSummary(
    val count: Int,
    val atLeast: Boolean,
    val resolved: Int,
    val rejected: Int,
    val medianWait: Duration?,
    val actions: List<Pair<StaffAction, Int>>,
    val series: List<Float?>,
)

class ModeratorCount internal constructor(val name: String, val count: Int) {
    override fun toString(): String = "ModeratorCount(count=$count)"
}

data class StaffActivityView(val summary: StaffSummary, val breakdown: List<ModeratorCount>?)

object StaffActivity {
    fun view(decisions: List<LiveDecision>, now: Instant, level: ModeratorLevel, optIn: Boolean): StaffActivityView {
        val inWindow = inWindow(decisions, now)
        val allowed = level.hasAtLeast(StaffActivityRules.BREAKDOWN_MIN_LEVEL) && optIn
        return StaffActivityView(summary(decisions, inWindow, now), if (allowed) breakdown(inWindow) else null)
    }

    private fun inWindow(decisions: List<LiveDecision>, now: Instant): List<LiveDecision> {
        val start = now - StaffActivityRules.WINDOW
        return decisions.filter { d -> d.at?.let { it > start && it <= now + Slack } == true }
    }

    private fun summary(all: List<LiveDecision>, inWindow: List<LiveDecision>, now: Instant): StaffSummary {
        val start = now - StaffActivityRules.WINDOW
        val capped = listOf(false, true).any { rejected ->
            val held = all.filter { it.rejected == rejected && it.at != null }
            held.size >= StaffActivityRules.PAGE && held.minOf { it.at!! } > start
        }
        val waits = inWindow.mapNotNull { d ->
            val filed = d.reportedAt ?: return@mapNotNull null
            (d.at!! - filed).takeIf { it >= Duration.ZERO }
        }.sorted()
        val kinds = StaffAction.entries.map { kind -> kind to inWindow.count { kind in kindsOf(it) } }.filter { it.second > 0 }.sortedByDescending { it.second }
        return StaffSummary(
            count = inWindow.size,
            atLeast = capped,
            resolved = inWindow.count { !it.rejected },
            rejected = inWindow.count { it.rejected },
            medianWait = if (waits.size >= StaffActivityRules.MIN_WAITS) median(waits) else null,
            actions = kinds,
            series = series(all, inWindow, now),
        )
    }

    private fun series(all: List<LiveDecision>, inWindow: List<LiveDecision>, now: Instant): List<Float?> {
        val bin = StaffActivityRules.BIN
        val oldest = all.mapNotNull { it.at }.minOrNull()
        val capped = listOf(false, true).any { rejected ->
            val held = all.filter { it.rejected == rejected && it.at != null }
            held.size >= StaffActivityRules.PAGE
        }
        return List(StaffActivityRules.BINS) { index ->
            val to = now - bin * (StaffActivityRules.BINS - 1 - index)
            val from = to - bin
            val reaches = !capped || (oldest != null && oldest <= from)
            if (!reaches) null else inWindow.count { it.at!! > from && it.at!! <= to }.toFloat()
        }
    }

    private fun median(sorted: List<Duration>): Duration {
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[middle] else (sorted[middle - 1] + sorted[middle]) / 2
    }

    fun kindsOf(decision: LiveDecision): Set<StaffAction> = decision.actions.mapTo(LinkedHashSet()) { action ->
        val wire = action.lowercase()
        when {
            "delet" in wire -> StaffAction.Delete
            "ban" in wire || "lock" in wire -> StaffAction.Ban
            "warn" in wire -> StaffAction.Warn
            "note" in wire -> StaffAction.Note
            else -> StaffAction.Other
        }
    }

    private fun breakdown(inWindow: List<LiveDecision>): List<ModeratorCount> =
        inWindow.mapNotNull { it.moderator?.takeIf { name -> name.isNotBlank() } }
            .groupingBy { it.lowercase() }.eachCount().entries
            .map { (key, count) ->
                ModeratorCount(inWindow.first { it.moderator?.lowercase() == key }.moderator!!, count)
            }
            .sortedWith(compareByDescending<ModeratorCount> { it.count }.thenBy { it.name.lowercase() })
            .take(StaffActivityRules.TOP_MODERATORS)

    private val Slack = 5.minutes
}
