package pl.hejtownik.android.nav

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShellRequestsTest {

    @Test
    fun aPostFromANotificationIsNotThePlainPost() {
        assertEquals(ShellTarget.Post("x", fromNotification = true), ShellTarget.Post("x", true))
        assertNotEquals(ShellTarget.Post("x", fromNotification = true), ShellTarget.Post("x"))
    }

    @Test
    fun aContentRequestIsHeldUntilTheShellConsumesIt() {
        val requests = ShellRequests()
        assertNull(requests.content.value)
        requests.requestContent(ShellTarget.Post("moj-wpis"))
        assertEquals(ShellTarget.Post("moj-wpis"), requests.content.value)
        requests.consumeContent()
        assertNull(requests.content.value, "consumed once")
    }

    @Test
    fun theNewestRequestWins() {
        val requests = ShellRequests()
        requests.requestContent(ShellTarget.Profile("anna_test"))
        requests.requestContent(ShellTarget.Tag("kuchnia"))
        assertEquals(ShellTarget.Tag("kuchnia"), requests.content.value)
    }

    @Test
    fun aTargetOnlyEverCarriesAPlainNameThatIsCleanedByTheShellBackStack() {

        val requests = ShellRequests()
        requests.requestContent(ShellTarget.Post("a/../b"))
        assertEquals(ShellTarget.Post("a/../b"), requests.content.value, "no validation here: the shell's MainBackStack is the one place that cleans")
    }

    @Test
    fun theNotificationsTabRequestStillWorksAndIsIndependent() {
        val requests = ShellRequests()
        requests.requestNotificationsTab()
        requests.requestContent(ShellTarget.Post("x"))
        assertTrue(requests.openNotifications.value)
        requests.consumeNotificationsTab()
        assertFalse(requests.openNotifications.value)
        assertEquals(ShellTarget.Post("x"), requests.content.value)
    }

    @Test
    fun theQuestsRequestIsOneFlagThatIsConsumedAndTouchesNothingElse() {
        val requests = ShellRequests()
        assertFalse(requests.openQuests.value)
        requests.requestQuests()
        assertTrue(requests.openQuests.value)
        assertFalse(requests.openNotifications.value)
        assertEquals(null, requests.content.value)
        requests.consumeQuests()
        assertFalse(requests.openQuests.value)
    }

    @Test
    fun aTargetPrintsNoMoreThanItsKind() {
        assertEquals("ShellTarget.Post", ShellTarget.Post("sekret").toString())
        assertEquals("ShellTarget.Profile", ShellTarget.Profile("sekret").toString())
        assertEquals("ShellTarget.Tag", ShellTarget.Tag("sekret").toString())
    }
}
