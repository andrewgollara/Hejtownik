package pl.hejtownik.core.livewatch

import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.time.Duration
import kotlin.time.Instant

data class DayUsage(val day: Long, val count: Int, val penaltyUntil: Instant? = null, val holdUntil: Instant? = null)

internal class RequestBudget(
    private val dayOf: (Instant) -> Long,
    burstOnOpen: Int = LiveCadence.BURST_ON_OPEN,
    restored: DayUsage? = null,
) {
    private class Spent(var at: Instant, var cost: Int)

    private val window = ArrayDeque<Spent>()
    private var burstLeft = burstOnOpen
    private var burstDeadline: Instant? = null
    private var penaltyUntil: Instant? = restored?.penaltyUntil
    private val usageState = MutableStateFlow(restored?.let { DayUsage(it.day, it.count) } ?: DayUsage(Long.MIN_VALUE, 0))

    fun usedToday(now: Instant): Int {
        val usage = usageState.value
        return if (usage.day == dayOf(now)) usage.count else 0
    }

    fun usage(now: Instant): DayUsage = DayUsage(dayOf(now), usedToday(now), penaltyUntil?.takeIf { it > now })

    fun penalize(now: Instant) {
        penaltyUntil = now + LiveCadence.penaltyFor
        burstLeft = 0
    }

    fun penalized(now: Instant): Boolean = penaltyUntil?.let { now < it } == true

    fun limit(perMinute: Int, now: Instant): Int = if (penalized(now)) maxOf(1, perMinute / 2) else perMinute

    fun earliestStart(now: Instant, cost: Int, perMinute: Int): Instant {
        if (burstOpen(now)) return now
        prune(now)
        val cap = maxOf(limit(perMinute, now), cost)
        var sum = window.sumOf { it.cost }
        if (sum + cost <= cap) return now
        for (spent in window) {
            sum -= spent.cost
            if (sum + cost <= cap) return minOf(spent.at, now) + LiveCadence.window
        }
        return now
    }

    fun record(now: Instant, cost: Int) {
        val inBurst = burstOpen(now)
        usageState.value = DayUsage(dayOf(now), usedToday(now) + cost)
        if (inBurst) {
            burstLeft = maxOf(0, burstLeft - cost)
        } else {
            prune(now)
            window.addLast(Spent(now, cost))
        }
    }

    fun reconcile(extra: Int) {
        if (extra == 0) return
        val usage = usageState.value
        usageState.value = usage.copy(count = maxOf(0, usage.count + extra))
        window.lastOrNull()?.let { it.cost = maxOf(0, it.cost + extra) }
    }

    fun shiftBack(delta: Duration) {
        window.forEach { it.at -= delta }
        penaltyUntil = penaltyUntil?.minus(delta)
        burstDeadline = burstDeadline?.minus(delta)
    }

    private fun burstOpen(now: Instant): Boolean {
        if (burstLeft <= 0) return false
        val deadline = burstDeadline ?: (now + LiveCadence.window).also {
            burstDeadline = it
            if (usedToday(now) > 0) burstLeft = 0
        }
        if (now >= deadline) burstLeft = 0
        return burstLeft > 0
    }

    private fun prune(now: Instant) {
        while (window.isNotEmpty() && window.first().at + LiveCadence.window <= now) window.removeFirst()
    }
}

internal fun Duration.coerceAtLeastZero(): Duration = if (this < Duration.ZERO) Duration.ZERO else this
