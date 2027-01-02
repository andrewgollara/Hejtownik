package pl.hejtownik.core.livewatch.source

import kotlin.time.Instant

sealed interface LiveItem {
    val key: String

    val at: Instant?
}

data class LiveFlags(
    val explicitLanguage: Boolean = false,
    val nsfw: Boolean = false,
    val controversial: Boolean = false,
    val warContent: Boolean = false,
    val deleted: Boolean = false,
    val pendingReports: Int = 0,
    val automoderator: Boolean = false,
)

data class LivePost(
    val uuid: String,
    val slug: String,
    override val at: Instant,
    val author: String,
    val title: String,
    val excerpt: String,
    val community: String?,
    val tags: List<String>,
    val flags: LiveFlags,
) : LiveItem {
    override val key: String get() = "post:$uuid"

    override fun toString(): String = "LivePost(flags=$flags)"
}

data class LiveComment(
    val uuid: String,
    val postSlug: String?,
    override val at: Instant,
    val author: String,
    val postTitle: String?,
    val excerpt: String,
    val flags: LiveFlags,
) : LiveItem {
    override val key: String get() = "comment:$uuid"

    override fun toString(): String = "LiveComment(flags=$flags)"
}

data class LiveReport(
    val uuid: String,
    override val at: Instant?,
    val targetType: String?,
    val identifier: String?,
    val reason: String?,
    val fromAutomoderator: Boolean,
    val botDecision: String?,
    val botConfidence: Int?,
    val botAgreed: Boolean?,
) : LiveItem {
    override val key: String get() = "report:$uuid"

    val groupKey: String get() = "${targetType.orEmpty()}:${identifier.orEmpty()}"

    override fun toString(): String = "LiveReport(type=$targetType, bot=$fromAutomoderator)"
}

data class LiveDecision(
    val uuid: String,
    override val at: Instant?,
    val rejected: Boolean,
    val actions: List<String>,
    val reason: String?,
    val reportedAt: Instant? = null,
    val moderator: String? = null,
) : LiveItem {
    override val key: String get() = "decision:$uuid"

    fun withoutModerator(): LiveDecision = if (moderator == null) this else copy(moderator = null)

    override fun toString(): String = "LiveDecision(rejected=$rejected, actions=${actions.size})"
}

class ScanText internal constructor(val title: String, val body: String) {
    override fun toString(): String = "ScanText(length=${title.length + body.length})"
}

fun interface LiveTextScan {
    fun scan(item: LiveItem, text: ScanText)
}

object LiveClip {
    const val MAX_TITLE = 120
    const val MAX_EXCERPT = 160
    const val MAX_SCAN_CHARS = 4_000
    const val MAX_ACTIONS = 6
    const val MAX_TAGS = 8
    const val MAX_NAME = 64
    const val MAX_ID = 200
    const val MAX_REASON = 160
    const val MAX_IDENTIFIER = 200
    const val MAX_TYPE = 32
    const val MAX_ITEMS_PER_PAGE = 50

    fun id(text: String?): String? = text?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_ID }

    fun targetFits(text: String?, max: Int = MAX_ID): Boolean = text == null || text.trim().length <= max

    fun line(text: String?, max: Int): String {
        if (text.isNullOrEmpty()) return ""
        val collapsed = buildString(minOf(text.length, max + 1)) {
            var pendingSpace = false
            for (c in text) {
                if (!c.isWhitespace() && (c.isISOControl() || c.isBidiControl())) continue
                if (c.isWhitespace()) {
                    pendingSpace = isNotEmpty()
                } else {
                    if (pendingSpace) append(' ')
                    pendingSpace = false
                    append(c)
                }
                if (length > max) break
            }
        }
        return cut(collapsed, max).trimEnd()
    }

    private fun Char.isBidiControl(): Boolean = code in 0x202A..0x202E || code in 0x2066..0x2069 || code == 0x200E || code == 0x200F || code == 0x061C

    fun raw(text: String?, max: Int = MAX_SCAN_CHARS): String = if (text == null) "" else cut(text, max)

    private fun cut(text: String, max: Int): String {
        if (text.length <= max) return text
        val end = if (text[max - 1].isHighSurrogate()) max - 1 else max
        return text.substring(0, end)
    }
}
