package pl.hejtownik.android.quests.widget

import android.content.Context
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import pl.hejtownik.android.R
import pl.hejtownik.android.messages.notify.PendingIntentSpec
import pl.hejtownik.android.messages.notify.PendingIntents

class QuestWidgetViews(private val context: Context, private val pendingIntents: PendingIntents) {

    fun build(model: QuestWidgetModel): RemoteViews {
        val face = QuestWidgetFace.of(model, context.resources)
        val views = RemoteViews(context.packageName, R.layout.widget_quest)
        val primary = ContextCompat.getColor(context, if (face.dim) R.color.widget_text_dim else R.color.widget_text)
        val secondary = ContextCompat.getColor(context, if (face.dim) R.color.widget_text_dim else R.color.widget_text_secondary)

        views.setTextViewText(R.id.widget_title, face.title)
        views.setTextColor(R.id.widget_title, primary)

        views.setViewVisibility(R.id.widget_count, if (face.count == null) View.GONE else View.VISIBLE)
        views.setTextViewText(R.id.widget_count, face.count.orEmpty())
        views.setTextColor(R.id.widget_count, primary)

        val percent = face.percent
        views.setViewVisibility(R.id.widget_bar, if (percent != null && !face.dim) View.VISIBLE else View.GONE)
        views.setViewVisibility(R.id.widget_bar_dim, if (percent != null && face.dim) View.VISIBLE else View.GONE)
        if (percent != null) {
            views.setProgressBar(if (face.dim) R.id.widget_bar_dim else R.id.widget_bar, PERCENT_MAX, percent, false)
        }

        views.setViewVisibility(R.id.widget_status, if (face.status == null) View.GONE else View.VISIBLE)
        views.setTextViewText(R.id.widget_status, face.status.orEmpty())
        views.setTextColor(R.id.widget_status, secondary)

        views.setContentDescription(R.id.widget_root, face.description)
        views.setOnClickPendingIntent(R.id.widget_root, pendingIntents.create(PendingIntentSpec.openQuests()))
        return views
    }

    private companion object {
        const val PERCENT_MAX = 100
    }
}
