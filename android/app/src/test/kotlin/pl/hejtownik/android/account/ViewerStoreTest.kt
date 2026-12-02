package pl.hejtownik.android.account

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ViewerStoreTest {

    private val store = ViewerStore()

    @Test
    fun nobodyIsTheViewerUntilTheAccountHasAnswered() {
        assertNull(store.username.value)
        assertFalse(store.isViewer("kasia"))
        assertFalse(store.isViewer(""))
    }

    @Test
    fun theNameTheAccountGaveIsTheViewer() {
        store.set("kasia")
        assertEquals("kasia", store.username.value)
        assertTrue(store.isViewer("kasia"))
        assertFalse(store.isViewer("jan"))
    }

    @Test
    fun aNameIsComparedWithoutRegardToCase() {

        store.set("Kasia_K")
        assertTrue(store.isViewer("kasia_k"))
        assertTrue(store.isViewer("KASIA_K"))
        assertFalse(store.isViewer("kasia_k2"))
    }

    @Test
    fun aNameThatOnlyContainsTheViewersNameIsNotTheViewer() {
        store.set("kasia")
        assertFalse(store.isViewer("kasia2"))
        assertFalse(store.isViewer("xkasia"))
        assertFalse(store.isViewer("kasi"))
    }

    @Test
    fun aBlankNameIsNoName() {
        store.set("kasia")
        store.set("   ")
        assertNull(store.username.value)
        assertFalse(store.isViewer(""), "an empty name must not match 'nobody'")
    }

    @Test
    fun settingNullForgetsTheViewer() {
        store.set("kasia")
        store.set(null)
        assertNull(store.username.value)
        assertFalse(store.isViewer("kasia"))
    }
}
