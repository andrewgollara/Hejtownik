package pl.hejtownik.android.messages

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DraftStoreTest {
    @Test
    fun aDraftIsTakenOnceAndForgotten() {
        val store = DraftStore()
        store.put("c1", "tekst")
        assertEquals("tekst", store.take("c1"))
        assertNull(store.take("c1"))
    }

    @Test
    fun theNewestDraftOfAConversationWinsAndTheStoreIsBounded() {
        val store = DraftStore()
        store.put("c1", "a")
        store.put("c1", "b")
        assertEquals("b", store.take("c1"))
        for (i in 1..50) store.put("c$i", "x$i")
        assertNull(store.take("c1"), "the oldest are dropped past the bound")
        assertEquals("x50", store.take("c50"))
    }

    @Test
    fun aLongDraftIsCappedLikeTheComposer() {
        val store = DraftStore()
        store.put("c1", "a".repeat(50_000))
        assertEquals(10_000, store.take("c1")!!.length)
    }

    @Test
    fun clearForgetsEverything() {
        val store = DraftStore()
        store.put("c1", "a")
        store.put("c2", "b")
        store.clear()
        assertNull(store.take("c1"))
        assertNull(store.take("c2"))
    }
}
