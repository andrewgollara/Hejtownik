package pl.hejtownik.core.repo

import io.ktor.http.HttpMethod
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.AuthMode
import pl.hejtownik.core.api.HejtoApi

enum class AccountImageSlot(internal val wire: String, val uploadTarget: UploadTarget) {
    Avatar("avatar", UploadTarget.UserAvatar),
    Background("background", UploadTarget.UserBackground),
    Userbar("userbar", UploadTarget.UserUserbar),
}

interface AccountImagesRepository {
    suspend fun change(slot: AccountImageSlot, uploadUuid: String): ApiResult<Unit>
}

internal class HejtoAccountImagesRepository(private val api: HejtoApi) : AccountImagesRepository {

    override suspend fun change(slot: AccountImageSlot, uploadUuid: String): ApiResult<Unit> {
        val uuid = uploadUuid.trim()
        if (uuid.isEmpty()) return ApiResult.Err(ApiError.Validation("the uploaded image has no id"))
        return api.callNoContent(
            HttpMethod.Put,
            "/account/images",
            jsonBody = JsonObject(mapOf(slot.wire to JsonPrimitive(uuid))),
            authMode = AuthMode.Required,
        )
    }
}
