package pl.hejtownik.android.ui.commandcenter.demo

import pl.hejtownik.android.R
import pl.hejtownik.android.ui.commandcenter.ActionLogRowUi
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

internal fun demoActionLogRows(now: Instant): List<ActionLogRowUi> {
    fun row(ago: Duration, action: Int, target: Int, code: String) = ActionLogRowUi((now - ago).toEpochMilliseconds(), action, target, code)
    return listOf(
        row(12.minutes, R.string.action_log_action_deleted, R.string.action_log_target_comment, "3fa9c1d2"),
        row(1.hours + 5.minutes, R.string.action_log_action_warning, R.string.action_log_target_user, "b71e04aa"),
        row(3.hours, R.string.action_log_action_flagged, R.string.action_log_target_post, "90c2d7e1"),
        row(1.days + 2.hours, R.string.action_log_action_ban, R.string.action_log_target_user, "5d1b88f3"),
        row(1.days + 2.hours, R.string.action_log_action_deleted, R.string.action_log_target_post, "e2a64b09"),
        row(3.days, R.string.action_log_action_restored, R.string.action_log_target_post, "c40a6e17"),
        row(9.days, R.string.action_log_action_rejected, R.string.action_log_target_comment, "3fa9c1d2"),
        row(24.days, R.string.action_log_action_community_changed, R.string.action_log_target_post, "12ab34cd"),
    )
}
