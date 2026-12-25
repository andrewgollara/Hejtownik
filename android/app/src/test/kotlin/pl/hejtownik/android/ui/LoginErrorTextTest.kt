package pl.hejtownik.android.ui

import pl.hejtownik.android.R
import pl.hejtownik.core.auth.LoginError
import pl.hejtownik.core.route.RouteMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LoginErrorTextTest {
    @Test
    fun overTorABotChallengeOrAChangedFlowGetsTheLineWhyTheBrowserLoginDidNotHelp() {
        assertEquals(R.string.login_web_held_tor, loginWebHeldNoteRes(LoginError.BotProtection, RouteMode.Tor))
        assertEquals(R.string.login_web_held_tor, loginWebHeldNoteRes(LoginError.FlowChanged("x"), RouteMode.Tor))
    }

    @Test
    fun overAnExternalProxyTheSameErrorsGetTheirOwnLine() {
        assertEquals(R.string.login_web_held_proxy, loginWebHeldNoteRes(LoginError.BotProtection, RouteMode.Proxy))
        assertEquals(R.string.login_web_held_proxy, loginWebHeldNoteRes(LoginError.FlowChanged("x"), RouteMode.Proxy))
        assertNull(loginWebHeldNoteRes(LoginError.InvalidCredentials, RouteMode.Proxy))
    }

    @Test
    fun everyOtherErrorAndEveryOtherRouteHasNoExtraLine() {
        assertNull(loginWebHeldNoteRes(LoginError.InvalidCredentials, RouteMode.Tor))
        for (mode in listOf(RouteMode.Off, RouteMode.WireGuard)) {
            assertNull(loginWebHeldNoteRes(LoginError.BotProtection, mode))
            assertNull(loginWebHeldNoteRes(LoginError.FlowChanged("x"), mode))
        }
    }
}
