package pl.hejtownik.android.tinder

import androidx.navigation3.runtime.NavKey
import pl.hejtownik.android.R
import pl.hejtownik.android.nav.DrawerTarget
import pl.hejtownik.android.nav.MainBackStack
import pl.hejtownik.android.nav.MainDestination
import pl.hejtownik.android.nav.MainDrawer
import pl.hejtownik.android.nav.TinderMyWordsPage
import pl.hejtownik.android.nav.TinderPage
import pl.hejtownik.android.nav.drawerSections
import pl.hejtownik.android.nav.drawerSectionsFor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TinderNavigationTest {

    private fun targets(tinder: Boolean) = drawerSectionsFor(moderator = false, tinder = tinder).flatMap { it.entries }.map { it.target }

    @Test
    fun theEntryIsNotThereByDefaultAndTheStaticDrawerStaysAsItWas() {
        assertFalse(DrawerTarget.Tinder in targets(tinder = false))
        assertEquals(drawerSections, drawerSectionsFor(moderator = false, gift = false, tinder = false))
        assertFalse(drawerSections.flatMap { it.entries }.any { it.target == DrawerTarget.Tinder })
    }

    @Test
    fun whenOnTheEntryIsRightUnderFilmy() {
        val discover = drawerSectionsFor(moderator = false, tinder = true).first { it.title == R.string.drawer_section_discover }.entries.map { it.target }
        assertEquals(discover.indexOf(DrawerTarget.Videos) + 1, discover.indexOf(DrawerTarget.Tinder))
        assertEquals(R.string.drawer_tinder, drawerSectionsFor(moderator = false, tinder = true).flatMap { it.entries }.first { it.target == DrawerTarget.Tinder }.label)
    }

    @Test
    fun theEntryIsOfferedOnlyToALoggedInPersonWhoSwitchedItOn() {
        assertTrue(tinderInDrawer(enabled = true, loggedIn = true))
        assertFalse(tinderInDrawer(enabled = true, loggedIn = false), "a guest has no conversations")
        assertFalse(tinderInDrawer(enabled = false, loggedIn = true))
        assertFalse(tinderInDrawer(enabled = false, loggedIn = false))
    }

    @Test
    fun selectingItPushesThePageOnTopOfTheTabOnceAndAsksNothingOfTheFeed() {
        val stack = mutableListOf<NavKey>(MainDestination.Feed)
        assertNull(MainDrawer.select(stack, DrawerTarget.Tinder))
        assertEquals(listOf<NavKey>(MainDestination.Feed, TinderPage), stack)
        assertFalse(MainBackStack.openTinder(stack), "a double tap is one entry")
        assertEquals(2, stack.size)
    }

    @Test
    fun theWordsPageIsPushedOnceOnTopOfWhateverIsShowing() {
        val stack = mutableListOf<NavKey>(MainDestination.Feed, TinderPage)
        assertTrue(MainBackStack.openTinderMyWords(stack))
        assertEquals(listOf<NavKey>(MainDestination.Feed, TinderPage, TinderMyWordsPage), stack)
        assertFalse(MainBackStack.openTinderMyWords(stack), "a double tap is one entry")
    }
}
