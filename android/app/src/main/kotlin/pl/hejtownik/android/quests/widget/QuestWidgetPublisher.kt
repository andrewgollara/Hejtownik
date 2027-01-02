package pl.hejtownik.android.quests.widget

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import pl.hejtownik.core.model.UserQuest
import kotlin.time.Clock

interface QuestWidgetPublisher {
    fun published(items: List<UserQuest>, questsOff: Boolean)

    companion object {
        val None: QuestWidgetPublisher = object : QuestWidgetPublisher {
            override fun published(items: List<UserQuest>, questsOff: Boolean) = Unit
        }
    }
}

class StoringQuestWidgetPublisher(
    private val store: QuestWidgetStore,
    private val host: QuestWidgetHost,
    private val scope: CoroutineScope,
    private val account: () -> String?,
    private val clock: Clock = Clock.System,
) : QuestWidgetPublisher {

    override fun published(items: List<UserQuest>, questsOff: Boolean) {
        if (!host.placed()) return
        val user = account() ?: return
        val snapshot = QuestWidgetSnapshot.of(items, user, questsOff, clock.now())
        scope.launch {
            if (account() != user) return@launch
            store.writeSnapshot(snapshot)
            host.refresh()
        }
    }
}
