package pl.hejtownik.core.model

import pl.hejtownik.core.api.HejtoJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ModeratorModelTest {
    private val json = HejtoJson.default

    private fun account(extra: String) = json.decodeFromString(Account.serializer(), """{"username":"u"$extra}""")

    private val postBase = """"slug":"s","uuid":"1","author":{"username":"a"},"created_at":"2026-11-01T10:00:00+01:00""""

    @Test
    fun hierarchyAndHasAtLeast() {
        assertTrue(ModeratorLevel.Admin.hasAtLeast(ModeratorLevel.Moderator))
        assertTrue(ModeratorLevel.Moderator1.hasAtLeast(ModeratorLevel.Moderator1))
        assertFalse(ModeratorLevel.Moderator1.hasAtLeast(ModeratorLevel.Moderator))
        assertFalse(ModeratorLevel.User.isModerator)
        assertTrue(ModeratorLevel.Moderator1.isModerator)
    }

    @Test
    fun highestRankOfTheListWinsAndUnknownIsUser() {
        assertEquals(ModeratorLevel.Moderator, ModeratorLevel.fromRoles(listOf("ROLE_USER", "ROLE_MODERATOR", "ROLE_MODERATOR_1")))
        assertEquals(ModeratorLevel.Admin, ModeratorLevel.fromRoles(listOf(" role_admin ")))
        assertEquals(ModeratorLevel.User, ModeratorLevel.fromRoles(listOf("ROLE_WIZARD", "")))
        assertEquals(ModeratorLevel.User, ModeratorLevel.fromRoles(emptyList()))
    }

    @Test
    fun accountRolesAreReadLeniently() {
        assertEquals(ModeratorLevel.Moderator1, account(""","roles":["ROLE_USER","ROLE_MODERATOR_1"]""").moderatorLevel)
        assertEquals(ModeratorLevel.Moderator, account(""","roles":{"0":"ROLE_MODERATOR"}""").moderatorLevel)
        assertEquals(ModeratorLevel.Admin, account(""","roles":"ROLE_ADMIN"""").moderatorLevel)
        assertEquals(ModeratorLevel.User, account(""","roles":[]""").moderatorLevel)
        assertEquals(ModeratorLevel.User, account(""","roles":{}""").moderatorLevel)
        assertEquals(ModeratorLevel.User, account(""","roles":null""").moderatorLevel)
        assertEquals(ModeratorLevel.User, account(""","roles":7""").moderatorLevel)
        assertEquals(ModeratorLevel.User, account(""","roles":[{"x":1}]""").moderatorLevel)
        assertEquals(ModeratorLevel.User, account("").moderatorLevel)
    }

    @Test
    fun postWithoutModeratorFieldsDecodesAsBefore() {
        val post = json.decodeFromString(Post.serializer(), "{$postBase}")
        assertNull(post.pendingReports)
        assertNull(post.moderatorNote)
        assertNull(post.stickyNote)
        assertNull(post.status)
        assertNull(post.deletion)
        assertFalse(post.isDeleted)
    }

    @Test
    fun postWithPendingReportsAndDeletion() {
        val post = json.decodeFromString(
            Post.serializer(),
            """{$postBase,"status":"deleted","deleted_by":{"username":"mod"},"deleted_reason":"spam","moderator_note":"n",
              "pending_reports":{"pending":3,"reasons":["spam-flood","other"],"automoderator":true,"comments_pending":2}}""",
        )
        assertEquals(3, post.pendingReports?.pendingCount)
        assertEquals(listOf("spam-flood", "other"), post.pendingReports?.reasons)
        assertTrue(post.pendingReports!!.automoderator)
        assertEquals(2, post.pendingReports?.commentsPendingCount)
        assertEquals(DeletionInfo("mod", "spam"), post.deletion)
        assertEquals("n", post.moderatorNote)
    }

    @Test
    fun deletedByAsPlainStringAndOddValuesNeverFailThePost() {
        val a = json.decodeFromString(Post.serializer(), """{$postBase,"status":"deleted","deleted_by":"mod"}""")
        assertEquals("mod", a.deletion?.by)
        val b = json.decodeFromString(Post.serializer(), """{$postBase,"pending_reports":[],"deleted_by":[],"moderator_note":{},"status":5}""")
        assertNull(b.pendingReports)
        assertNull(b.deletedBy)
        val c = json.decodeFromString(Post.serializer(), """{$postBase,"pending_reports":{"pending":"x","reasons":{}}}""")
        assertEquals(0, c.pendingReports?.pendingCount)
        assertFalse(c.pendingReports!!.hasAny)
    }

    @Test
    fun commentModeratorFields() {
        val c = json.decodeFromString(
            Comment.serializer(),
            """{"uuid":"c","author":{"username":"a"},"created_at":"2026-11-01T10:00:00+01:00","status":"deleted","deleted_by":"mod",
              "num_reports":4,"is_reported":true,"pending_reports":{"pending":1,"automoderator":false}}""",
        )
        assertEquals(DeletionInfo("mod", null), c.deletion)
        assertEquals(1, c.pendingReports?.pendingCount)
        assertEquals(4, c.numReports)
        assertTrue(c.isReported)
        val plain = json.decodeFromString(Comment.serializer(), """{"uuid":"c","author":{"username":"a"},"created_at":"2026-11-01T10:00:00+01:00"}""")
        assertNull(plain.deletion)
        assertNull(plain.pendingReports)
    }

    @Test
    fun moderationTypesPrintNoText() {
        assertFalse(DeletionInfo("someone", "secret reason").toString().contains("secret"))
    }
}
