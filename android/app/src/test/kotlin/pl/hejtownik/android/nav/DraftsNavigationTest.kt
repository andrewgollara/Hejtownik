package pl.hejtownik.android.nav

import androidx.navigation3.runtime.NavKey
import pl.hejtownik.android.R
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DraftsNavigationTest {

    @Test
    fun theDrawerListsSzkiceInMojeLastForEveryone() {
        val my = drawerSections.first { it.title == R.string.drawer_section_my }
        val entry = my.entries.single { it.target == DrawerTarget.Drafts }
        assertEquals(R.string.drawer_drafts, entry.label)
        assertEquals(DrawerIcon.Drafts, entry.icon)
        assertEquals(DrawerTarget.Drafts, my.entries.last().target)
        assertTrue(DrawerTarget.Drafts in drawerSectionsFor(moderator = false).flatMap { it.entries }.map { it.target })
    }

    @Test
    fun theEntryPushesThePageOnceAndAsksNothingOfTheFeed() {
        val stack = mutableListOf<NavKey>(MainDestination.Feed)
        assertNull(MainDrawer.select(stack, DrawerTarget.Drafts))
        assertEquals(listOf<NavKey>(MainDestination.Feed, DraftsPage), stack)
        MainDrawer.select(stack, DrawerTarget.Drafts)
        assertEquals(2, stack.size, "a double tap pushes once")
    }

    @Test
    fun theBottomBarIsHiddenWhileTheDraftsAreOnTop() {
        assertFalse(MainBackStack.showsShellChrome(listOf(MainDestination.Feed, DraftsPage)))
    }

    @Test
    fun anEditorOpenedFromTheListSitsOnTopOfIt() {
        val stack = mutableListOf<NavKey>(MainDestination.Feed, DraftsPage)
        assertTrue(MainBackStack.openCompose(stack))
        assertEquals(listOf<NavKey>(MainDestination.Feed, DraftsPage, ComposePost), stack)
        stack.removeLast()
        assertTrue(MainBackStack.openEditPost(stack, "moj-wpis"))
        stack.removeLast()
        assertTrue(MainBackStack.openPost(stack, "ala-ma-kota"))
        assertEquals(DraftsPage, stack[1], "Back returns to the list")
    }

    @Test
    fun aSavedNewPostDraftOpensItsOwnEditorOnceAndASlotlessOneOpensNothing() {
        val stack = mutableListOf<NavKey>(MainDestination.Feed, DraftsPage)
        assertTrue(MainBackStack.openPostDraft(stack, "3"))
        assertEquals(ResumePostDraft("3"), stack.last())
        assertFalse(MainBackStack.openPostDraft(stack, "3"), "a double tap pushes once")
        assertFalse(MainBackStack.openPostDraft(stack, " "))
        assertFalse(MainBackStack.showsShellChrome(stack))
        stack.removeLast()
        assertTrue(MainBackStack.openPostDraft(stack, "4"))
        assertEquals(DraftsPage, stack[1], "Back returns to the list")
    }
}
