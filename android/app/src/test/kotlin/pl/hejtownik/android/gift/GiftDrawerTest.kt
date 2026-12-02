package pl.hejtownik.android.gift

import androidx.navigation3.runtime.NavKey
import pl.hejtownik.android.nav.ChristmasGiftPage
import pl.hejtownik.android.nav.DrawerTarget
import pl.hejtownik.android.nav.MainBackStack
import pl.hejtownik.android.nav.MainDrawer
import pl.hejtownik.android.nav.drawerSections
import pl.hejtownik.android.nav.drawerSectionsFor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GiftDrawerTest {
    @Test
    fun theEntryIsListedOnlyWhenOffered() {
        assertEquals(drawerSections, drawerSectionsFor(moderator = false, gift = false), "no dead entry")
        assertFalse(drawerSections.flatMap { it.entries }.any { it.target == DrawerTarget.ChristmasGift })
        assertTrue(drawerSectionsFor(moderator = false, gift = true).flatMap { it.entries }.any { it.target == DrawerTarget.ChristmasGift })
    }

    @Test
    fun selectingItPushesTheScreenOnce() {
        val s = mutableListOf<NavKey>()
        MainDrawer.select(s, DrawerTarget.ChristmasGift)
        assertEquals(listOf<NavKey>(ChristmasGiftPage), s)
        assertFalse(MainBackStack.openChristmasGift(s), "a double tap is one entry")
    }
}
