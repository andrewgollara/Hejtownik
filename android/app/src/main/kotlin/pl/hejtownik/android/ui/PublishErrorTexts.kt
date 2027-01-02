package pl.hejtownik.android.ui

import pl.hejtownik.android.R
import pl.hejtownik.android.interact.FailureReason
import pl.hejtownik.android.newpost.ComposeField
import pl.hejtownik.android.newpost.ComposePostViewModel
import pl.hejtownik.android.newpost.FieldProblem
import pl.hejtownik.android.newpost.PostKind
import pl.hejtownik.android.newpost.PublishError
import pl.hejtownik.android.newpost.UploadFailure
import pl.hejtownik.core.repo.NewPoll
import pl.hejtownik.core.repo.PollProblem

internal fun PublishError.render(
    strings: StringSource,
    ban: pl.hejtownik.android.standing.BanNotice? = null,
    zone: java.time.ZoneId = java.time.ZoneId.systemDefault(),
    editing: Boolean = false,
    viaProxy: Boolean = false,
): String = when (this) {
    is PublishError.Rejected -> when {
        editing && detail.isBlank() -> strings.get(R.string.compose_edit_error_rejected_empty)
        editing -> strings.get(R.string.compose_edit_error_rejected, detail)
        detail.isBlank() -> strings.get(R.string.compose_error_rejected_empty)
        else -> strings.get(R.string.compose_error_rejected, detail)
    }
    is PublishError.Image -> strings.get(
        when (failure) {
            UploadFailure.Unreadable -> R.string.compose_error_image_unreadable
            UploadFailure.TooLarge -> R.string.compose_error_image_too_large
            UploadFailure.Network -> R.string.compose_error_image_network
            UploadFailure.Server -> R.string.compose_error_image_server
            UploadFailure.Rejected -> R.string.compose_error_image_rejected
            UploadFailure.Unconfirmed -> R.string.compose_error_image_unconfirmed
        },
        number.toString(),
    )
    is PublishError.Failed -> if (reason == FailureReason.Forbidden && ban != null) {
        ban.refusedWriteSentence(strings, zone)
    } else {
        val sentence = strings.get(
            when (reason) {
                FailureReason.Network -> if (editing) R.string.compose_edit_error_network else R.string.compose_error_network_unconfirmed
                FailureReason.RateLimited -> R.string.compose_error_rate_limited
                FailureReason.Server -> R.string.compose_error_server
                FailureReason.Forbidden -> when {
                    viaProxy -> R.string.route_refused_publish
                    editing -> R.string.own_problem_not_allowed
                    else -> R.string.compose_error_forbidden
                }
                FailureReason.Other -> if (editing) R.string.compose_edit_error_other else R.string.compose_error_other
            },
        )

        if (detail.isBlank()) sentence else sentence + " " + strings.get(R.string.compose_error_server_said, detail)
    }
}

internal fun FieldProblem.render(field: ComposeField, kind: PostKind, strings: StringSource): String = when (this) {
    FieldProblem.Required -> strings.get(
        when (field) {
            ComposeField.Community -> R.string.compose_problem_community_required
            ComposeField.Title -> R.string.compose_problem_title_required
            ComposeField.Link -> R.string.compose_problem_link_required
            ComposeField.Poll -> R.string.compose_poll_problem_question_empty
            ComposeField.Images -> if (kind == PostKind.Link) R.string.compose_problem_link_image_required else R.string.compose_problem_text_required
            ComposeField.Text ->
                if (kind == PostKind.Link) R.string.compose_problem_link_text_required else R.string.compose_problem_text_required
        },
    )
    FieldProblem.TitleTooShort -> strings.get(R.string.compose_problem_title_short, ComposePostViewModel.MIN_TITLE_LENGTH.toString())
    FieldProblem.TitleTooLong -> strings.get(R.string.compose_problem_title_long, ComposePostViewModel.MAX_TITLE_LENGTH.toString())
    is FieldProblem.PollInvalid -> when (problem) {
        PollProblem.QuestionEmpty -> strings.get(R.string.compose_poll_problem_question_empty)
        PollProblem.QuestionTooLong -> strings.get(R.string.compose_poll_problem_question_long, NewPoll.MAX_TEXT.toString())
        PollProblem.TooFewOptions -> strings.get(R.string.compose_poll_problem_few, NewPoll.MIN_OPTIONS.toString())
        PollProblem.TooManyOptions -> strings.get(R.string.compose_poll_problem_many, NewPoll.MAX_OPTIONS.toString())
        PollProblem.OptionEmpty -> strings.get(R.string.compose_poll_problem_option_empty)
        PollProblem.OptionTooLong -> strings.get(R.string.compose_poll_problem_option_long, NewPoll.MAX_TEXT.toString())
        PollProblem.OptionsRepeat -> strings.get(R.string.compose_poll_problem_repeat)
    }
    FieldProblem.InvalidUrl -> strings.get(R.string.compose_problem_link_invalid)
    FieldProblem.KindNotAccepted -> strings.get(R.string.compose_problem_community_kind)
    FieldProblem.CommunityNotFound -> strings.get(R.string.compose_problem_community_not_found)
    is FieldProblem.Server ->
        if (detail.isBlank()) strings.get(R.string.compose_problem_server_empty) else strings.get(R.string.compose_problem_server, detail)
}
