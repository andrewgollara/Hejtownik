package pl.hejtownik.android.nav

import androidx.navigation3.runtime.NavKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SharedPostNavigationTest {

    @Test
    fun aSharePushesItsEditorOnceAndAnotherShareGetsAnotherOne() {
        val stack = mutableListOf<NavKey>(MainDestination.Feed)
        assertTrue(MainBackStack.openSharedPost(stack, 7))
        assertEquals(listOf<NavKey>(MainDestination.Feed, ComposeShared(7)), stack)
        assertFalse(MainBackStack.openSharedPost(stack, 7), "the same share is not pushed twice")
        assertTrue(MainBackStack.openSharedPost(stack, 8), "a newer share gets an editor of its own")
        assertEquals(3, stack.size)
    }

    @Test
    fun theEditorSitsOnTopOfWhateverWasBeingWrittenAndBackReturnsToIt() {
        val stack = mutableListOf<NavKey>(MainDestination.Feed, ResumePostDraft("1"))
        assertTrue(MainBackStack.openSharedPost(stack, 3))
        assertEquals(ResumePostDraft("1"), stack[1])
        stack.removeLast()
        assertEquals(ResumePostDraft("1"), stack.last())
    }

    @Test
    fun theBottomBarIsHiddenWhileTheSharedEditorIsOnTop() {
        assertFalse(MainBackStack.showsShellChrome(listOf(MainDestination.Feed, ComposeShared(1))))
    }

    @Test
    fun theKeyCarriesOnlyANumberNeverTheSharedText() {
        assertEquals("ComposeShared(token=5)", ComposeShared(5).toString())
    }

    @Test
    fun aNewShareReplacesAnEditorWhoseShareWasNeverEdited() {
        val stack = mutableListOf<NavKey>(MainDestination.Feed, ComposeShared(7), PostDetail("a"))
        assertTrue(MainBackStack.openSharedPost(stack, 8, untouched = setOf(7)))
        assertEquals(listOf<NavKey>(MainDestination.Feed, PostDetail("a"), ComposeShared(8)), stack)
    }

    @Test
    fun anEditedSharedEditorStaysWhenAnotherShareArrives() {
        val stack = mutableListOf<NavKey>(MainDestination.Feed, ComposeShared(7))
        assertTrue(MainBackStack.openSharedPost(stack, 8, untouched = emptySet()))
        assertEquals(listOf<NavKey>(MainDestination.Feed, ComposeShared(7), ComposeShared(8)), stack)
    }

    @Test
    fun manySharesLeaveAtMostOneUntouchedEditorOnTheStack() {
        val stack = mutableListOf<NavKey>(MainDestination.Feed)
        val untouched = mutableSetOf<Int>()
        for (token in 1..20) {
            MainBackStack.openSharedPost(stack, token, untouched.toSet())
            untouched += token
        }
        assertEquals(1, stack.count { it is ComposeShared })
        assertEquals(ComposeShared(20), stack.last())
    }
}
