package pl.hejtownik.android.moderation

import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.detail.toCommentTree
import pl.hejtownik.android.detail.toPostDetailUi
import pl.hejtownik.android.feed.FeedStrings
import pl.hejtownik.android.feed.MaskReason
import pl.hejtownik.android.feed.TestRelativeTimeStrings
import pl.hejtownik.android.feed.TestNow
import pl.hejtownik.android.feed.testPost
import pl.hejtownik.android.feed.toFeedItem
import pl.hejtownik.android.profile.toViewerAccount
import pl.hejtownik.android.settings.BannerSource
import pl.hejtownik.android.ui.drawerHeaderState
import pl.hejtownik.core.model.Account
import pl.hejtownik.core.model.Comment
import pl.hejtownik.core.model.ModeratorLevel
import pl.hejtownik.core.model.PendingReports
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.model.UserSummary
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class ModeratorFoundationTest {

    private val labels = object : ModerationLabels {
        override fun reports(count: Int) = "$count zgl"
        override val automoderator = "AutoModerator"
        override fun inComments(count: Int) = "$count w kom"
        override fun deleted(by: String?, reason: String?) = "Usuniete przez ${by ?: "?"}: ${reason ?: ""}"
    }

    private fun strings(level: ModeratorLevel) = object : FeedStrings, pl.hejtownik.android.feed.RelativeTimeStrings by TestRelativeTimeStrings {
        override fun maskReason(reason: MaskReason) = "x"
        override fun withCurrency(amount: String) = amount
        override val moderation: ModerationLabels? get() = ModerationGate.labelsFor(level) { labels }
    }

    private val reported: Post = testPost().copy(
        pendingReports = PendingReports(pending = 3, reasons = listOf("spam-flood"), automoderator = true, commentsPending = 2),
        status = "deleted",
        deletedBy = "mod",
        deletedReason = "spam",
    )

    private fun card(level: ModeratorLevel) = reported.toFeedItem(TestNow, ZoneId.of("Europe/Warsaw"), strings(level)).card

    @Test
    fun gateOpensFromTheLowestModeratorRank() {
        assertFalse(ModerationGate.allows(ModeratorLevel.User))
        assertTrue(ModerationGate.allows(ModeratorLevel.Moderator1))
        assertTrue(ModerationGate.allows(ModeratorLevel.Admin))
        assertNull(ModerationGate.labelsFor(ModeratorLevel.User) { error("labels must not even be built") })
    }

    @Test
    fun aNormalUserSeesNoModerationElementOnACard() {
        val c = card(ModeratorLevel.User)
        assertNull(c.moderationNote)
        assertNull(c.deletedNotice)
    }

    @Test
    fun aModeratorSeesTheBadgeWithAutoModeratorAndTheDeletedBanner() {
        val c = card(ModeratorLevel.Moderator1)
        assertEquals("3 zgl · 2 w kom · AutoModerator", c.moderationNote)
        assertEquals("Usuniete przez mod: spam", c.deletedNotice)
    }

    @Test
    fun noPendingReportsNoBadge() {
        val post = testPost().copy(pendingReports = PendingReports(pending = 0))
        assertNull(post.toFeedItem(TestNow, ZoneId.of("Europe/Warsaw"), strings(ModeratorLevel.Admin)).card.moderationNote)
        assertNull(testPost().toFeedItem(TestNow, ZoneId.of("Europe/Warsaw"), strings(ModeratorLevel.Admin)).card.moderationNote)
    }

    @Test
    fun thePostScreenFollowsTheSameGate() {
        val zone = ZoneId.of("Europe/Warsaw")
        val user = reported.toPostDetailUi(TestNow, zone, strings(ModeratorLevel.User))
        assertNull(user.moderationNote)
        assertNull(user.deletedNotice)
        val mod = reported.toPostDetailUi(TestNow, zone, strings(ModeratorLevel.Moderator))
        assertEquals("3 zgl · 2 w kom · AutoModerator", mod.moderationNote)
        assertEquals("Usuniete przez mod: spam", mod.deletedNotice)
    }

    @Test
    fun commentsFollowTheSameGateAndShowNoCommentsPendingCounter() {
        val comment = Comment(
            uuid = "c1",
            author = UserSummary(username = "a"),
            createdAt = Instant.parse("2026-10-04T10:00:00+02:00"),
            status = "deleted",
            deletedBy = "mod",
            pendingReports = PendingReports(pending = 1, commentsPending = 9),
        )
        val zone = ZoneId.of("Europe/Warsaw")
        val plain = listOf(comment).toCommentTree(TestNow, zone, TestRelativeTimeStrings, mutableSetOf()).single()
        assertNull(plain.moderationNote)
        assertNull(plain.deletedNotice)
        val seen = listOf(comment).toCommentTree(TestNow, zone, TestRelativeTimeStrings, mutableSetOf(), moderation = labels).single()
        assertEquals("1 zgl", seen.moderationNote)
        assertEquals("Usuniete przez mod: ", seen.deletedNotice)
    }

    @Test
    fun theViewerStoreHoldsTheLevelForTheSessionOnly() {
        val store = ViewerStore()
        assertEquals(ModeratorLevel.User, store.moderatorLevel.value)
        store.setAccount(Account(username = "mod", roles = listOf("ROLE_USER", "ROLE_MODERATOR_1")).toViewerAccount())
        assertEquals(ModeratorLevel.Moderator1, store.moderatorLevel.value)
        store.set(null)
        assertEquals(ModeratorLevel.User, store.moderatorLevel.value, "logging out forgets the role")
    }

    @Test
    fun aForbiddenAnswerHidesTheFeaturesAgainUntilTheViewerChanges() {
        val store = ViewerStore()
        store.setAccount(Account(username = "mod", roles = listOf("ROLE_MODERATOR")).toViewerAccount())
        store.revokeModerator()
        assertEquals(ModeratorLevel.User, store.moderatorLevel.value)
        store.setAccount(Account(username = "mod", roles = listOf("ROLE_MODERATOR")).toViewerAccount())
        assertEquals(ModeratorLevel.User, store.moderatorLevel.value, "the next poll does not bring it back")
        store.setAccount(Account(username = "other", roles = listOf("ROLE_MODERATOR")).toViewerAccount())
        assertEquals(ModeratorLevel.Moderator, store.moderatorLevel.value, "another account starts clean")
    }

    @Test
    fun theDrawerChipExistsOnlyForModerators() {
        val normal = Account(username = "kasia", roles = listOf("ROLE_USER")).toViewerAccount()
        val mod = Account(username = "mod", roles = listOf("ROLE_MODERATOR_1")).toViewerAccount()
        assertFalse(drawerHeaderState(normal, BannerSource.Default).moderator)
        assertFalse(drawerHeaderState(null, BannerSource.Default).moderator)
        assertTrue(drawerHeaderState(mod, BannerSource.Default).moderator)
    }

    @Test
    fun aModeratorAccountOnTheWireBecomesALevel() {
        val account = pl.hejtownik.core.api.HejtoJson.default.decodeFromString(Account.serializer(), """{"username":"m","roles":["ROLE_MODERATOR_1"]}""")
        assertEquals(ModeratorLevel.Moderator1, account.toViewerAccount().moderatorLevel)
        assertEquals(ModeratorLevel.User, Account(username = "m").toViewerAccount().moderatorLevel)
    }
}
