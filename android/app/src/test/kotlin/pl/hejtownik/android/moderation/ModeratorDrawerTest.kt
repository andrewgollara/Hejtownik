package pl.hejtownik.android.moderation

import androidx.navigation3.runtime.NavKey
import pl.hejtownik.android.nav.CommandCenterPage
import pl.hejtownik.android.nav.DrawerTarget
import pl.hejtownik.android.nav.MainBackStack
import pl.hejtownik.android.nav.MainDrawer
import pl.hejtownik.android.nav.ReportsPage
import pl.hejtownik.android.nav.drawerSections
import pl.hejtownik.android.nav.drawerSectionsFor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ModeratorDrawerTest {
    @Test
    fun theDrawerEntryExistsOnlyForModerators() {
        assertEquals(drawerSections, drawerSectionsFor(moderator = false), "no extra section for a normal user or a guest")
        assertTrue(drawerSectionsFor(moderator = true).flatMap { it.entries }.any { it.target == DrawerTarget.Reports })
        assertFalse(drawerSections.flatMap { it.entries }.any { it.target == DrawerTarget.Reports })
        val stack = mutableListOf<NavKey>()
        MainDrawer.select(stack, DrawerTarget.Reports)
        assertEquals(listOf<NavKey>(ReportsPage), stack)
    }

    @Test
    fun theCommandCenterIsTheFirstModerationEntryAndNeverListedForAUser() {
        val moderation = drawerSectionsFor(moderator = true).last()
        assertEquals(listOf(DrawerTarget.CommandCenter, DrawerTarget.Reports), moderation.entries.map { it.target })
        assertFalse(drawerSectionsFor(moderator = false).flatMap { it.entries }.any { it.target == DrawerTarget.CommandCenter })
        assertFalse(drawerSections.flatMap { it.entries }.any { it.target == DrawerTarget.CommandCenter })
        val stack = mutableListOf<NavKey>()
        MainDrawer.select(stack, DrawerTarget.CommandCenter)
        assertEquals(listOf<NavKey>(CommandCenterPage), stack)
        assertFalse(MainBackStack.openCommandCenter(stack), "a double tap pushes it once")
        assertEquals(listOf<NavKey>(CommandCenterPage), stack)
    }

    @Test
    fun theRoleLossPopsTheCommandCenterOnlyWhileItIsTheTopPage() {
        val stack = mutableListOf<NavKey>(CommandCenterPage)
        assertTrue(MainBackStack.leaveCommandCenter(stack))
        assertEquals(emptyList<NavKey>(), stack)
        assertFalse(MainBackStack.leaveCommandCenter(stack), "a second pop, next to a back press that already left, takes nothing")
        val other = mutableListOf<NavKey>(CommandCenterPage, ReportsPage)
        assertFalse(MainBackStack.leaveCommandCenter(other), "a page above it is not touched")
        assertEquals(2, other.size)
    }
}
