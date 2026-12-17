package pl.hejtownik.core.repo

import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.auth.LoginError
import pl.hejtownik.core.model.MessagingAccess
import kotlin.time.Duration

enum class MessagingOperation {
    List,

    Open,

    Messages,

    Start,

    Send,

    MarkRead,

    Archive,

    Delete,

    DeleteMessage,

    CheckAccess,
}

sealed interface MessagingProblem {
    data object SignedOut : MessagingProblem

    data object NotAllowed : MessagingProblem

    data object Missing : MessagingProblem

    data class Invalid(val detail: String, val fields: Map<String, List<String>> = emptyMap()) : MessagingProblem

    data class TooFast(val retryAfter: Duration?) : MessagingProblem

    data object Offline : MessagingProblem

    data object Unavailable : MessagingProblem

    data object NoAccess : MessagingProblem
}

fun ApiError.toMessagingProblem(operation: MessagingOperation): MessagingProblem = when (this) {
    ApiError.Unauthorized -> MessagingProblem.SignedOut
    ApiError.Forbidden -> when (operation) {


        MessagingOperation.CheckAccess -> MessagingProblem.Unavailable
        MessagingOperation.Open, MessagingOperation.Messages, MessagingOperation.MarkRead -> MessagingProblem.Missing

        MessagingOperation.List -> MessagingProblem.Unavailable
        MessagingOperation.Start, MessagingOperation.Send, MessagingOperation.Archive, MessagingOperation.Delete, MessagingOperation.DeleteMessage ->
            MessagingProblem.NotAllowed
    }
    ApiError.NotFound -> MessagingProblem.Missing
    is ApiError.Validation -> MessagingProblem.Invalid(detail.take(MAX_DETAIL), fields.cappedForDisplay())
    is ApiError.RateLimited -> MessagingProblem.TooFast(retryAfter)
    is ApiError.Network -> MessagingProblem.Offline
    is ApiError.LoginFailed -> when (val kind = this.kind) {
        LoginError.InvalidCredentials -> MessagingProblem.SignedOut
        is LoginError.Network -> MessagingProblem.Offline
        is LoginError.RateLimited -> MessagingProblem.TooFast(kind.retryAfter)
        LoginError.BotProtection, is LoginError.FlowChanged -> MessagingProblem.Unavailable
    }
    ApiError.Conflict, ApiError.Locked, ApiError.Challenge, is ApiError.Server, is ApiError.Decoding -> MessagingProblem.Unavailable
}

fun MessagingAccess.toMessagingProblem(): MessagingProblem? = if (this is MessagingAccess.NoAccess) MessagingProblem.NoAccess else null

private fun Map<String, List<String>>.cappedForDisplay(): Map<String, List<String>> =
    entries.take(MAX_FIELDS).associate { (key, messages) -> key.take(MAX_DETAIL) to messages.take(MAX_MESSAGES).map { it.take(MAX_DETAIL) } }

private const val MAX_DETAIL = 200
private const val MAX_FIELDS = 10
private const val MAX_MESSAGES = 3
