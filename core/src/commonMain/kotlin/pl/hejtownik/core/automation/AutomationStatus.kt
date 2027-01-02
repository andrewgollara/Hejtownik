package pl.hejtownik.core.automation

import kotlin.time.Duration
import kotlin.time.Instant

data class StatusLine(
    val note: NoteCode? = null,
    val task: QuestTask? = null,
    val stop: StopReason? = null,
    val until: Instant? = null,
    val nextIn: Duration? = null,
)

object AutomationStatus {
    fun line(state: AutomationState, enabled: Boolean, now: Instant): StatusLine? {
        if (!enabled) {
            val reason = state.lastStop?.reason ?: return null
            return if (reason == StopReason.Manual) null else StatusLine(stop = reason)
        }
        val note = state.note ?: return StatusLine(NoteCode.Starting)
        val next = state.nextActionAt?.takeIf { it > now }?.let { it - now }
        val showsNext = note.code == NoteCode.Working || note.code == NoteCode.Probing || note.code == NoteCode.DryRun
        return StatusLine(note = note.code, task = note.task, until = note.until?.takeIf { it > now }, nextIn = if (showsNext) next else null)
    }
}
