package pl.hejtownik.android.commandcenter

import androidx.compose.runtime.Immutable
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

@Immutable
data class PanelMarks(val seen: Set<String> = emptySet(), val handled: Set<String> = emptySet(), val tracking: Boolean = true) {
    fun withSeen(keys: Collection<String>): PanelMarks = if (keys.all { it in seen }) this else copy(seen = (seen + keys).bounded())

    fun withHandled(key: String): PanelMarks = if (key in handled) this else copy(handled = (handled + key).bounded())

    fun isSeen(key: String): Boolean = !tracking || key in seen

    fun isHandled(key: String?): Boolean = key != null && key in handled

    override fun toString(): String = "PanelMarks(seen=${seen.size}, handled=${handled.size})"

    companion object {
        val SEEN_AFTER: Duration = 2.seconds

        const val CAPACITY = 1_000

        val None = PanelMarks()

        val Untracked = PanelMarks(tracking = false)

        private fun Set<String>.bounded(): Set<String> = if (size <= CAPACITY) this else toList().takeLast(CAPACITY).toCollection(LinkedHashSet())
    }
}

class PanelMarkActions(
    val onSeen: (Collection<String>) -> Unit = {},
)

fun handledKeyOf(isComment: Boolean, id: String): String = (if (isComment) "comment:" else "post:") + id

fun handledKeyOfReport(type: String?, identifier: String?): String? = when {
    identifier.isNullOrEmpty() -> null
    type == "post" -> handledKeyOf(false, identifier)
    type == "post_comment" -> handledKeyOf(true, identifier)
    else -> null
}
