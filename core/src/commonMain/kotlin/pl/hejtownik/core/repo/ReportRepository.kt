package pl.hejtownik.core.repo

import io.ktor.http.HttpMethod
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.AuthMode
import pl.hejtownik.core.api.HejtoApi

enum class ReportReason(val wire: String) {
    InappropriateContent("inappropriate-content"),
    HarassmentAndAggression("harassment-and-aggression"),
    FalseInformation("false-information"),
    PrivacyViolation("privacy-violation"),
    SpamFlood("spam-flood"),

    Other("other"),
}

sealed interface ReportTarget {
    val type: String
    val identifier: String

    data class User(val username: String) : ReportTarget {
        override val type: String get() = "user"
        override val identifier: String get() = username
    }

    data class Post(val slug: String) : ReportTarget {
        override val type: String get() = "post"
        override val identifier: String get() = slug
    }

    data class Comment(val uuid: String) : ReportTarget {
        override val type: String get() = "post_comment"
        override val identifier: String get() = uuid
    }
}

interface ReportRepository {

    suspend fun report(target: ReportTarget, reason: ReportReason, details: String? = null): ApiResult<Unit>
}

internal class HejtoReportRepository(private val api: HejtoApi) : ReportRepository {

    override suspend fun report(target: ReportTarget, reason: ReportReason, details: String?): ApiResult<Unit> {
        val identifier = target.identifier.trim()
        if (identifier.isEmpty()) return PATH_REJECTED
        val text = details?.trim().orEmpty()
        if (reason == ReportReason.Other) {
            if (text.isEmpty()) return ApiResult.Err(ApiError.Validation("the report text is required"))
            if (text.length > REPORT_TEXT_MAX_LENGTH) return ApiResult.Err(ApiError.Validation("the report text is longer than $REPORT_TEXT_MAX_LENGTH characters"))
        }
        val body = buildMap<String, JsonPrimitive> {
            put("type", JsonPrimitive(target.type))
            put("identifier", JsonPrimitive(identifier))
            put("reason", JsonPrimitive(reason.wire))
            if (reason == ReportReason.Other) put("other", JsonPrimitive(text))
        }
        return api.callNoContent(HttpMethod.Post, "/reports", jsonBody = JsonObject(body), authMode = AuthMode.Required)
    }
}

const val REPORT_TEXT_MAX_LENGTH: Int = 500
