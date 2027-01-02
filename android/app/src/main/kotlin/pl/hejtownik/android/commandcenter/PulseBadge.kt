package pl.hejtownik.android.commandcenter

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

data class PulseBadgeSample(val pending: Int, val at: Instant)

class PulseBadge {
    private val mutable = MutableStateFlow<PulseBadgeSample?>(null)

    val sample: StateFlow<PulseBadgeSample?> = mutable.asStateFlow()

    fun publish(pending: Int?, at: Instant) {
        mutable.value = if (pending == null || pending < 0) null else PulseBadgeSample(pending, at)
    }

    fun clear() {
        mutable.value = null
    }

    companion object {
        val FRESH_FOR: Duration = 10.minutes

        fun countAt(sample: PulseBadgeSample?, now: Instant): Int =
            if (sample == null || now - sample.at > FRESH_FOR) 0 else sample.pending
    }
}
