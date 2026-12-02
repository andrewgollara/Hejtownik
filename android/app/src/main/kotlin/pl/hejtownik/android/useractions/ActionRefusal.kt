package pl.hejtownik.android.useractions

import pl.hejtownik.android.interact.FailureReason
import pl.hejtownik.android.interact.toFailureReason
import pl.hejtownik.android.newpost.PublishError
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult

data class ActionRefusal(
    val reason: FailureReason,
    val serverText: String = "",
    val validation: Boolean = false,
    val notFound: Boolean = false,
)

internal fun ApiResult.Err.toRefusal(): ActionRefusal {
    val e = error
    if (e is ApiError.Validation) {
        val fieldText = e.fields.values.flatten().joinToString(" ")
        val text = fieldText.ifBlank { e.detail.takeUnless { it.startsWith("HTTP ") }.orEmpty() }
        return ActionRefusal(FailureReason.Other, PublishError.boundDetail(text), validation = true)
    }
    return ActionRefusal(
        reason = e.toFailureReason(),
        serverText = detail?.let(PublishError::boundDetail).orEmpty(),
        notFound = e == ApiError.NotFound,
    )
}
