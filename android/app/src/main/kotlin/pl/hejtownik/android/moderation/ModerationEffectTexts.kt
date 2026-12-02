package pl.hejtownik.android.moderation

import android.content.Context
import pl.hejtownik.android.R
import pl.hejtownik.core.moderation.BanDuration
import pl.hejtownik.core.moderation.DecisionTarget
import pl.hejtownik.core.moderation.Effect
import pl.hejtownik.core.moderation.FailureOutcome
import pl.hejtownik.core.moderation.ModerationAction

interface ModerationEffectTexts {

    fun describe(effect: Effect): String

    fun failure(outcome: FailureOutcome): String
}

class ResourceModerationEffectTexts(context: Context) : ModerationEffectTexts {
    private val c = context.applicationContext

    private fun duration(d: BanDuration): String = c.getString(
        when (d) {
            BanDuration.Hour1 -> R.string.moderation_ban_1h
            BanDuration.Hours12 -> R.string.moderation_ban_12h
            BanDuration.Hours24 -> R.string.moderation_ban_24h
            BanDuration.Days7 -> R.string.moderation_ban_7d
            BanDuration.Days30 -> R.string.moderation_ban_30d
        },
    )

    override fun describe(effect: Effect): String = when (effect) {
        is Effect.DeletesContent -> c.getString(if (effect.target == DecisionTarget.Comment) R.string.moderation_effect_delete_comment else R.string.moderation_effect_delete_post)
        is Effect.BansUser -> c.getString(R.string.moderation_effect_ban, effect.username, duration(effect.duration))
        is Effect.ClearsProfile -> c.getString(R.string.moderation_effect_profile_cleared, effect.username)
        is Effect.LocksAccount -> c.getString(R.string.moderation_effect_account_locked, effect.username)
        is Effect.WarnsUser -> c.getString(R.string.moderation_effect_warn, effect.username)
        is Effect.ObservesAccount -> c.getString(R.string.moderation_effect_observe, effect.username)
        is Effect.RestoresPost -> c.getString(R.string.moderation_effect_restore)
        is Effect.ChangesPost -> c.getString(
            when (effect.what) {
                ModerationAction.TagsFixed -> R.string.moderation_effect_tags
                ModerationAction.Flagged -> R.string.moderation_effect_flag
                ModerationAction.CommunityChanged -> R.string.moderation_effect_community
                else -> R.string.moderation_effect_note
            },
        )
        is Effect.ResolvesReports -> c.getString(if (effect.resolved) R.string.moderation_effect_resolves else R.string.moderation_effect_rejects, effect.count.toString())
    }

    override fun failure(outcome: FailureOutcome): String = c.getString(
        when (outcome) {
            FailureOutcome.Unavailable -> R.string.moderation_failure_unavailable
            FailureOutcome.NotAllowed, FailureOutcome.Forbidden -> R.string.moderation_failure_forbidden
            FailureOutcome.Locked -> R.string.moderation_failure_locked
            FailureOutcome.NotFound -> R.string.moderation_failure_not_found
            FailureOutcome.Rejected -> R.string.moderation_failure_rejected
            FailureOutcome.Other -> R.string.moderation_failure_other
        },
    )
}

object ModerationFeatures {
    val writesEnabled: Boolean get() = pl.hejtownik.android.BuildConfig.MODERATOR_WRITES
}
