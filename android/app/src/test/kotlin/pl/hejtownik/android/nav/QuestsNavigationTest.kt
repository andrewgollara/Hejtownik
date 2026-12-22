package pl.hejtownik.android.nav

import androidx.navigation3.runtime.NavKey
import pl.hejtownik.android.R
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class QuestsNavigationTest {

    @Test
    fun theDrawerListsWyzwaniaInMojeForEveryone() {
        val my = drawerSections.first { it.title == R.string.drawer_section_my }
        val entry = my.entries.single { it.target == DrawerTarget.Quests }
        assertEquals(R.string.drawer_quests, entry.label)
        assertEquals(DrawerIcon.Quests, entry.icon)
        assertTrue(DrawerTarget.Quests in drawerSectionsFor(moderator = false).flatMap { it.entries }.map { it.target })
        assertTrue(my.entries.indexOfFirst { it.target == DrawerTarget.Quests } > my.entries.indexOfFirst { it.target == DrawerTarget.Notifications })
    }

    @Test
    fun theEntryPushesTheQuestsPageOnceAndAsksNothingOfTheFeed() {
        val stack = mutableListOf<NavKey>(MainDestination.Feed)
        assertNull(MainDrawer.select(stack, DrawerTarget.Quests))
        assertEquals(listOf<NavKey>(MainDestination.Feed, QuestsPage), stack)
        MainDrawer.select(stack, DrawerTarget.Quests)
        assertEquals(2, stack.size, "a double tap pushes once")
    }

    @Test
    fun theGiveHelperIsPushedOnTopOfTheQuestsAndOnlyOnce() {
        val stack = mutableListOf<NavKey>(MainDestination.Feed, QuestsPage)
        assertTrue(MainBackStack.openGivePioruny(stack))
        assertFalse(MainBackStack.openGivePioruny(stack))
        assertEquals(listOf<NavKey>(MainDestination.Feed, QuestsPage, GivePiorunyPage), stack)
    }
}
