package pl.hejtownik.core.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlin.time.Instant

@Serializable(with = QuestStatusSerializer::class)
enum class QuestStatus(val wire: String) {
    Active("active"),
    Completed("completed"),
    Expired("expired"),
    Unknown("unknown"),
    ;

    companion object {
        fun fromWire(value: String?): QuestStatus = entries.firstOrNull { it != Unknown && it.wire.equals(value?.trim(), ignoreCase = true) } ?: Unknown
    }
}

internal object QuestStatusSerializer : WireEnumSerializer<QuestStatus>("pl.hejtownik.core.model.QuestStatus", QuestStatus::fromWire, QuestStatus::wire)

@Serializable
data class Quest(
    @Serializable(with = QuestText::class) val name: String = "",
    @Serializable(with = QuestText::class) val description: String = "",
    @Serializable(with = QuestNumber::class) val threshold: Int = 0,
    @Serializable(with = QuestNumber::class) val scores: Int = 0,
)

@Serializable
data class UserQuest(
    @Serializable(with = QuestText::class) val uuid: String = "",
    val status: QuestStatus = QuestStatus.Unknown,
    @Serializable(with = QuestNumber::class) val progress: Int = 0,
    @Serializable(with = LenientIsoInstantSerializer::class) @SerialName("created_at") val createdAt: Instant? = null,
    @Serializable(with = LenientIsoInstantSerializer::class) @SerialName("expired_at") val expiredAt: Instant? = null,
    @Serializable(with = LenientIsoInstantSerializer::class) @SerialName("completed_at") val completedAt: Instant? = null,
    @Serializable(with = LenientIsoInstantSerializer::class) @SerialName("rewarded_at") val rewardedAt: Instant? = null,
    @Serializable(with = LenientQuestBlock::class) val quest: Quest? = null,
) {
    val name: String get() = quest?.name.orEmpty()
    val description: String get() = quest?.description.orEmpty()
    val threshold: Int get() = quest?.threshold ?: 0
    val points: Int get() = quest?.scores ?: 0
}

internal object LenientQuestBlock : OptionalBlock<Quest>(Quest.serializer())

internal object QuestText : KSerializer<String> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("pl.hejtownik.core.model.QuestText", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): String {
        if (decoder !is JsonDecoder) return decoder.decodeString()
        val primitive = decoder.decodeJsonElement() as? JsonPrimitive ?: return ""
        return if (primitive is JsonNull || !primitive.isString) "" else primitive.content
    }

    override fun serialize(encoder: Encoder, value: String) = encoder.encodeString(value)
}

internal object QuestNumber : KSerializer<Int> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("pl.hejtownik.core.model.QuestNumber", PrimitiveKind.INT)

    override fun deserialize(decoder: Decoder): Int {
        if (decoder !is JsonDecoder) return decoder.decodeInt()
        val primitive = decoder.decodeJsonElement() as? JsonPrimitive ?: return 0
        if (primitive is JsonNull) return 0
        primitive.intOrNull?.let { return it.coerceAtLeast(0) }
        val number = primitive.content.trim().toDoubleOrNull() ?: return 0
        val whole = number.isFinite() && number % 1.0 == 0.0 && number in 0.0..Int.MAX_VALUE.toDouble()
        return if (whole) number.toInt() else 0
    }

    override fun serialize(encoder: Encoder, value: Int) = encoder.encodeInt(value)
}
