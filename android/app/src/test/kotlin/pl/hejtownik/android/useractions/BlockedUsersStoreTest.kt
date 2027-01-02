package pl.hejtownik.android.useractions

import pl.hejtownik.android.interact.FailureReason
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.model.Comment
import pl.hejtownik.core.model.UserSummary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Instant

class BlockedUsersStoreTest {

    @Test
    fun namesAreComparedWithoutRegardToCaseAndBlanksAreIgnored() {
        val store = BlockedUsersStore()
        store.set("  Troll ", true)
        store.set(" ", true)
        assertTrue(store.isBlocked("troll"))
        assertTrue(store.isBlocked("TROLL"))
        assertFalse(store.isBlocked("other"))
        assertEquals(setOf("troll"), store.names.value)
        store.set("TROLL", false)
        assertFalse(store.isBlocked("troll"))
    }

    @Test
    fun clearForgetsEverything() {
        val store = BlockedUsersStore()
        store.set("a", true)
        store.set("b", true)
        store.clear()
        assertEquals(emptySet(), store.names.value)
    }

    @Test
    fun theListIsNotFullyLoadedUntilTheSyncSaysSoAndNeverForAnotherSession() {
        val store = BlockedUsersStore()
        assertFalse(store.fullyLoaded.value)
        val generation = store.generation
        store.markFullyLoadedIfCurrent(generation)
        assertTrue(store.fullyLoaded.value)
        store.clear()
        assertFalse(store.fullyLoaded.value, "another session starts unknown")
        store.markFullyLoadedIfCurrent(generation)
        assertFalse(store.fullyLoaded.value, "a late answer of the earlier session is dropped")
    }



    private fun comment(id: String, author: String, vararg replies: Comment) = Comment(
        uuid = id,
        author = UserSummary(username = author),
        createdAt = Instant.parse("2026-11-01T10:00:00Z"),
        replies = replies.toList(),
    )

    private val blockedTroll: (String) -> Boolean = { it.equals("troll", ignoreCase = true) }

    @Test
    fun aBlockedAuthorsCommentIsDropped() {
        val all = listOf(comment("1", "kasia"), comment("2", "Troll"), comment("3", "ola"))
        assertEquals(listOf("1", "3"), all.withoutAuthors(blockedTroll).map { it.uuid })
    }

    @Test
    fun theRepliesUnderADroppedCommentTakeItsPlace() {
        val all = listOf(comment("1", "troll", comment("1a", "kasia"), comment("1b", "troll", comment("1b1", "ola"))), comment("2", "kasia"))
        assertEquals(listOf("1a", "1b1", "2"), all.withoutAuthors(blockedTroll).map { it.uuid })
    }

    @Test
    fun aKeptCommentLosesBlockedRepliesOnly() {
        val all = listOf(comment("1", "kasia", comment("1a", "troll"), comment("1b", "ola")))
        val kept = all.withoutAuthors(blockedTroll).single()
        assertEquals(listOf("1b"), kept.replies.map { it.uuid })
    }

    @Test
    fun nothingIsCopiedWhenNobodyIsBlocked() {
        val all = listOf(comment("1", "kasia", comment("1a", "ola")))
        assertSame(all.single(), all.withoutAuthors { false }.single())
    }

    @Test
    fun aTowerOfRepliesDoesNotOverflowTheStack() {
        var tower = comment("leaf", "ola")
        repeat(5_000) { tower = comment("c$it", "kasia", tower) }

        assertEquals(1, listOf(tower).withoutAuthors(blockedTroll).size)
    }



    @Test
    fun aValidationRefusalCarriesTheFieldMessagesOrTheDetailButNeverABareStatus() {
        val withFields = ApiResult.Err(ApiError.Validation("HTTP 400", mapOf("content" to listOf("Za długa."), "other" to listOf("Zła."))))
        assertEquals("Za długa. Zła.", withFields.toRefusal().serverText)
        assertTrue(withFields.toRefusal().validation)
        assertEquals("Niepoprawna treść", ApiResult.Err(ApiError.Validation("Niepoprawna treść")).toRefusal().serverText)
        assertEquals("", ApiResult.Err(ApiError.Validation("HTTP 422")).toRefusal().serverText)
    }

    @Test
    fun otherRefusalsAreClassifiedByTheTypeAndCarryTheServersDetailBounded() {
        val forbidden = ApiResult.Err(ApiError.Forbidden, detail = "  Brak\n dostępu​  ").toRefusal()
        assertEquals(FailureReason.Forbidden, forbidden.reason)
        assertEquals("Brak dostępu", forbidden.serverText)
        assertEquals(FailureReason.Server, ApiResult.Err(ApiError.Server(503)).toRefusal().reason)
        assertEquals(FailureReason.RateLimited, ApiResult.Err(ApiError.RateLimited(null)).toRefusal().reason)
        assertTrue(ApiResult.Err(ApiError.NotFound).toRefusal().notFound)
        val long = ApiResult.Err(ApiError.Server(500), detail = "y".repeat(1_000)).toRefusal()
        assertTrue(long.serverText.length <= 201)
    }
}
