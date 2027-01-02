package pl.hejtownik.android.quests.widget

import android.content.res.Resources
import pl.hejtownik.android.R
import pl.hejtownik.android.quests.QuestSpan
import kotlin.time.Duration

data class QuestWidgetFace(
    val title: String,
    val count: String?,
    val percent: Int?,
    val status: String?,
    val dim: Boolean,
    val description: String,
) {
    companion object {
        private const val HOURS_PER_DAY = 24

        fun of(model: QuestWidgetModel, resources: Resources): QuestWidgetFace = when (model) {
            QuestWidgetModel.SignedOut -> plain(resources, R.string.widget_signed_out_title, R.string.widget_signed_out_status, dim = false)
            QuestWidgetModel.QuestsOff -> plain(resources, R.string.widget_off_title, R.string.widget_off_status, dim = false)
            is QuestWidgetModel.Fresh -> ofContent(model.content, resources, dim = false, ageStatus = null)
            is QuestWidgetModel.NoData -> {
                val last = model.last
                if (last == null) {
                    plain(resources, R.string.widget_no_data_title, R.string.widget_no_data_status, dim = true)
                } else {
                    val status = model.age?.let { resources.getString(R.string.widget_no_data_aged, age(it, resources)) } ?: resources.getString(R.string.widget_no_data_title)
                    ofContent(last, resources, dim = true, ageStatus = status)
                }
            }
        }

        private fun plain(resources: Resources, title: Int, status: Int, dim: Boolean): QuestWidgetFace {
            val titleText = resources.getString(title)
            val statusText = resources.getString(status)
            return QuestWidgetFace(titleText, null, null, statusText, dim, "$titleText. $statusText")
        }

        private fun ofContent(content: QuestWidgetContent, resources: Resources, dim: Boolean, ageStatus: String?): QuestWidgetFace = when (content) {
            is QuestWidgetContent.Running -> {
                val title = content.title.ifEmpty { resources.getString(R.string.widget_unnamed) }
                val count = resources.getString(R.string.quests_progress_value, content.progress.toString(), content.threshold.toString())
                val status = ageStatus ?: content.left?.let { left(it, resources) }
                val progress = resources.getString(R.string.quests_progress_description, content.progress.toString(), content.threshold.toString())
                QuestWidgetFace(title, count, content.percent, status, dim, listOfNotNull(title, progress, status).joinToString(". "))
            }
            is QuestWidgetContent.Offer -> {
                val wait = content.wait
                val title = resources.getString(if (wait == null) R.string.widget_offer_ready else R.string.widget_offer_wait_title)
                val status = ageStatus ?: if (wait == null) resources.getString(R.string.widget_offer_ready_status) else inSpan(wait, resources)
                QuestWidgetFace(title, null, null, status, dim, "$title. $status")
            }
        }

        private fun span(duration: Duration, resources: Resources): String? {
            val span = QuestSpan.of(duration)
            return when {
                span.lessThanAMinute -> null
                span.hours >= HOURS_PER_DAY -> resources.getString(R.string.widget_span_d, span.hours / HOURS_PER_DAY)
                span.hours == 0 -> resources.getString(R.string.widget_span_m, span.minutes)
                span.minutes == 0 -> resources.getString(R.string.widget_span_h, span.hours)
                else -> resources.getString(R.string.widget_span_hm, span.hours, span.minutes)
            }
        }

        private fun left(duration: Duration, resources: Resources): String =
            span(duration, resources)?.let { resources.getString(R.string.widget_left, it) } ?: resources.getString(R.string.widget_left_lt)

        private fun inSpan(duration: Duration, resources: Resources): String =
            span(duration, resources)?.let { resources.getString(R.string.widget_offer_in, it) } ?: resources.getString(R.string.widget_offer_in_lt)

        private fun age(duration: Duration, resources: Resources): String =
            span(duration, resources)?.let { resources.getString(R.string.widget_age, it) } ?: resources.getString(R.string.widget_age_lt)
    }
}
