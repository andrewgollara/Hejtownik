package pl.hejtownik.android.moderation

import androidx.navigation3.runtime.NavKey
import pl.hejtownik.android.nav.DrawerTarget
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
}
