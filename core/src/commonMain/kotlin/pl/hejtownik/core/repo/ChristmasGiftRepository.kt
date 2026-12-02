package pl.hejtownik.core.repo

import io.ktor.http.HttpMethod
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.AuthMode
import pl.hejtownik.core.api.HejtoApi
import pl.hejtownik.core.model.ChristmasGiftApplicationType
import pl.hejtownik.core.model.ChristmasGiftStatus
import pl.hejtownik.core.model.GiftCarrier
import pl.hejtownik.core.model.validateTrackingNumber

interface ChristmasGiftRepository {
    suspend fun get(): ApiResult<ChristmasGiftStatus>
    suspend fun apply(application: ChristmasGiftApplicationType): ApiResult<Unit>
    suspend fun withdraw(): ApiResult<Unit>
    suspend fun registerShipment(carrier: GiftCarrier, trackingNumber: String): ApiResult<Unit>
}

internal class HejtoChristmasGiftRepository(private val api: HejtoApi) : ChristmasGiftRepository {

    override suspend fun get(): ApiResult<ChristmasGiftStatus> =
        when (val r = api.call(HttpMethod.Get, PATH, authMode = AuthMode.Required, deserializer = JsonElement.serializer())) {
            is ApiResult.Ok -> ApiResult.Ok(ChristmasGiftStatus.from(r.value))

            is ApiResult.Err -> if (r.error is ApiError.Decoding) ApiResult.Ok(ChristmasGiftStatus.from(null)) else r
        }

    override suspend fun apply(application: ChristmasGiftApplicationType): ApiResult<Unit> {
        if (application.problem() != null) return ApiResult.Err(ApiError.Validation("the application is not complete"))
        val body = buildMap<String, JsonElement> {
            put("country", JsonPrimitive(application.country.wire))
            put("content", JsonPrimitive(application.content.trim()))
            application.gender?.let { put("gender", JsonPrimitive(it.wire)) }
            put("phone", JsonPrimitive(application.phone.trim()))
            put("pickup_point", JsonPrimitive(application.pickupPoint.trim()))
            put("anonymous", JsonPrimitive(application.anonymous))
            put("regulations_consent", JsonPrimitive(application.regulationsConsent))
            put("processing_personal_data_consent", JsonPrimitive(application.processingPersonalDataConsent))
        }
        return api.callNoContent(HttpMethod.Post, PATH, jsonBody = JsonObject(body), authMode = AuthMode.Required)
    }

    override suspend fun withdraw(): ApiResult<Unit> = api.callNoContent(HttpMethod.Delete, PATH, authMode = AuthMode.Required)

    override suspend fun registerShipment(carrier: GiftCarrier, trackingNumber: String): ApiResult<Unit> {
        val number = validateTrackingNumber(carrier, trackingNumber).number
            ?: return ApiResult.Err(ApiError.Validation("the tracking number is not valid"))
        val body = JsonObject(mapOf("carrier" to JsonPrimitive(carrier.wire), "tracking_number" to JsonPrimitive(number)))
        return api.callNoContent(HttpMethod.Put, "$PATH/shipment", jsonBody = body, authMode = AuthMode.Required)
    }

    private companion object {
        const val PATH = "/christmas-gift/application"
    }
}
