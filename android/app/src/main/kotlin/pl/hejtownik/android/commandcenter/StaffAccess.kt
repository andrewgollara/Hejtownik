package pl.hejtownik.android.commandcenter

import androidx.compose.runtime.Immutable
import pl.hejtownik.core.livewatch.hot.StaffActivityRules
import pl.hejtownik.core.model.ModeratorLevel

@Immutable
data class StaffAccess(val level: ModeratorLevel, val breakdownOptIn: Boolean) {
    val breakdownAllowed: Boolean get() = level.hasAtLeast(StaffActivityRules.BREAKDOWN_MIN_LEVEL) && breakdownOptIn

    companion object {
        val Aggregates = StaffAccess(ModeratorLevel.Moderator1, breakdownOptIn = false)
    }
}
