package pl.hejtownik.core.model

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.nullable
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Instant

enum class ReportedType(val wire: String) {
    Post("post"),
    Comment("post_comment"),
    User("user"),
    Tag("tag"),
    Community("community"),
    ;

    companion object {
        fun fromWire(wire: String?): ReportedType? = entries.firstOrNull { it.wire == wire }
    }
}

enum class ReportStatus(val wire: String) {
    Pending("pending"),
    Resolved("resolved"),
    Rejected("rejected"),
    ;

    companion object {
        fun fromWire(wire: String?): ReportStatus? = entries.firstOrNull { it.wire == wire }
    }
}

enum class ReportSource(val wire: String) {
    User("user"),
    Automoderator("automoderator"),
    ;

    companion object {
        fun fromWire(wire: String?): ReportSource? = entries.firstOrNull { it.wire == wire }
    }
}

val MODERATION_REPORT_REASONS: List<String> = listOf(
    "inappropriate-content",
    "harassment-and-aggression",
    "false-information",
    "privacy-violation",
    "spam-flood",
    "wrong-tags",
    "duplicate",
    "other",
)

@Serializable
data class Report(
    val uuid: String,
    @Serializable(with = LenientText::class) val reason: String? = null,
    @Serializable(with = LenientText::class) val other: String? = null,
    @Serializable(with = LenientUserSummary::class) val author: UserSummary? = null,
    @Serializable(with = LenientText::class) val type: String? = null,
    @Serializable(with = LenientText::class) val identifier: String? = null,
    @Serializable(with = LenientText::class) val status: String? = null,
    @Serializable(with = LenientIsoInstantSerializer::class) @SerialName("decided_at") val decidedAt: Instant? = null,
    @Serializable(with = SkippingListSerializer::class) val actions: List<ReportAction> = emptyList(),
    @Serializable(with = LenientText::class) val source: String? = null,
    @Serializable(with = LenientText::class) val precedent: String? = null,
    @Serializable(with = LenientReportSuggestion::class) val suggestion: ReportSuggestion? = null,
    @Serializable(with = LenientReportedContent::class) val resource: ReportedContent? = null,
    @Serializable(with = LenientReportedContent::class) val snapshot: ReportedContent? = null,
    @Serializable(with = LenientIsoInstantSerializer::class) @SerialName("created_at") val createdAt: Instant? = null,
) {
    val reportedType: ReportedType? get() = ReportedType.fromWire(type)
    val reportStatus: ReportStatus? get() = ReportStatus.fromWire(status)
    val reportSource: ReportSource? get() = ReportSource.fromWire(source)

    val reported: ReportedContent? get() = resource ?: snapshot

    val groupKey: String get() = "${type.orEmpty()}:${identifier.orEmpty()}"

    override fun toString(): String = "Report(status=$status, type=$type, hasContent=${reported != null})"
}

@Serializable
data class ReportAction(
    @Serializable(with = LenientUserSummary::class) val author: UserSummary? = null,
    @Serializable(with = LenientText::class) val type: String? = null,
    @Serializable(with = LenientText::class) val comment: String? = null,
    @Serializable(with = SkippingListSerializer::class) val actions: List<String> = emptyList(),
    @Serializable(with = LenientText::class) @SerialName("reason_code") val reasonCode: String? = null,
    @Serializable(with = LenientText::class) val uuid: String? = null,
    @Serializable(with = LenientIsoInstantSerializer::class) @SerialName("created_at") val createdAt: Instant? = null,
) {
    override fun toString(): String = "ReportAction(type=$type, actions=${actions.size})"
}

@Serializable
data class ReportSuggestion(
    @Serializable(with = LenientText::class) val status: String? = null,
    @Serializable(with = LenientText::class) val decision: String? = null,
    @Serializable(with = SkippingListSerializer::class) val actions: List<String> = emptyList(),
    @Serializable(with = LenientText::class) @SerialName("reason_code") val reasonCode: String? = null,
    @SerialName("consider_ban") val considerBan: Boolean = false,
    @Serializable(with = LenientCount::class) val confidence: Int? = null,
    @Serializable(with = LenientText::class) val justification: String? = null,
    val agreed: Boolean? = null,
) {

    val confidencePercent: Int? get() = confidence?.coerceIn(0, 100)

    val isUsable: Boolean get() = !status.equals("failed", ignoreCase = true) && decision != null

    override fun toString(): String = "ReportSuggestion(decision=$decision, confidence=$confidence)"
}

internal object LenientReportSuggestion : OptionalBlock<ReportSuggestion>(ReportSuggestion.serializer())

data class ReportedContent(
    val excerpt: String? = null,
    val authorName: String? = null,
    val slug: String? = null,
    val postSlug: String? = null,
    val commentUuid: String? = null,
    val username: String? = null,
) {
    override fun toString(): String = "ReportedContent(hasExcerpt=${excerpt != null})"

    companion object {
        private val TEXT_KEYS = listOf("content_plain", "excerpt", "title", "content", "description", "text")

        fun fromJson(element: JsonElement): ReportedContent? {
            val obj = element as? JsonObject ?: return null
            if (obj.isEmpty()) return null
            val excerpt = TEXT_KEYS.firstNotNullOfOrNull { obj.string(it) }
            val author = (obj["author"] as? JsonObject)?.string("username") ?: obj.string("author")
            val postSlug = obj.string("post_slug") ?: (obj["post"] as? JsonObject)?.string("slug")
            val uuid = obj.string("uuid")
            val slug = obj.string("slug")
            val username = if (author == null) obj.string("username") else null
            val content = ReportedContent(
                excerpt = excerpt,
                authorName = author,
                slug = slug,
                postSlug = postSlug,
                commentUuid = if (slug == null && postSlug != null) uuid else null,
                username = username,
            )
            return content.takeIf { it != ReportedContent() }
        }

        private fun JsonObject.string(key: String): String? =
            (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()?.takeIf { it.isNotEmpty() }
    }
}

@OptIn(ExperimentalSerializationApi::class)
internal object LenientReportedContent : KSerializer<ReportedContent?> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("pl.hejtownik.core.model.LenientReportedContent", PrimitiveKind.STRING).nullable

    override fun deserialize(decoder: Decoder): ReportedContent? {
        if (decoder !is JsonDecoder) return null
        return when (val element = decoder.decodeJsonElement()) {
            is JsonNull, is JsonArray, is JsonPrimitive -> null
            is JsonObject -> ReportedContent.fromJson(element)
        }
    }

    override fun serialize(encoder: Encoder, value: ReportedContent?) = encoder.encodeNull()
}

data class ReportGroup(
    val key: String,
    val type: String?,
    val identifier: String?,
    val reports: List<Report>,
) {

    val reasonCounts: List<Pair<String, Int>>
        get() = reports.groupingBy { it.reason ?: "other" }.eachCount().entries
            .sortedByDescending { it.value }.map { it.key to it.value }

    val content: ReportedContent? get() = reports.firstNotNullOfOrNull { it.reported }

    val hasAutomoderator: Boolean get() = reports.any { it.reportSource == ReportSource.Automoderator }

    override fun toString(): String = "ReportGroup(type=$type, reports=${reports.size})"
}

fun List<Report>.groupedByContent(): List<ReportGroup> =
    groupBy { it.groupKey }.map { (key, reports) -> ReportGroup(key, reports.first().type, reports.first().identifier, reports) }
