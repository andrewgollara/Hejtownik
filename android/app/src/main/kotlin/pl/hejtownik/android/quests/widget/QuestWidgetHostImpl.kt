package pl.hejtownik.android.quests.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import pl.hejtownik.android.messages.PollSession
import kotlin.time.Clock

class AppWidgetQuestWidgets(
    context: Context,
    private val store: QuestWidgetStore,
    private val session: PollSession,
    private val views: QuestWidgetViews,
    private val clock: Clock = Clock.System,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) : QuestWidgetHost {
    private val appContext = context.applicationContext
    private val manager = AppWidgetManager.getInstance(appContext)
    private val component = ComponentName(appContext, QuestWidgetProvider::class.java)

    override fun placed(): Boolean = manager.getAppWidgetIds(component).isNotEmpty()

    override suspend fun refresh() = render(manager.getAppWidgetIds(component))

    suspend fun render(ids: IntArray) {
        if (ids.isEmpty()) return
        val model = QuestWidgetModel.of(store.snapshot(), user = session.loggedInUser(), now = clock.now())
        manager.updateAppWidget(ids, views.build(model))
    }

    fun renderAsync(ids: IntArray, done: () -> Unit) {
        scope.launch {
            try {
                render(ids)
            } catch (_: Exception) {
                return@launch
            } finally {
                done()
            }
        }
    }
}
