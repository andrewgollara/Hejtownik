package pl.hejtownik.core.model

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

enum class GiftCountry(val wire: String) { Poland("pl"), Other("other") }

enum class GiftGender(val wire: String) { Male("male"), Female("female") }

enum class GiftCarrier(val wire: String) { InPost("inpost"), Other("other") }

class ChristmasGiftApplicationType(
    val country: GiftCountry,
    val content: String,
    val gender: GiftGender?,
    val phone: String,
    val pickupPoint: String,
    val anonymous: Boolean,
    val regulationsConsent: Boolean,
    val processingPersonalDataConsent: Boolean,
) {

    fun problem(): GiftApplicationProblem? = when {
        content.isBlank() -> GiftApplicationProblem.ContentMissing
        content.length > GIFT_TEXT_MAX -> GiftApplicationProblem.ContentTooLong
        phone.isBlank() -> GiftApplicationProblem.PhoneMissing
        pickupPoint.isBlank() -> GiftApplicationProblem.PickupPointMissing
        pickupPoint.length > GIFT_TEXT_MAX -> GiftApplicationProblem.PickupPointTooLong
        !regulationsConsent -> GiftApplicationProblem.RegulationsConsentMissing
        !processingPersonalDataConsent -> GiftApplicationProblem.PersonalDataConsentMissing
        else -> null
    }

    override fun toString(): String = "ChristmasGiftApplicationType(redacted)"
}

enum class GiftApplicationProblem {
    ContentMissing, ContentTooLong, PhoneMissing, PickupPointMissing, PickupPointTooLong, RegulationsConsentMissing, PersonalDataConsentMissing,
}

const val GIFT_TEXT_MAX: Int = 1000

enum class GiftShipmentProblem { TrackingNumberMissing, InPostNeeds24Digits, TooLong }

class GiftTrackingCheck(val number: String?, val problem: GiftShipmentProblem?)

fun validateTrackingNumber(carrier: GiftCarrier, number: String): GiftTrackingCheck {
    val cleaned = number.trim()
    if (cleaned.isEmpty()) return GiftTrackingCheck(null, GiftShipmentProblem.TrackingNumberMissing)
    return when (carrier) {
        GiftCarrier.InPost -> {
            val digits = cleaned.filterNot { it == ' ' }
            if (digits.length == 24 && digits.all { it in '0'..'9' }) GiftTrackingCheck(digits, null) else GiftTrackingCheck(null, GiftShipmentProblem.InPostNeeds24Digits)
        }
        GiftCarrier.Other -> if (cleaned.length > 100) GiftTrackingCheck(null, GiftShipmentProblem.TooLong) else GiftTrackingCheck(cleaned, null)
    }
}

class ChristmasGiftApplication(
    val country: String?,
    val anonymous: Boolean?,
    val hasShipment: Boolean,
    val drawn: Boolean?,
    val delivered: Boolean?,
) {
    override fun toString(): String = "ChristmasGiftApplication(redacted)"
}

class ChristmasGiftStatus(
    val open: Boolean?,
    val mayApply: Boolean?,
    val application: ChristmasGiftApplication?,
) {

    val worthOffering: Boolean get() = application != null || (open == true && mayApply != false)

    companion object {
        private val OPEN_KEYS = listOf("open", "is_open", "applications_open")
        private val MAY_APPLY_KEYS = listOf("may_apply", "can_apply", "user_can_apply")
        private val DRAWN_KEYS = listOf("drawn", "is_drawn")
        private val DELIVERED_KEYS = listOf("delivered", "is_delivered")

        fun from(element: JsonElement?): ChristmasGiftStatus {
            val obj = element as? JsonObject ?: return ChristmasGiftStatus(null, null, null)
            val app = (obj["application"] as? JsonObject)?.takeIf { it.isNotEmpty() }?.let { a ->
                ChristmasGiftApplication(
                    country = a.string("country"),
                    anonymous = a.bool(listOf("anonymous")),
                    hasShipment = (a["shipment"] as? JsonObject)?.isNotEmpty() == true || a.string("tracking_number") != null,
                    drawn = a.bool(DRAWN_KEYS) ?: obj.bool(DRAWN_KEYS),
                    delivered = a.bool(DELIVERED_KEYS) ?: obj.bool(DELIVERED_KEYS),
                )
            }
            return ChristmasGiftStatus(obj.bool(OPEN_KEYS), obj.bool(MAY_APPLY_KEYS), app)
        }

        private fun JsonObject.bool(keys: List<String>): Boolean? =
            keys.firstNotNullOfOrNull { key -> (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.booleanOrNull }

        private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
    }
}
