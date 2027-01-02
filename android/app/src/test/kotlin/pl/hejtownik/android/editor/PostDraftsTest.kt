package pl.hejtownik.android.editor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PostDraftsTest {
    private var now = 1_000L
    private val store = InMemoryDraftPersistence { now }
    private val drafts = PostDrafts(store)

    private fun fill(count: Int) {
        for (id in 1..count) store.save(postDraftKey(id.toString()), "szkic $id")
    }

    @Test
    fun theKeysOfASlotAreDistinctFromEveryOldKey() {
        assertEquals("post:3", postDraftKey("3"))
        assertEquals("post:3:title", postDraftTitleKey("3"))
        assertEquals("post:3:link", postDraftLinkKey("3"))
        assertEquals("post:3:flags", postDraftFlagsKey("3"))
        assertEquals("3", postDraftSlot("post:3"))
        assertEquals("3", postDraftSlot("post:3:title"))
        assertEquals("3", postDraftSlot("post:3:flags"))
        assertNull(postDraftSlot(POST_DRAFT_KEY))
        assertNull(postDraftSlot("post:title"))
        assertNull(postDraftSlot("post:link"))
        assertNull(postDraftSlot("post-edit:moj"))
        assertNull(postDraftSlot("comment:3"))
    }

    @Test
    fun theOldSingleDraftMovesIntoTheFirstSlotWithItsTitleLinkAndTime() {
        now = 5_000L
        store.save(POST_DRAFT_KEY, "stary wpis")
        store.save("post:title", "Stary tytuł")
        store.save("post:link", "https://example.org")
        now = 9_000L
        drafts.migrate()
        assertNull(store.load(POST_DRAFT_KEY))
        assertNull(store.load("post:title"))
        assertNull(store.load("post:link"))
        assertEquals("stary wpis", store.load(postDraftKey("1")))
        assertEquals("Stary tytuł", store.load(postDraftTitleKey("1")))
        assertEquals("https://example.org", store.load(postDraftLinkKey("1")))
        assertEquals(5_000L, store.entries().first { it.key == postDraftKey("1") }.writtenAt, "the old time is kept")
        assertEquals(listOf("1"), drafts.ids())
    }

    @Test
    fun aLinkPostThatHadOnlyATitleIsNotLost() {
        store.save("post:title", "Sam tytuł")
        drafts.migrate()
        assertEquals("Sam tytuł", store.load(postDraftTitleKey("1")))
        assertEquals(listOf("1"), drafts.ids())
    }

    @Test
    fun migratingAgainOrWithNothingOldChangesNothing() {
        drafts.migrate()
        assertTrue(store.entries().isEmpty())
        store.save(POST_DRAFT_KEY, "stary wpis")
        drafts.migrate()
        val once = store.entries()
        drafts.migrate()
        assertEquals(once, store.entries())
    }

    @Test
    fun theOldDraftGoesToTheFirstFreeSlotAndKeepsTheOthers() {
        store.save(postDraftKey("1"), "nowszy")
        store.save(POST_DRAFT_KEY, "stary wpis")
        drafts.migrate()
        assertEquals("nowszy", store.load(postDraftKey("1")))
        assertEquals("stary wpis", store.load(postDraftKey("2")))
        assertNull(store.load(POST_DRAFT_KEY))
    }

    @Test
    fun whenAllSlotsAreTakenTheOldDraftStaysWhereItIs() {
        fill(MAX_POST_DRAFTS)
        store.save(POST_DRAFT_KEY, "stary wpis")
        drafts.migrate()
        assertEquals("stary wpis", store.load(POST_DRAFT_KEY), "nothing is dropped")
        assertEquals(MAX_POST_DRAFTS, drafts.ids().size)
    }

    @Test
    fun theFreeSlotIsTheLowestUnusedAndThereAreTenAtMost() {
        assertEquals("1", drafts.freeId())
        fill(3)
        assertEquals("4", drafts.freeId())
        store.clear(postDraftKey("2"))
        assertEquals("2", drafts.freeId())
        assertFalse(drafts.isFull())
        fill(MAX_POST_DRAFTS)
        assertTrue(drafts.isFull())
        assertNull(drafts.freeId())
        assertEquals(10, MAX_POST_DRAFTS)
    }

    @Test
    fun aSlotThatHoldsOnlyATitleOrALinkCounts() {
        store.save(postDraftTitleKey("1"), "Tytuł")
        store.save(postDraftLinkKey("2"), "https://example.org")
        assertEquals(listOf("1", "2"), drafts.ids())
        assertEquals("3", drafts.freeId())
    }

    @Test
    fun clearingASlotRemovesItsKeysAndNoOtherDraft() {
        store.save(postDraftKey("1"), "jeden")
        store.save(postDraftTitleKey("1"), "Tytuł")
        store.save(postDraftFlagsKey("1"), "link")
        store.save(postDraftKey("2"), "dwa")
        store.save(commentDraftKey("slug"), "komentarz")
        drafts.clear("1")
        assertEquals(setOf("post:2", "comment:slug"), store.entries().map { it.key }.toSet())
    }

    @Test
    fun theFlagsRoundTripAndAnythingElseIsPlain() {
        assertEquals("", PostDraftFlags(link = false, nsfw = false).encode())
        assertEquals("link", PostDraftFlags(link = true, nsfw = false).encode())
        assertEquals("nsfw", PostDraftFlags(link = false, nsfw = true).encode())
        assertEquals(PostDraftFlags(link = true, nsfw = true), PostDraftFlags.decode("link,nsfw"))
        assertEquals(PostDraftFlags(link = false, nsfw = false), PostDraftFlags.decode(null))
        assertEquals(PostDraftFlags(link = false, nsfw = false), PostDraftFlags.decode("cokolwiek"))
    }

    @Test
    fun nowyWpisStartsBlankWithoutDraftsAndAsksWithAny() {
        assertEquals(NewPostEntry.Blank, drafts.entry())
        fill(1)
        assertEquals(NewPostEntry.Ask(count = 1, only = "1", full = false), drafts.entry())
        fill(3)
        assertEquals(NewPostEntry.Ask(count = 3, only = null, full = false), drafts.entry())
        fill(MAX_POST_DRAFTS)
        assertEquals(NewPostEntry.Ask(count = MAX_POST_DRAFTS, only = null, full = true), drafts.entry())
    }

    @Test
    fun theOldDraftIsCountedByTheQuestionToo() {
        store.save(POST_DRAFT_KEY, "stary wpis")
        assertEquals(NewPostEntry.Ask(count = 1, only = "1", full = false), drafts.entry())
    }

    @Test
    fun theTextOfADraftIsNeverInItsDescription() {
        val stored = StoredDraft("post:1", "tajny tekst", 5L)
        assertFalse("tajny" in stored.toString())
        val row = DraftRow("post:1", DraftKind.NewPost, null, "tajny tekst", 5L, listOf("post:1"))
        assertFalse("tajny" in row.toString())
    }

    @Test
    fun aMigratedLinkPostReopensAsALinkPost() {
        now = 5_000L
        store.save(POST_DRAFT_KEY, "opis")
        store.save("post:link", "https://example.org")
        drafts.migrate()
        assertEquals("link", store.load(postDraftFlagsKey("1")))
        assertEquals(PostDraftFlags(link = true, nsfw = false), PostDraftFlags.decode(store.load(postDraftFlagsKey("1"))))
    }

    @Test
    fun aPlainOldDraftGetsNoFlags() {
        store.save(POST_DRAFT_KEY, "opis")
        drafts.migrate()
        assertNull(store.load(postDraftFlagsKey("1")))
    }

    @Test
    fun migratingAfterAnInterruptionDoesNotCopyTheDraftIntoASecondSlot() {
        now = 5_000L
        store.save(POST_DRAFT_KEY, "stary wpis")
        store.save("post:title", "Stary tytuł")
        store.restore(postDraftKey("1"), "stary wpis", 5_000L)
        store.restore(postDraftTitleKey("1"), "Stary tytuł", 5_000L)
        drafts.migrate()
        assertEquals(listOf("1"), drafts.ids())
        assertNull(store.load(POST_DRAFT_KEY))
        assertNull(store.load("post:title"))
    }

    @Test
    fun aHalfCopiedSlotIsCompletedInsteadOfStartingAnother() {
        now = 5_000L
        store.save(POST_DRAFT_KEY, "stary wpis")
        store.save("post:title", "Stary tytuł")
        store.restore(postDraftKey("1"), "stary wpis", 5_000L)
        drafts.migrate()
        assertEquals(listOf("1"), drafts.ids())
        assertEquals("Stary tytuł", store.load(postDraftTitleKey("1")))
        assertNull(store.load(POST_DRAFT_KEY))
    }

    @Test
    fun aDifferentDraftInTheFirstSlotIsNotMistakenForTheCopy() {
        now = 5_000L
        store.save(POST_DRAFT_KEY, "stary wpis")
        store.restore(postDraftKey("1"), "inny wpis", 5_000L)
        drafts.migrate()
        assertEquals("inny wpis", store.load(postDraftKey("1")))
        assertEquals("stary wpis", store.load(postDraftKey("2")))
    }

    @Test
    fun aReservedSlotIsNotHandedOutAgainAndAReleasedOneIs() {
        assertEquals("1", drafts.freeId())
        assertTrue(drafts.reserve("1"))
        assertEquals("2", PostDrafts(store).freeId(), "another view of the same store sees the reservation")
        drafts.release("1")
        assertEquals("1", PostDrafts(store).freeId())
    }

    @Test
    fun aSlotHeldByAnotherOwnerCannotBeReservedOrReleased() {
        val other = PostDrafts(store)
        assertTrue(drafts.reserve("1"))
        assertTrue(drafts.reserve("1"), "the owner may ask again")
        assertFalse(other.reserve("1"))
        other.release("1")
        assertFalse(other.reserve("1"), "only the owner releases")
        drafts.release("1")
        assertTrue(other.reserve("1"))
    }

    @Test
    fun claimingTakesTheLowestSlotNobodyHoldsAndHoldsIt() {
        val other = PostDrafts(store)
        assertEquals("1", drafts.claim())
        assertEquals("2", other.claim())
        store.save(postDraftKey("3"), "szkic")
        assertEquals("4", drafts.claim())
    }

    @Test
    fun claimingWithNothingFreeGivesNothing() {
        for (id in 1..MAX_POST_DRAFTS) assertEquals(id.toString(), drafts.claim())
        assertNull(PostDrafts(store).claim())
    }

    @Test
    fun aSlotIsTakenByStoredKeysOrByAReservation() {
        assertFalse(drafts.isTaken("1"))
        store.save(postDraftTitleKey("1"), "Tytuł")
        assertTrue(PostDrafts(store).isTaken("1"))
        assertTrue(PostDrafts(store).isStored("1"))
        assertTrue(drafts.reserve("2"))
        assertTrue(PostDrafts(store).isTaken("2"))
        assertFalse(PostDrafts(store).isStored("2"))
    }

    @Test
    fun aReservationIsNotADraft() {
        drafts.reserve("1")
        assertEquals(emptyList(), drafts.ids())
        assertEquals(NewPostEntry.Blank, drafts.entry())
    }

    @Test
    fun reservationsOfOneStoreNeverTouchAnother() {
        drafts.reserve("1")
        assertEquals("1", PostDrafts(InMemoryDraftPersistence { now }).freeId())
    }

    @Test
    fun reservedSlotsCountTowardsTheCap() {
        for (id in 1..MAX_POST_DRAFTS) drafts.reserve(id.toString())
        assertNull(drafts.freeId())
    }
}
