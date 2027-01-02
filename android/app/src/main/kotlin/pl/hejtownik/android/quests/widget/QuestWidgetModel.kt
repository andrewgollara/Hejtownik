package pl.hejtownik.android.quests.widget

import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

sealed interface QuestWidgetContent {
    data class Running(val title: String, val progress: Int, val threshold: Int, val percent: Int, val left: Duration?) : QuestWidgetContent

    data class Offer(val wait: Duration?) : QuestWidgetContent
}

sealed interface QuestWidgetModel {
    data object SignedOut : QuestWidgetModel

    data object QuestsOff : QuestWidgetModel

    data class Fresh(val content: QuestWidgetContent) : QuestWidgetModel

    data class NoData(val last: QuestWidgetContent?, val age: Duration?) : QuestWidgetModel

    companion object {
        val STALE_AFTER: Duration = 12.hours

        fun of(snapshot: QuestWidgetSnapshot?, user: String?, now: Instant): QuestWidgetModel {
            if (user == null) return SignedOut
            if (snapshot == null || snapshot.account != user) return NoData(last = null, age = null)
            if (snapshot.kind == QuestWidgetKind.Off) return QuestsOff
            val age = (now - snapshot.writtenAt).coerceAtLeast(Duration.ZERO)
            val content = contentOf(snapshot, now) ?: return NoData(last = null, age = age)
            return if (snapshot.failed || age > STALE_AFTER) NoData(content, age) else Fresh(content)
        }

        private fun contentOf(snapshot: QuestWidgetSnapshot, now: Instant): QuestWidgetContent? {
            if (snapshot.kind == QuestWidgetKind.Running && (snapshot.endsAt == null || snapshot.endsAt > now)) {
                val percent = if (snapshot.threshold <= 0) 0 else (snapshot.progress.toFloat() / snapshot.threshold * 100).toInt().coerceIn(0, 100)
                return QuestWidgetContent.Running(snapshot.title, snapshot.progress, snapshot.threshold, percent, snapshot.endsAt?.let { it - now })
            }
            if (snapshot.kind == QuestWidgetKind.Running) return null
            val wait = snapshot.offerAt?.takeIf { snapshot.kind == QuestWidgetKind.Idle && it > now }?.let { it - now }
            return QuestWidgetContent.Offer(wait)
        }
    }
}
