package pl.hejtownik.android.editor

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class PreferencesDraftListingTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val store = PreferencesDraftPersistence(context)

    @Test
    fun theListingHasTheKeysTheirTextAndTheTimeTheyWereWritten() {
        store.restore(commentDraftKey("a"), "tekst a", 1_000L)
        store.save(POST_DRAFT_KEY, "wpis")
        val listed = store.entries().associateBy { it.key }
        assertEquals(setOf("comment:a", "post"), listed.keys, "the stamps are no drafts")
        assertEquals("tekst a", listed.getValue("comment:a").text)
        assertEquals(1_000L, listed.getValue("comment:a").writtenAt)
        assertTrue(listed.getValue("post").writtenAt > 1_000L)
    }

    @Test
    fun listingChangesNothingThatIsStored() {
        store.save(commentDraftKey("a"), "tekst")
        val before = store.entries()
        store.entries()
        assertEquals(before, store.entries())
        assertEquals("tekst", store.load(commentDraftKey("a")))
    }

    @Test
    fun aClearedDraftIsGoneFromTheListingWithItsTime() {
        store.save(commentDraftKey("a"), "tekst")
        store.clear(commentDraftKey("a"))
        assertTrue(store.entries().isEmpty())
        store.save(commentDraftKey("b"), "x")
        store.clearAll()
        assertTrue(store.entries().isEmpty())
    }

    @Test
    fun neverMoreThanTheCapAreKeptAndTheOldestGoFirst() {
        for (i in 1..MAX_DRAFTS) store.restore(commentDraftKey("p$i"), "t$i", i.toLong())
        assertEquals(MAX_DRAFTS, store.entries().size)
        store.save(commentDraftKey("nowy"), "nowy")
        val keys = store.entries().map { it.key }.toSet()
        assertEquals(MAX_DRAFTS, keys.size)
        assertTrue(commentDraftKey("nowy") in keys)
        assertTrue(commentDraftKey("p1") !in keys, "the oldest was dropped")
    }

    @Test
    fun aRestoredDraftThatIsOlderThanAllOfAFullSetIsNotKept() {
        for (i in 1..MAX_DRAFTS) store.restore(commentDraftKey("p$i"), "t$i", 1_000L + i)
        store.restore(commentDraftKey("stary"), "stary", 5L)
        assertEquals(MAX_DRAFTS, store.entries().size)
        assertNull(store.load(commentDraftKey("stary")))
    }

    @Test
    fun aRestoredDraftTakesTheSlotOfTheOldestWhenItIsNewer() {
        for (i in 1..MAX_DRAFTS) store.restore(commentDraftKey("p$i"), "t$i", 1_000L + i)
        store.restore(commentDraftKey("nowszy"), "nowszy", 9_000L)
        assertEquals(MAX_DRAFTS, store.entries().size)
        assertEquals("nowszy", store.load(commentDraftKey("nowszy")))
        assertNull(store.load(commentDraftKey("p1")))
    }

    @Test
    fun theDraftsOfNewPostsAreNeverDroppedToMakeRoomAndDoNotCountAgainstTheCap() {
        store.restore(postDraftKey("1"), "pierwszy", 1L)
        for (i in 1..MAX_DRAFTS) store.restore(commentDraftKey("p$i"), "t$i", 1_000L + i)
        store.save(commentDraftKey("nowy"), "nowy")
        assertEquals("pierwszy", store.load(postDraftKey("1")), "the oldest draft is a post draft and it stays")
        assertEquals(MAX_DRAFTS, store.entries().count { it.key.startsWith("comment:") })
        for (id in 1..MAX_POST_DRAFTS) store.save(postDraftKey(id.toString()), "szkic $id")
        assertEquals(MAX_POST_DRAFTS, PostDrafts(store).ids().size)
        assertEquals(MAX_DRAFTS, store.entries().count { it.key.startsWith("comment:") }, "writing post drafts drops no comment draft")
    }

    @Test
    fun theOldSingleDraftMovesIntoASlotWithItsOldTime() {
        store.restore(POST_DRAFT_KEY, "stary", 7L)
        PostDrafts(store).migrate()
        assertNull(store.load(POST_DRAFT_KEY))
        assertEquals(StoredDraft("post:1", "stary", 7L), store.entries().single())
    }
}
