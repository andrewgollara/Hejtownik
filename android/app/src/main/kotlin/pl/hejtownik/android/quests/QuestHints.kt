package pl.hejtownik.android.quests

import pl.hejtownik.core.model.UserQuest
import pl.hejtownik.core.repo.QuestPlan
import kotlin.time.Duration
import kotlin.time.Instant

object QuestHints {
    fun isGiveQuest(quest: UserQuest): Boolean {
        val text = (quest.name + " " + quest.description).lowercase()
        val gives = "rozdaj" in text || "zapiorunuj" in text
        return gives && "komentarz" !in text
    }
}

data class QuestSpan(val hours: Int, val minutes: Int) {
    val lessThanAMinute: Boolean get() = hours == 0 && minutes == 0

    companion object {
        fun of(duration: Duration): QuestSpan {
            val totalMinutes = ((duration.inWholeSeconds + 59) / 60).coerceAtLeast(0)
            return QuestSpan((totalMinutes / 60).toInt(), (totalMinutes % 60).toInt())
        }

        fun left(quest: UserQuest, now: Instant): QuestSpan? = QuestPlan.timeLeft(quest, now)?.let(::of)
    }
}
