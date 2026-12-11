package pl.hejtownik.android.ui.detail

import pl.hejtownik.android.nav.ContentNavigation
import kotlin.test.Test
import kotlin.test.assertEquals

class OpenPostEditorTest {
    private val opened = mutableListOf<String>()
    private var logins = 0
    private val navigation = ContentNavigation(openPost = {}, openPostFromNotification = {}, openProfile = {}, openTag = {}, openEditPost = { opened += it })

    @Test
    fun aLoggedInViewerOpensTheEditorOfThePost() {
        openPostEditor(loggedIn = true, slug = "moj", navigation = navigation, onRequireLogin = { logins++ })
        assertEquals(listOf("moj"), opened)
        assertEquals(0, logins)
    }

    @Test
    fun aGuestGoesToTheLoginAndNoEditorOpens() {
        openPostEditor(loggedIn = false, slug = "moj", navigation = navigation, onRequireLogin = { logins++ })
        assertEquals(emptyList(), opened)
        assertEquals(1, logins)
    }
}
