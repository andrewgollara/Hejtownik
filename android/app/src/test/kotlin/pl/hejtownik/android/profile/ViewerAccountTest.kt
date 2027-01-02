package pl.hejtownik.android.profile

import pl.hejtownik.android.account.ViewerStore

import pl.hejtownik.core.model.Account
import pl.hejtownik.core.model.ImageRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ViewerAccountTest {

    private fun refs(url: String) = ImageRef(urls = mapOf("1200x900" to url, "250x250" to url))

    @Test
    fun theBannerAvatarNameRankAndMarksComeFromTheAccount() {
        val shown = Account(
            username = "kasia",
            avatar = refs("https://cdn.hejto.pl/a.jpg"),
            background = refs("https://cdn.hejto.pl/b.jpg"),
            rank = "Lider",
            rankColor = "#112233",
            verified = true,
            sponsor = true,
        ).toViewerAccount()
        assertEquals("kasia", shown.username)
        assertEquals("https://cdn.hejto.pl/a.jpg", shown.avatarUrl)
        assertEquals("https://cdn.hejto.pl/b.jpg", shown.backgroundUrl)
        assertEquals("Lider", shown.rank)
        assertEquals("#112233", shown.rankColorHex)
        assertTrue(shown.verified && shown.sponsor)
    }

    @Test
    fun aPictureFromAnotherHostOrWithoutHttpsIsNeverTaken() {
        val shown = Account(
            username = "kasia",
            avatar = refs("https://evil.example/a.jpg"),
            background = refs("http://cdn.hejto.pl/b.jpg"),
        ).toViewerAccount()
        assertNull(shown.avatarUrl)
        assertNull(shown.backgroundUrl)
        assertNull(Account(username = "kasia", background = refs("https://hejto.pl.evil.example/b.jpg")).toViewerAccount().backgroundUrl)
    }

    @Test
    fun theUserbarIsTheWideVariantFromAHejtoHostOnly() {
        val wide = ImageRef(urls = mapOf("250x250" to "https://cdn.hejto.pl/small.jpg", "1200x200" to "https://cdn.hejto.pl/wide.jpg"))
        assertEquals("https://cdn.hejto.pl/wide.jpg", Account(username = "kasia", userbar = wide).toViewerAccount().userbarUrl)
        assertNull(Account(username = "kasia", userbar = refs("https://evil.example/u.jpg")).toViewerAccount().userbarUrl)
        assertNull(Account(username = "kasia", userbar = refs("http://cdn.hejto.pl/u.jpg")).toViewerAccount().userbarUrl)
        assertNull(Account(username = "kasia").toViewerAccount().userbarUrl)
    }

    @Test
    fun aRankColourThatIsNotSixHexDigitsIsDroppedAndALongRankIsCut() {
        val shown = Account(username = "kasia", rank = "x".repeat(200), rankColor = "red").toViewerAccount()
        assertNull(shown.rankColorHex)
        assertTrue(shown.rank!!.length <= 41)
        assertNull(Account(username = "kasia", rank = "  ").toViewerAccount().rank)
    }

    @Test
    fun theStoreHoldsTheAccountAndItsNameAndForgetsBothTogether() {
        val store = ViewerStore()
        assertNull(store.account.value)
        store.setAccount(Account(username = "kasia").toViewerAccount())
        assertEquals("kasia", store.username.value)
        assertEquals("kasia", store.account.value?.username)
        store.set(null)
        assertNull(store.username.value)
        assertNull(store.account.value, "a logout must not leave the last account's banner in the drawer")
    }

    @Test
    fun anAccountWithoutANameIsIgnored() {
        val store = ViewerStore()
        store.setAccount(Account(username = "kasia").toViewerAccount())
        store.setAccount(Account(username = "  ").toViewerAccount())
        assertEquals("kasia", store.username.value)
        assertEquals("kasia", store.account.value?.username, "a nameless answer changes nothing")
    }

    @Test
    fun settingJustANameKeepsTheAccountOnlyWhenItIsTheSameUser() {
        val store = ViewerStore()
        store.setAccount(Account(username = "kasia", rank = "Lider").toViewerAccount())
        store.set("Kasia")
        assertEquals("Lider", store.account.value?.rank)
        store.set("jan")
        assertNull(store.account.value, "another name means the account on hand is somebody else's")
    }
}
