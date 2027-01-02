package pl.hejtownik.android.ui.commandcenter

import androidx.compose.runtime.Immutable

@Immutable
data class ModerateRequest(
    val isComment: Boolean,
    val id: String,
    val postSlug: String,
    val author: String,
    val deleted: Boolean,
) {
    override fun toString(): String = "ModerateRequest(comment=$isComment, deleted=$deleted)"
}

@Immutable
class CommandCenterLinks(
    val openReportGroup: (type: String, identifier: String) -> Unit = { _, _ -> },
    val openAllReports: () -> Unit = {},
    val openPost: (slug: String) -> Unit = {},
    val openComment: (slug: String, commentUuid: String) -> Unit = { _, _ -> },
    val openCommunity: (slug: String) -> Unit = {},
    val openTag: (name: String) -> Unit = {},
    val openProfile: ((username: String) -> Unit)? = null,
    val canModerate: (ModerateRequest) -> Boolean = { false },
    val moderate: (ModerateRequest) -> Unit = {},
) {
    companion object {
        val None = CommandCenterLinks()
    }
}
