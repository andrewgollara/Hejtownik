package pl.hejtownik.core.repo

import io.ktor.http.HttpMethod
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.AuthMode
import pl.hejtownik.core.api.HejtoApi
import pl.hejtownik.core.model.AccountFlag
import pl.hejtownik.core.model.AccountSettings
import pl.hejtownik.core.model.AccountSettingsWire
import pl.hejtownik.core.model.DefaultPostType
import pl.hejtownik.core.model.DefaultSort

class AccountSettingsChange private constructor(

    val body: JsonObject,
) {
    override fun toString(): String = "AccountSettingsChange($body)"

    companion object {

        fun flag(flag: AccountFlag, value: Boolean): AccountSettingsChange =
            AccountSettingsChange(JsonObject(mapOf(flag.wire to JsonPrimitive(value))))

        fun defaultSort(sort: DefaultSort): AccountSettingsChange {
            require(sort != DefaultSort.Unknown) { "an unknown sort cannot be written" }
            return AccountSettingsChange(JsonObject(mapOf("default_sort" to JsonPrimitive(sort.wire))))
        }

        fun defaultPostType(type: DefaultPostType): AccountSettingsChange {
            require(type != DefaultPostType.Unknown) { "an unknown post type cannot be written" }
            return AccountSettingsChange(JsonObject(mapOf("default_post_type" to JsonPrimitive(type.wire))))
        }
    }
}

interface AccountSettingsRepository {

    suspend fun settings(): ApiResult<AccountSettings>

    suspend fun update(change: AccountSettingsChange): ApiResult<Unit>
}

internal class HejtoAccountSettingsRepository(private val api: HejtoApi) : AccountSettingsRepository {

    override suspend fun settings(): ApiResult<AccountSettings> =
        api.get("/account/settings", deserializer = AccountSettingsWire, authMode = AuthMode.Required)

    override suspend fun update(change: AccountSettingsChange): ApiResult<Unit> =
        api.callNoContent(HttpMethod.Patch, "/account/settings", jsonBody = change.body, authMode = AuthMode.Required)
}
