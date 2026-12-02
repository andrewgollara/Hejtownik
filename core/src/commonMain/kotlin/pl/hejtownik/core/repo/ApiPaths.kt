package pl.hejtownik.core.repo

import io.ktor.http.HttpMethod
import io.ktor.http.encodeURLPathPart
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.AuthMode
import pl.hejtownik.core.api.HejtoApi

internal fun apiPath(vararg segments: String): String? {
    if (segments.any { it.isBlank() }) return null
    return segments.joinToString(separator = "") { "/" + it.encodeURLPathPart() }
}

internal val PATH_REJECTED: ApiResult.Err = ApiResult.Err(ApiError.Validation("request path rejected"))

internal suspend fun HejtoApi.write(method: HttpMethod, vararg segments: String): ApiResult<Unit> {
    val path = apiPath(*segments) ?: return PATH_REJECTED
    return callNoContent(method, path, authMode = AuthMode.Required)
}

internal fun cleanTagName(raw: String): String = raw.trim().removePrefix("#").trim()

internal fun cleanUsername(raw: String): String = raw.trim().removePrefix("@").trim()

internal fun cleanUsernameOrNull(raw: String): String? {
    val name = raw.trim().removePrefix("@")
    if (name.isEmpty() || name.length > MAX_USERNAME_LENGTH || name.all { it == '.' }) return null
    return name.takeIf { text -> text.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '.' || it == '_' || it == '-' } }
}

private const val MAX_USERNAME_LENGTH = 64

internal fun snapPageSize(requested: Int): Int = ACCEPTED_PAGE_SIZES.firstOrNull { it >= requested } ?: ACCEPTED_PAGE_SIZES.last()

private val ACCEPTED_PAGE_SIZES = listOf(5, 10, 20, 50)
