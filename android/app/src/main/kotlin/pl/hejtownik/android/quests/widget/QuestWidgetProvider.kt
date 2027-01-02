package pl.hejtownik.android.quests.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import org.koin.core.component.KoinComponent
import org.koin.core.component.get

class QuestWidgetProvider : AppWidgetProvider(), KoinComponent {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pending = goAsync()
        get<AppWidgetQuestWidgets>().renderAsync(appWidgetIds) { pending.finish() }
    }

    override fun onEnabled(context: Context) {
        get<QuestWidgetCoordinator>().firstWidgetPlaced()
    }

    override fun onDisabled(context: Context) {
        get<QuestWidgetCoordinator>().lastWidgetRemoved()
    }
}
