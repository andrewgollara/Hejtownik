package pl.hejtownik.android.editor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DraftRowsTest {

    private fun draft(key: String, text: String, at: Long) = StoredDraft(key, text, at)

    @Test
    fun everyKindOfDraftBecomesARowWithItsPost() {
        val rows = draftRows(
            listOf(
                draft(POST_DRAFT_KEY, "Nowy wpis o kotach", 10),
                draft(commentDraftKey("ala-ma-kota"), "Zgadzam się", 20),
                draft(postEditDraftKey("moj-wpis"), "Poprawiony tekst", 30),
            ),
        )
        assertEquals(listOf(DraftKind.PostEdit, DraftKind.Comment, DraftKind.NewPost), rows.map { it.kind }, "newest first")
        assertEquals(listOf("moj-wpis", "ala-ma-kota", null), rows.map { it.slug })
        assertEquals(listOf("Poprawiony tekst", "Zgadzam się", "Nowy wpis o kotach"), rows.map { it.preview })
        assertEquals(listOf(30L, 20L, 10L), rows.map { it.writtenAt })
    }

    @Test
    fun theNewestRowComesFirstAndEqualTimesKeepAFixedOrder() {
        val rows = draftRows(
            listOf(
                draft(commentDraftKey("b"), "x", 5),
                draft(commentDraftKey("a"), "x", 5),
                draft(commentDraftKey("c"), "x", 9),
                draft(commentDraftKey("d"), "x", 1),
            ),
        )
        assertEquals(listOf("comment:c", "comment:a", "comment:b", "comment:d"), rows.map { it.id })
    }

    @Test
    fun thePreviewIsTheFirstLineThatHasWordsAndIsCut() {
        assertEquals("Pierwsza linia", draftPreview("\n  \n  Pierwsza linia  \ndruga"))
        assertEquals("", draftPreview("  \n "))
        assertEquals(160, draftPreview("a".repeat(500)).length)
    }

    @Test
    fun theTextAndTheTitleOfOneEditAreOneRowRemovedTogether() {
        val rows = draftRows(
            listOf(
                draft(postEditDraftKey("link"), "Treść", 10),
                draft(postEditTitleKey("link"), "Nowy tytuł", 40),
            ),
        )
        val row = rows.single()
        assertEquals(DraftKind.PostEdit, row.kind)
        assertEquals("Treść", row.preview)
        assertEquals(40L, row.writtenAt, "the later of the two writes")
        assertEquals(listOf(postEditDraftKey("link"), postEditTitleKey("link")), row.keys)
    }

    @Test
    fun aTitleEditedWithoutTextStandsOnItsOwn() {
        val row = draftRows(listOf(draft(postEditTitleKey("link"), "Tylko tytuł", 7))).single()
        assertEquals(DraftKind.PostEdit, row.kind)
        assertEquals("link", row.slug)
        assertEquals("Tylko tytuł", row.preview)
        assertEquals(listOf(postEditTitleKey("link")), row.keys)
        assertEquals(postEditDraftKey("link"), row.id)
    }

    @Test
    fun aKeyOfNoKnownKindOrWithoutAPostMakesNoRow() {
        val rows = draftRows(listOf(draft("something", "x", 1), draft("comment:", "x", 2), draft("post-edit:", "x", 3), draft("post-edit-title:", "x", 4)))
        assertTrue(rows.isEmpty())
    }

    @Test
    fun aSlugIsReadAsWordsWithoutAskingTheNetwork() {
        assertEquals("Ala ma kota", readableSlug("ala-ma-kota"))
        assertEquals("Łódź jest piękna 123", readableSlug("łódź-jest-piękna-123"))
        assertEquals("", readableSlug("-"))
    }

    @Test
    fun theInMemoryStoreListsWhatItKeepsWithItsWriteTimeAndRestoresWithTheOldOne() {
        var now = 100L
        val store = InMemoryDraftPersistence { now }
        store.save(commentDraftKey("a"), "tekst")
        now = 200L
        store.save(POST_DRAFT_KEY, "wpis")
        assertEquals(setOf(StoredDraft("comment:a", "tekst", 100L), StoredDraft("post", "wpis", 200L)), store.entries().toSet())
        store.clear(commentDraftKey("a"))
        store.restore(commentDraftKey("a"), "tekst", 100L)
        assertEquals(100L, store.entries().single { it.key == "comment:a" }.writtenAt)
        store.clearAll()
        assertTrue(store.entries().isEmpty())
        assertNull(store.load(POST_DRAFT_KEY))
    }

    @Test
    fun everySlotOfANewPostIsItsOwnRowWithItsSlotAndAllItsKeys() {
        val rows = draftRows(
            listOf(
                draft(postDraftKey("1"), "Pierwszy wpis\ndruga linia", 10),
                draft(postDraftKey("2"), "Drugi wpis", 30),
                draft(postDraftTitleKey("2"), "Tytuł", 20),
                draft(postDraftFlagsKey("2"), "link", 40),
                draft(postDraftLinkKey("3"), "https://example.org", 5),
                draft(postDraftTitleKey("3"), "Sam tytuł", 6),
                draft(postDraftFlagsKey("4"), "nsfw", 99),
                draft("post:title", "stary tytuł", 99),
            ),
        )
        assertEquals(listOf("post:2", "post:1", "post:3"), rows.map { it.id })
        assertEquals(listOf("2", "1", "3"), rows.map { it.postSlot })
        assertEquals(listOf("Drugi wpis", "Pierwszy wpis", "Sam tytuł"), rows.map { it.preview }, "the first line of the text, else the title, else the address")
        assertEquals(setOf("post:2", "post:2:title", "post:2:flags"), rows[0].keys.toSet())
        assertEquals(40L, rows[0].writtenAt)
        assertTrue(rows.all { it.kind == DraftKind.NewPost })
    }

    @Test
    fun theOldSingleDraftStaysARowUntilItIsMovedAndHasNoSlot() {
        val row = draftRows(listOf(draft(POST_DRAFT_KEY, "Stary", 1))).single()
        assertNull(row.postSlot)
        assertNull(draftRows(listOf(draft(commentDraftKey("a"), "x", 1))).single().postSlot)
    }
}
