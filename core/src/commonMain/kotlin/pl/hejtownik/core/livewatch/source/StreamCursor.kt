package pl.hejtownik.core.livewatch.source

import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

internal class StreamCursor(private val clock: Clock, private val capacity: Int = RING_CAPACITY) {
    private val ring = LinkedHashSet<String>()
    private var newest: Instant? = null
    private var primed = false

    val isPrimed: Boolean get() = primed

    var lastTotal: Int? = null

    fun begin(): Tick = Tick(clock.now())

    fun reset() {
        ring.clear()
        newest = null
        primed = false
        lastTotal = null
    }

    enum class Verdict { New, Seen, Older }

    inner class Tick internal constructor(private val now: Instant) {
        private val offered = LinkedHashSet<String>()
        private var offeredNewest: Instant? = null
        private val reference: Instant? = newest?.let { minOf(it, now) }
        val baseline: Boolean = !primed

        fun offer(key: String, at: Instant?): Verdict {
            if (key in ring || key in offered) return Verdict.Seen
            offered += key
            val time = at?.let { minOf(it, now + FUTURE_SLACK) }
            if (time != null && (offeredNewest == null || time > offeredNewest!!)) offeredNewest = time
            if (!baseline && time != null && reference != null && time < reference - LATE_SLACK) return Verdict.Older
            return Verdict.New
        }

        fun commit() {
            offered.forEach { key ->
                ring.remove(key)
                ring.add(key)
            }
            while (ring.size > capacity) ring.remove(ring.first())
            offeredNewest?.let { latest -> if (newest.let { it == null || latest > it }) newest = latest }
            primed = true
        }
    }

    companion object {
        const val RING_CAPACITY = 600
        val FUTURE_SLACK = 5.minutes
        val LATE_SLACK = 2.minutes
    }
}

internal fun Instant.clampedTo(now: Instant): Instant = minOf(this, now + StreamCursor.FUTURE_SLACK)
