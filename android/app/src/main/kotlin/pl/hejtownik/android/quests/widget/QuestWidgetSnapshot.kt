package pl.hejtownik.android.quests.widget

import pl.hejtownik.core.model.UserQuest
import pl.hejtownik.core.repo.QuestOffer
import pl.hejtownik.core.repo.QuestPlan
import pl.hejtownik.core.repo.QuestServerText
import kotlin.time.Instant

enum class QuestWidgetKind { Running, Idle, Off }

data class QuestWidgetSnapshot(
    val kind: QuestWidgetKind,
    val account: String,
    val title: String = "",
    val progress: Int = 0,
    val threshold: Int = 0,
    val endsAt: Instant? = null,
    val offerAt: Instant? = null,
    val writtenAt: Instant,
    val failed: Boolean = false,
) {
    companion object {
        const val MAX_TITLE = 60
        const val MAX_ACCOUNT = 64
        private const val ELLIPSIS = "…"

        fun of(items: List<UserQuest>, account: String, questsOff: Boolean, now: Instant): QuestWidgetSnapshot {
            if (questsOff) return QuestWidgetSnapshot(QuestWidgetKind.Off, account, writtenAt = now)
            val current = QuestPlan.current(items, now)
            if (current != null) {
                return QuestWidgetSnapshot(
                    kind = QuestWidgetKind.Running,
                    account = account,
                    title = cleanTitle(current.name),
                    progress = current.progress.coerceAtLeast(0),
                    threshold = current.threshold.coerceAtLeast(0),
                    endsAt = current.expiredAt,
                    writtenAt = now,
                )
            }
            val offerAt = (QuestPlan.offer(items, now) as? QuestOffer.At)?.at
            return QuestWidgetSnapshot(QuestWidgetKind.Idle, account, offerAt = offerAt, writtenAt = now)
        }

        fun cleanTitle(raw: String): String {
            val text = QuestServerText.clean(raw) ?: return ""
            if (text.length <= MAX_TITLE) return text
            val head = text.take(MAX_TITLE - 1).let { if (it.lastOrNull()?.isHighSurrogate() == true) it.dropLast(1) else it }
            return head.trimEnd() + ELLIPSIS
        }
    }
}
