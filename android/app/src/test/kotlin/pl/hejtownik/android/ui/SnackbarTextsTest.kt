package pl.hejtownik.android.ui

import pl.hejtownik.android.R
import pl.hejtownik.android.interact.FailureReason
import pl.hejtownik.android.interact.Relation
import pl.hejtownik.android.interact.RelationSubject
import pl.hejtownik.android.interact.SnackbarActionLabel
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.interact.WriteKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SnackbarTextsTest {

    private val names: Map<Int, String> = R.string::class.java.fields.associate { it.getInt(null) to it.name }

    private val strings = StringSource { id, args ->
        val name = names.getValue(id)
        if (args.isEmpty()) name else "$name(${args.joinToString(", ")})"
    }

    private fun render(text: SnackbarText) = text.render(strings)

    @Test
    fun aRefusedWriteOfABannedAccountSaysSoWithTheEndOfTheBan() {
        val zone = java.time.ZoneId.of("Europe/Warsaw")
        val until = pl.hejtownik.android.standing.BanNotice(endsAt = kotlin.time.Instant.parse("2026-12-07T10:00:00+01:00"), reason = "x")
        val forever = pl.hejtownik.android.standing.BanNotice(endsAt = null, reason = null)
        val refused = SnackbarText.WriteFailed(WriteKind.Like, FailureReason.Forbidden, "a")
        assertEquals("ban_refused_until(7 grudnia 2026)", refused.render(strings, until, zone))
        assertEquals("ban_refused", refused.render(strings, forever, zone))
        assertEquals("snackbar_failed_with_reason(snackbar_failed_like, snackbar_reason_forbidden)", refused.render(strings, null, zone), "no ban: the old words")
        assertEquals(
            "snackbar_failed_with_reason(snackbar_failed_like, snackbar_reason_network)",
            SnackbarText.WriteFailed(WriteKind.Like, FailureReason.Network, "a").render(strings, until, zone),
            "only a refusal is explained by the ban",
        )
    }

    @Test
    fun aFailureNamesWhatWentWrongAndWhy() {
        assertEquals(
            "snackbar_failed_with_reason(snackbar_failed_like, snackbar_reason_network)",
            render(SnackbarText.WriteFailed(WriteKind.Like, FailureReason.Network, "a")),
        )
        assertEquals(
            "snackbar_failed_with_reason(snackbar_failed_favorite, snackbar_reason_server)",
            render(SnackbarText.WriteFailed(WriteKind.Favorite, FailureReason.Server, "a")),
        )
        assertEquals(
            "snackbar_failed_with_reason(snackbar_failed_comment_unlike, snackbar_reason_rate_limited)",
            render(SnackbarText.WriteFailed(WriteKind.CommentUnlike, FailureReason.RateLimited, "c")),
        )
        assertEquals(
            "snackbar_failed_with_reason(snackbar_failed_post, snackbar_reason_forbidden)",
            render(SnackbarText.WriteFailed(WriteKind.Post, FailureReason.Forbidden, "")),
        )
    }

    @Test
    fun aCommentWhoseConnectionWasLostSaysItIsNotKnownWhetherItWasAdded() {

        assertEquals(
            "snackbar_comment_unconfirmed",
            render(SnackbarText.WriteFailed(WriteKind.Comment, FailureReason.Network, "a")),
        )

        assertEquals(
            "snackbar_failed_with_reason(snackbar_failed_comment, snackbar_reason_server)",
            render(SnackbarText.WriteFailed(WriteKind.Comment, FailureReason.Server, "a")),
        )
    }

    @Test
    fun aFailureWithNoUsefulReasonSaysOnlyWhatWentWrong() {
        assertEquals("snackbar_failed_follow", render(SnackbarText.WriteFailed(WriteKind.Follow, FailureReason.Other, "a")))
    }

    @Test
    fun everyKindOfWriteHasItsOwnWords() {
        val rendered = WriteKind.entries.map { render(SnackbarText.WriteFailed(it, FailureReason.Other, "x")) }
        assertEquals(WriteKind.entries.size, rendered.toSet().size, "two kinds of write share one message")
    }

    @Test
    fun theSuccessesSpeakDifferentlyForAddingAndRemoving() {
        assertEquals("snackbar_favorite_added", render(SnackbarText.FavoriteChanged(added = true, slug = "a")))
        assertEquals("snackbar_favorite_removed", render(SnackbarText.FavoriteChanged(added = false, slug = "a")))
        assertEquals("snackbar_follow_added", render(SnackbarText.FollowChanged(added = true, slug = "a")))
        assertEquals("snackbar_follow_removed", render(SnackbarText.FollowChanged(added = false, slug = "a")))
        assertEquals("snackbar_comment_posted", render(SnackbarText.CommentPosted("a")))
        assertEquals("snackbar_post_published", render(SnackbarText.PostPublished))
    }

    @Test
    fun theFailuresOfUserAndTagRelationsHaveTheirOwnWords() {
        assertEquals("snackbar_failed_follow_user", render(SnackbarText.WriteFailed(WriteKind.FollowUser, FailureReason.Other, "kasia")))
        assertEquals("snackbar_failed_unfollow_user", render(SnackbarText.WriteFailed(WriteKind.UnfollowUser, FailureReason.Other, "kasia")))
        assertEquals("snackbar_failed_block_user", render(SnackbarText.WriteFailed(WriteKind.BlockUser, FailureReason.Other, "kasia")))
        assertEquals("snackbar_failed_unblock_user", render(SnackbarText.WriteFailed(WriteKind.UnblockUser, FailureReason.Other, "kasia")))
        assertEquals("snackbar_failed_follow_tag", render(SnackbarText.WriteFailed(WriteKind.FollowTag, FailureReason.Other, "kot")))
        assertEquals("snackbar_failed_unfollow_tag", render(SnackbarText.WriteFailed(WriteKind.UnfollowTag, FailureReason.Other, "kot")))
        assertEquals("snackbar_failed_block_tag", render(SnackbarText.WriteFailed(WriteKind.BlockTag, FailureReason.Other, "kot")))
        assertEquals("snackbar_failed_unblock_tag", render(SnackbarText.WriteFailed(WriteKind.UnblockTag, FailureReason.Other, "kot")))
        assertEquals("snackbar_failed_mark_read", render(SnackbarText.WriteFailed(WriteKind.MarkAllRead, FailureReason.Other, "")))
        assertEquals("snackbar_failed_mark_one_read", render(SnackbarText.WriteFailed(WriteKind.MarkRead, FailureReason.Other, "")))
    }

    @Test
    fun aForbiddenFollowOfAUserSaysTheyMayHaveBlockedYouNotJustNoPermission() {

        assertEquals(
            "snackbar_failed_with_reason(snackbar_failed_follow_user, snackbar_reason_user_forbidden)",
            render(SnackbarText.WriteFailed(WriteKind.FollowUser, FailureReason.Forbidden, "kasia")),
        )
    }

    @Test
    fun aForbiddenUnfollowBlockOrUnblockOfAUserDoesNotBlameTheOtherPerson() {


        for (kind in listOf(WriteKind.UnfollowUser, WriteKind.BlockUser, WriteKind.UnblockUser)) {
            val failed = render(SnackbarText.WriteFailed(kind, FailureReason.Forbidden, "kasia"))
            assertTrue("snackbar_reason_user_forbidden" !in failed, "$kind: $failed")
            val what = render(SnackbarText.WriteFailed(kind, FailureReason.Other, "kasia"))
            assertEquals("snackbar_failed_with_reason($what, snackbar_reason_forbidden)", failed, "$kind")
        }
    }

    @Test
    fun aForbiddenWriteOnATagOrAPostKeepsTheGeneralWording() {

        assertEquals(
            "snackbar_failed_with_reason(snackbar_failed_follow_tag, snackbar_reason_forbidden)",
            render(SnackbarText.WriteFailed(WriteKind.FollowTag, FailureReason.Forbidden, "kot")),
        )
        assertEquals(
            "snackbar_failed_with_reason(snackbar_failed_like, snackbar_reason_forbidden)",
            render(SnackbarText.WriteFailed(WriteKind.Like, FailureReason.Forbidden, "a")),
        )
    }

    @Test
    fun aRelationChangeNamesTheUserOrTheTagAndSaysWhichWay() {
        val user = RelationSubject.User
        val tag = RelationSubject.Tag
        assertEquals("snackbar_user_follow_added(kasia)", render(SnackbarText.RelationChanged(user, Relation.Follow, added = true, name = "kasia")))
        assertEquals("snackbar_user_follow_removed(kasia)", render(SnackbarText.RelationChanged(user, Relation.Follow, added = false, name = "kasia")))
        assertEquals("snackbar_user_block_added(kasia)", render(SnackbarText.RelationChanged(user, Relation.Block, added = true, name = "kasia")))
        assertEquals("snackbar_user_block_removed(kasia)", render(SnackbarText.RelationChanged(user, Relation.Block, added = false, name = "kasia")))
        assertEquals("snackbar_tag_follow_added(kot)", render(SnackbarText.RelationChanged(tag, Relation.Follow, added = true, name = "kot")))
        assertEquals("snackbar_tag_follow_removed(kot)", render(SnackbarText.RelationChanged(tag, Relation.Follow, added = false, name = "kot")))
        assertEquals("snackbar_tag_block_added(kot)", render(SnackbarText.RelationChanged(tag, Relation.Block, added = true, name = "kot")))
        assertEquals("snackbar_tag_block_removed(kot)", render(SnackbarText.RelationChanged(tag, Relation.Block, added = false, name = "kot")))
        assertEquals("snackbar_notifications_marked_read", render(SnackbarText.NotificationsMarkedRead))
    }

    @Test
    fun aSwipedNotificationSaysSoAndTwoDifferentOnesBothShow() {
        assertEquals("snackbar_notification_marked_read", render(SnackbarText.NotificationMarkedRead("a")))
        assertEquals(2, setOf(SnackbarText.NotificationMarkedRead("a").key, SnackbarText.NotificationMarkedRead("b").key).size)
        assertTrue(SnackbarText.NotificationMarkedRead("a").key != SnackbarText.NotificationsMarkedRead.key)
    }

    @Test
    fun relationMessagesAboutDifferentTargetsAreDifferentMessages() {

        val a = SnackbarText.RelationChanged(RelationSubject.User, Relation.Follow, true, "a").key
        val b = SnackbarText.RelationChanged(RelationSubject.User, Relation.Follow, true, "b").key
        val c = SnackbarText.RelationChanged(RelationSubject.Tag, Relation.Follow, true, "a").key
        assertEquals(3, setOf(a, b, c).size)
    }

    @Test
    fun theButtonsAreRetryUndoAndShow() {
        assertEquals("snackbar_action_retry", names.getValue(SnackbarActionLabel.Retry.labelRes))
        assertEquals("snackbar_action_undo", names.getValue(SnackbarActionLabel.Undo.labelRes))
        assertEquals("snackbar_action_show", names.getValue(SnackbarActionLabel.Show.labelRes))
        assertTrue(SnackbarActionLabel.entries.all { it.labelRes != 0 })
    }

    @Test
    fun aDeletedDraftSaysSoWithoutItsTextOrName() {
        assertEquals("snackbar_draft_deleted", render(SnackbarText.DraftDeleted("comment:ala-ma-kota")))
    }

    @Test
    fun aHiddenPostSaysSoWithoutItsSlug() {
        assertEquals("snackbar_post_hidden", render(SnackbarText.PostHidden("ala-ma-kota")))
    }
}
