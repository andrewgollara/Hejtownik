package pl.hejtownik.android.ui

import pl.hejtownik.android.R
import pl.hejtownik.android.interact.FailureReason
import pl.hejtownik.android.newpost.ComposeField
import pl.hejtownik.android.newpost.FieldProblem
import pl.hejtownik.android.newpost.PostKind
import pl.hejtownik.android.newpost.PublishError
import pl.hejtownik.android.newpost.UploadFailure
import kotlin.test.Test
import kotlin.test.assertEquals

class PublishErrorTextsTest {

    private val names: Map<Int, String> = R.string::class.java.fields.associate { it.getInt(null) to it.name }

    private val strings = StringSource { id, args ->
        val name = names.getValue(id)
        if (args.isEmpty()) name else "$name(${args.joinToString(", ")})"
    }

    @Test
    fun theServersExplanationIsPutIntoTheSentence() {
        assertEquals("compose_error_rejected(Treść jest za krótka.)", PublishError.Rejected("Treść jest za krótka.").render(strings))
    }

    @Test
    fun anEmptyExplanationFallsBackToAPlainRefusal() {
        assertEquals("compose_error_rejected_empty", PublishError.Rejected("").render(strings))
    }

    @Test
    fun aPictureIsNamedByItsNumberAndTheKindOfTrouble() {
        val expected = mapOf(
            UploadFailure.Unreadable to "compose_error_image_unreadable(3)",
            UploadFailure.TooLarge to "compose_error_image_too_large(3)",
            UploadFailure.Network to "compose_error_image_network(3)",
            UploadFailure.Server to "compose_error_image_server(3)",
            UploadFailure.Rejected to "compose_error_image_rejected(3)",
            UploadFailure.Unconfirmed to "compose_error_image_unconfirmed(3)",
        )
        assertEquals(UploadFailure.entries.toSet(), expected.keys, "every kind of trouble has its sentence")
        for ((failure, text) in expected) assertEquals(text, PublishError.Image(number = 3, failure = failure).render(strings))
    }

    @Test
    fun everyOtherReasonHasASentenceOfItsOwn() {
        val expected = mapOf(
            FailureReason.Network to "compose_error_network_unconfirmed",
            FailureReason.RateLimited to "compose_error_rate_limited",
            FailureReason.Server to "compose_error_server",
            FailureReason.Forbidden to "compose_error_forbidden",
            FailureReason.Other to "compose_error_other",
        )
        assertEquals(FailureReason.entries.toSet(), expected.keys)
        for ((reason, text) in expected) assertEquals(text, PublishError.Failed(reason).render(strings))
    }

    @Test
    fun aSaveThatDidNotWorkTalksAboutChangesNotAboutPublishing() {
        assertEquals("compose_edit_error_rejected(Za krótko)", PublishError.Rejected("Za krótko").render(strings, editing = true))
        assertEquals("compose_edit_error_rejected_empty", PublishError.Rejected("").render(strings, editing = true))
        val expected = mapOf(
            FailureReason.Network to "compose_edit_error_network",
            FailureReason.RateLimited to "compose_error_rate_limited",
            FailureReason.Server to "compose_error_server",
            FailureReason.Forbidden to "own_problem_not_allowed",
            FailureReason.Other to "compose_edit_error_other",
        )
        assertEquals(FailureReason.entries.toSet(), expected.keys)
        for ((reason, text) in expected) assertEquals(text, PublishError.Failed(reason).render(strings, editing = true))
    }

    @Test
    fun everyProblemOfAFieldHasItsOwnSentence() {
        fun text(problem: FieldProblem, field: ComposeField, kind: PostKind = PostKind.Discussion) = problem.render(field, kind, strings)
        assertEquals("compose_problem_community_required", text(FieldProblem.Required, ComposeField.Community))
        assertEquals("compose_problem_text_required", text(FieldProblem.Required, ComposeField.Text))
        assertEquals("compose_problem_link_text_required", text(FieldProblem.Required, ComposeField.Text, PostKind.Link))
        assertEquals("compose_problem_title_required", text(FieldProblem.Required, ComposeField.Title, PostKind.Link))
        assertEquals("compose_problem_link_required", text(FieldProblem.Required, ComposeField.Link, PostKind.Link))
        assertEquals("compose_problem_title_short(3)", text(FieldProblem.TitleTooShort, ComposeField.Title, PostKind.Link))
        assertEquals("compose_problem_title_long(140)", text(FieldProblem.TitleTooLong, ComposeField.Title, PostKind.Link))
        assertEquals("compose_problem_link_invalid", text(FieldProblem.InvalidUrl, ComposeField.Link, PostKind.Link))
        assertEquals("compose_problem_community_kind", text(FieldProblem.KindNotAccepted, ComposeField.Community, PostKind.Link))
    }

    @Test
    fun theServersWordsForAFieldGoIntoOneSentenceAndABlankOneIsAPlainRefusal() {
        assertEquals("compose_problem_server(Zajęty)", FieldProblem.Server("Zajęty").render(ComposeField.Title, PostKind.Link, strings))
        assertEquals("compose_problem_server_empty", FieldProblem.Server("").render(ComposeField.Title, PostKind.Link, strings))
    }

    @Test
    fun theServersWordsWithA403Or5xxAreAddedToTheSentenceAndNothingIsAddedWithoutThem() {
        assertEquals("compose_error_server", PublishError.Failed(FailureReason.Server).render(strings))
        assertEquals(
            "compose_error_server compose_error_server_said(Database is down)",
            PublishError.Failed(FailureReason.Server, "Database is down").render(strings),
        )
        assertEquals(
            "compose_error_forbidden compose_error_server_said(Brak dostępu)",
            PublishError.Failed(FailureReason.Forbidden, "Brak dostępu").render(strings),
        )
    }

    @Test
    fun theCoverPictureAndAMissingCommunityHaveTheirOwnSentences() {
        assertEquals("compose_problem_link_image_required", FieldProblem.Required.render(ComposeField.Images, PostKind.Link, strings))
        assertEquals("compose_problem_community_not_found", FieldProblem.CommunityNotFound.render(ComposeField.Community, PostKind.Discussion, strings))
    }
}
