package pl.hejtownik.core.moderation

import io.ktor.http.HttpMethod
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.AuthMode
import pl.hejtownik.core.api.HejtoApi
import pl.hejtownik.core.model.ModeratorLevel
import pl.hejtownik.core.repo.apiPath

class HejtoModerationWrites(
    private val api: HejtoApi,
    private val level: () -> ModeratorLevel,
) : ModerationWrites {
    override val available: Boolean get() = true

    override suspend fun decide(reportUuid: String, decision: ReportDecision): ApiResult<Unit> {
        val draft = decision.draft
        if (validateDecision(draft, decision.target, level()).isNotEmpty()) return FORBIDDEN
        val path = apiPath("reports", reportUuid.trim(), "actions") ?: return REJECTED
        return write(HttpMethod.Post, path, decisionBody(draft))
    }

    override suspend fun deleteContent(
        target: DecisionTarget,
        identifier: String,
        postSlug: String?,
        reason: DeleteReason,
        textForAuthor: String?,
    ): ApiResult<Unit> {
        if (!level().hasAtLeast(ModeratorLevel.Moderator1)) return FORBIDDEN
        val path = when (target) {
            DecisionTarget.Post -> apiPath("posts", identifier.trim())
            DecisionTarget.Comment -> apiPath("posts", postSlug.orEmpty().trim(), "comments", identifier.trim())
            DecisionTarget.User -> null
        } ?: return REJECTED
        val text = textForAuthor?.trim()?.takeIf { it.isNotEmpty() } ?: reason.text
        return write(HttpMethod.Delete, path, JsonObject(mapOf("reason" to JsonPrimitive(text))))
    }

    override suspend fun restorePost(slug: String): ApiResult<Unit> {
        if (!level().hasAtLeast(ModeratorLevel.Moderator)) return FORBIDDEN
        val path = apiPath("posts", slug.trim()) ?: return REJECTED
        return write(HttpMethod.Patch, path, JsonObject(mapOf("status" to JsonPrimitive("published"))))
    }

    override suspend fun setPostFlags(slug: String, nsfw: Boolean?, community: String?, moderatorNote: String?): ApiResult<Unit> {
        if (!level().hasAtLeast(ModeratorLevel.Moderator1)) return FORBIDDEN
        val path = apiPath("posts", slug.trim()) ?: return REJECTED
        val communitySlug = community?.trim()
        if (communitySlug != null && communitySlug.isEmpty()) return REJECTED
        if ((moderatorNote?.trim()?.length ?: 0) > MODERATOR_NOTE_MAX) return REJECTED

        val bodies = buildList {
            if (nsfw != null) add(JsonObject(mapOf("nsfw" to JsonPrimitive(if (nsfw) 1 else 0))))
            if (communitySlug != null) add(JsonObject(mapOf("community" to JsonPrimitive(communitySlug))))
            if (moderatorNote != null) add(JsonObject(mapOf("moderator_note" to JsonPrimitive(moderatorNote.trim()))))
        }
        if (bodies.isEmpty()) return REJECTED
        for (body in bodies) {
            val result = write(HttpMethod.Patch, path, body)
            if (result is ApiResult.Err) return result
        }
        return ApiResult.Ok(Unit)
    }

    override suspend fun warnUser(username: String, reason: String): ApiResult<Unit> {
        if (!level().hasAtLeast(ModeratorLevel.Moderator)) return FORBIDDEN
        val text = reason.trim()
        if (text.length !in WARNING_MIN..WARNING_MAX) return REJECTED
        val path = apiPath("users", username.trim(), "warnings") ?: return REJECTED
        return write(HttpMethod.Post, path, JsonObject(mapOf("reason" to JsonPrimitive(text))))
    }

    private suspend fun write(method: HttpMethod, path: String, body: JsonElement): ApiResult<Unit> =
        api.callNoContent(method, path, jsonBody = body, authMode = AuthMode.Required, refreshOn401 = false)

    companion object {
        private val FORBIDDEN: ApiResult.Err = ApiResult.Err(ApiError.Forbidden)
        private val REJECTED: ApiResult.Err = ApiResult.Err(ApiError.Validation("moderator write rejected before sending"))

        fun decisionBody(draft: ReportDecisionDraft): JsonObject {
            fun text(value: String?): String? = value?.trim()?.takeIf { it.isNotEmpty() }
            val actions = draft.actions
            return JsonObject(
                buildMap {
                    put("type", JsonPrimitive(if (draft.type == DecisionType.Resolved) "resolved" else "rejected"))
                    text(draft.comment)?.let { put("comment", JsonPrimitive(it)) }
                    put("actions", JsonArray(actions.map { JsonPrimitive(it.wire) }))
                    if (ModerationAction.Deleted in actions) {
                        draft.deleteReason?.let { put("reasonCode", JsonPrimitive(it.wire)) }
                        text(draft.textForAuthor)?.let { put("deletedReason", JsonPrimitive(it)) }
                    }
                    if (ModerationAction.TagsFixed in actions && draft.tags.isNotEmpty()) put("tags", JsonArray(draft.tags.map { JsonPrimitive(it) }))
                    if (ModerationAction.Flagged in actions && draft.flags.isNotEmpty()) put("flags", JsonArray(draft.flags.map { JsonPrimitive(it.wire) }))
                    if (ModerationAction.CommunityChanged in actions) text(draft.community)?.let { put("community", JsonPrimitive(it)) }
                    if (ModerationAction.ModeratorNote in actions) text(draft.moderatorNote)?.let { put("moderatorNote", JsonPrimitive(it)) }
                    if (ModerationAction.Warning in actions) text(draft.warning)?.let { put("warning", JsonPrimitive(it)) }
                    if (ModerationAction.Ban in actions) {
                        draft.ban?.let { ban ->
                            put(
                                "ban",
                                JsonObject(
                                    buildMap {
                                        put("duration", JsonPrimitive(ban.duration.wire))
                                        put("reason", JsonPrimitive(ban.reason.trim()))
                                        text(ban.note)?.let { put("note", JsonPrimitive(it)) }
                                    },
                                ),
                            )
                        }
                    }
                    put("applyToSameResource", JsonPrimitive(draft.applyToSameResource))
                },
            )
        }
    }
}
