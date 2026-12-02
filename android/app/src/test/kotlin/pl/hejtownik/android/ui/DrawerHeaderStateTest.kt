package pl.hejtownik.android.ui

import pl.hejtownik.android.profile.ViewerAccount
import pl.hejtownik.android.settings.BannerSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DrawerHeaderStateTest {

    private val member = ViewerAccount(
        username = "kasia",
        avatarUrl = "https://cdn.hejto.pl/a.jpg",
        backgroundUrl = "https://cdn.hejto.pl/b.jpg",
        rank = "Lider",
        rankColorHex = "#aabbcc",
        verified = true,
        sponsor = true,
        exSponsor = false,
    )

    @Test
    fun aGuestSeesTheDefaultBannerAndTheAppsOwnNameWhateverTheSource() {
        val own = drawerHeaderState(null, BannerSource.Own)
        assertTrue(own.isGuest)
        assertNull(own.name, "no name: the header writes the app's own")
        assertNull(own.avatarUrl)
        assertNull(own.rank)
        assertFalse(own.sponsor || own.exSponsor || own.verified)
        assertEquals(DrawerBanner.DefaultArt, own.banner, "a guest has no banner of their own: the default one")
        assertEquals(DrawerBanner.DefaultArt, drawerHeaderState(null, BannerSource.Default).banner)
        assertEquals(DrawerBanner.None, drawerHeaderState(null, BannerSource.None).banner, "none means none, a guest too")
    }

    @Test
    fun aMemberSeesTheirOwnBannerAvatarNameRankAndSponsorMark() {
        val state = drawerHeaderState(member, BannerSource.Own)
        assertFalse(state.isGuest)
        assertEquals("kasia", state.name)
        assertEquals("https://cdn.hejto.pl/a.jpg", state.avatarUrl)
        assertEquals("Lider", state.rank)
        assertEquals("#aabbcc", state.rankColorHex)
        assertTrue(state.sponsor)
        assertTrue(state.verified)
        assertEquals(DrawerBanner.Picture("https://cdn.hejto.pl/b.jpg"), state.banner)
    }

    @Test
    fun theBannerSourceChoosesThePictureAndNothingElseAboutTheHeader() {
        val own = drawerHeaderState(member, BannerSource.Own)
        val default = drawerHeaderState(member, BannerSource.Default)
        val none = drawerHeaderState(member, BannerSource.None)
        assertEquals(DrawerBanner.DefaultArt, default.banner)
        assertEquals(DrawerBanner.None, none.banner)
        assertEquals(own.copy(banner = DrawerBanner.DefaultArt), default)
        assertEquals(own.copy(banner = DrawerBanner.None), none)
    }

    @Test
    fun aMemberWithoutABannerGetsTheDefaultOne() {
        val state = drawerHeaderState(member.copy(backgroundUrl = null), BannerSource.Own)
        assertEquals(DrawerBanner.DefaultArt, state.banner)
        assertEquals("kasia", state.name)
    }
}
