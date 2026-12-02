package pl.hejtownik.android.feed

import android.content.Context
import pl.hejtownik.android.R
import pl.hejtownik.android.moderation.ModerationGate
import pl.hejtownik.android.moderation.ModerationLabels
import pl.hejtownik.android.moderation.ResourceModerationLabels
import pl.hejtownik.core.model.ModeratorLevel

enum class MaskReason { Nsfw, War, Controversial, Hidden }

interface FeedStrings : RelativeTimeStrings {
    fun maskReason(reason: MaskReason): String

    fun withCurrency(amount: String): String

    val moderation: ModerationLabels? get() = null
}

class ResourceFeedStrings(context: Context, private val moderatorLevel: () -> ModeratorLevel = { ModeratorLevel.User }) : FeedStrings {
    private val appContext = context.applicationContext
    private val moderationLabels by lazy { ResourceModerationLabels(appContext) }

    override val moderation: ModerationLabels? get() = ModerationGate.labelsFor(moderatorLevel()) { moderationLabels }

    override val justNow: String get() = appContext.getString(R.string.feed_time_just_now)
    override fun minutesAgo(minutes: Int): String = appContext.getString(R.string.feed_time_minutes, minutes.toString())
    override fun hoursAgo(hours: Int): String = appContext.getString(R.string.feed_time_hours, hours.toString())
    override val yesterday: String get() = appContext.getString(R.string.feed_time_yesterday)
    override fun daysAgo(days: Int): String = appContext.getString(R.string.feed_time_days, days.toString())

    override fun maskReason(reason: MaskReason): String = appContext.getString(
        when (reason) {
            MaskReason.Nsfw -> R.string.feed_mask_nsfw
            MaskReason.War -> R.string.feed_mask_war
            MaskReason.Controversial -> R.string.feed_mask_controversial
            MaskReason.Hidden -> R.string.feed_mask_hidden
        },
    )

    override fun withCurrency(amount: String): String = appContext.getString(R.string.feed_currency, amount)
}
