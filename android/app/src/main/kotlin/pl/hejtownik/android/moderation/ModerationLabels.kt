package pl.hejtownik.android.moderation

import android.content.Context
import pl.hejtownik.android.R
import pl.hejtownik.core.model.Comment
import pl.hejtownik.core.model.DeletionInfo
import pl.hejtownik.core.model.ModeratorLevel
import pl.hejtownik.core.model.PendingReports
import pl.hejtownik.core.model.Post
import pl.hejtownik.designsystem.text.PolishPlural
import pl.hejtownik.designsystem.text.PolishPluralForm

interface ModerationLabels {

    fun reports(count: Int): String

    val automoderator: String

    fun inComments(count: Int): String

    fun deleted(by: String?, reason: String?): String
}

object ModerationGate {

    fun allows(level: ModeratorLevel): Boolean = level.hasAtLeast(ModeratorLevel.Moderator1)

    fun labelsFor(level: ModeratorLevel, labels: () -> ModerationLabels): ModerationLabels? = if (allows(level)) labels() else null
}

fun PendingReports?.badgeText(labels: ModerationLabels?, includeComments: Boolean): String? {
    if (labels == null || this == null) return null
    val own = pendingCount
    val inComments = if (includeComments) commentsPendingCount else 0
    if (own <= 0 && inComments <= 0) return null
    val parts = ArrayList<String>(3)
    if (own > 0) parts += labels.reports(own)
    if (inComments > 0) parts += labels.inComments(inComments)
    if (automoderator) parts += labels.automoderator
    return parts.joinToString(" · ")
}

fun DeletionInfo?.bannerText(labels: ModerationLabels?): String? = if (labels == null || this == null) null else labels.deleted(by, reason)

fun Post.moderationBadge(labels: ModerationLabels?): String? = pendingReports.badgeText(labels, includeComments = true)

fun Post.deletedBanner(labels: ModerationLabels?): String? = deletion.bannerText(labels)

fun Comment.moderationBadge(labels: ModerationLabels?): String? = pendingReports.badgeText(labels, includeComments = false)

fun Comment.deletedBanner(labels: ModerationLabels?): String? = deletion.bannerText(labels)

class ResourceModerationLabels(context: Context) : ModerationLabels {
    private val appContext = context.applicationContext

    override fun reports(count: Int): String = appContext.getString(
        when (PolishPlural.form(count)) {
            PolishPluralForm.One -> R.string.moderation_reports_one
            PolishPluralForm.Few -> R.string.moderation_reports_few
            PolishPluralForm.Many -> R.string.moderation_reports_many
        },
        count.toString(),
    )

    override val automoderator: String get() = appContext.getString(R.string.moderation_automoderator)

    override fun inComments(count: Int): String = appContext.getString(R.string.moderation_in_comments, count.toString())

    override fun deleted(by: String?, reason: String?): String = when {
        by != null && reason != null -> appContext.getString(R.string.moderation_deleted_by_reason, by, reason)
        by != null -> appContext.getString(R.string.moderation_deleted_by, by)
        reason != null -> appContext.getString(R.string.moderation_deleted_reason, reason)
        else -> appContext.getString(R.string.moderation_deleted)
    }
}
