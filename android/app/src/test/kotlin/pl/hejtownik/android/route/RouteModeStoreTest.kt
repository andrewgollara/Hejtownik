package pl.hejtownik.android.route

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.core.route.RouteBlock
import pl.hejtownik.core.route.RouteBlockedException
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RouteState
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class RouteModeStoreTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun store() = RouteModeStore.of(context).also { context.getSharedPreferences("hejtownik_route", Context.MODE_PRIVATE).edit().clear().commit() }

    @Test
    fun aFreshInstallIsOffAndNothingIsHeldBack() {
        val route = routeControllerFor(store())
        assertEquals(RouteMode.Off, route.mode)
        assertEquals(RouteState.Off, route.state.value)
        route.check()
    }

    @Test
    fun aPersistedTorOrWireGuardStartsBlockedBeforeAnyEngineSaysAnything() {
        for (mode in listOf(RouteMode.Tor, RouteMode.WireGuard, RouteMode.Proxy)) {
            val store = store()
            store.write(mode)
            val route = routeControllerFor(RouteModeStore.of(context))
            assertEquals(mode, route.mode)
            assertEquals(RouteState.Blocked(RouteBlock.Starting(null)), route.state.value, "$mode")
            assertFailsWith<RouteBlockedException>("$mode") { route.check() }
        }
    }

    @Test
    fun aValueNobodyCanReadIsNeverTakenForOff() {
        store()
        context.getSharedPreferences("hejtownik_route", Context.MODE_PRIVATE).edit().putString("mode", "Mixnet").commit()
        val route = routeControllerFor(RouteModeStore.of(context))
        assertEquals(RouteState.Blocked(RouteBlock.Starting(null)), route.state.value)
        assertFailsWith<RouteBlockedException> { route.check() }
    }

    @Test
    fun theWriteIsSynchronous() {
        val store = store()
        store.write(RouteMode.WireGuard)

        assertEquals(RouteMode.WireGuard, RouteModeStore.of(context).read())
    }

    @Test
    fun aModeThatCannotBeCommittedIsAnErrorNotAQuietLoss() {
        val prefs = object : android.content.SharedPreferences by context.getSharedPreferences("hejtownik_route", Context.MODE_PRIVATE) {
            override fun edit(): android.content.SharedPreferences.Editor =
                object : android.content.SharedPreferences.Editor by context.getSharedPreferences("hejtownik_route", Context.MODE_PRIVATE).edit() {
                    override fun commit() = false
                    override fun apply() = error("apply() is not a synchronous write")
                    override fun putString(key: String?, value: String?) = this
                }
        }
        assertFailsWith<IllegalStateException> { RouteModeStore(prefs).write(RouteMode.Tor) }
    }

    @Test
    fun aValueOfTheWrongTypeIsNeverTakenForOff() {
        store()
        context.getSharedPreferences("hejtownik_route", Context.MODE_PRIVATE).edit().putInt("mode", 7).commit()
        assertEquals(RouteMode.Tor, RouteModeStore.of(context).read())
    }

    @Test
    fun aSwitchSurvivesARestart() {
        val first = routeControllerFor(store())
        first.beginSwitch(RouteMode.WireGuard)
        val afterRestart = routeControllerFor(RouteModeStore.of(context))
        assertEquals(RouteMode.WireGuard, afterRestart.mode)
        assertEquals(RouteState.Blocked(RouteBlock.Starting(null)), afterRestart.state.value)
    }

    @Test
    fun aSwitchClosesTheGateBeforeTheNewModeIsWritten() {
        val store = store()
        lateinit var route: pl.hejtownik.core.route.RouteController
        val seen = mutableListOf<RouteState>()
        route = routeControllerFor(store) { seen += route.state.value }
        route.beginSwitch(RouteMode.Tor)
        assertEquals(listOf<RouteState>(RouteState.Blocked(RouteBlock.Switching)), seen)
        assertEquals(RouteMode.Tor, store.read())
    }



    @Test
    fun aStoredTorOnABuildThatHoldsTorStartsOffAndLeavesANotice() {
        val store = store()
        store.write(RouteMode.Tor)
        val held = RouteModeStore.of(context)
        val route = routeControllerFor(held, torOffered = false)
        assertEquals(RouteMode.Off, route.mode)
        assertEquals(RouteState.Off, route.state.value)
        route.check()
        assertEquals(RouteMode.Off, RouteModeStore.of(context).read(), "the file says Off now: the next start does not need the fallback again")
        assertTrue(RouteModeStore.of(context).torHeldNoticePending())
    }

    @Test
    fun theNoticeIsKeptUntilItIsDismissed() {
        val store = store()
        store.write(RouteMode.Tor)
        routeControllerFor(RouteModeStore.of(context), torOffered = false)
        routeControllerFor(RouteModeStore.of(context), torOffered = false)
        assertTrue(RouteModeStore.of(context).torHeldNoticePending(), "a second start does not lose it")
        RouteModeStore.of(context).clearTorHeldNotice()
        assertFalse(RouteModeStore.of(context).torHeldNoticePending())
    }

    @Test
    fun theHoldLeavesEveryOtherModeAndEveryOtherStartAlone() {
        for (mode in listOf(RouteMode.Off, RouteMode.WireGuard, RouteMode.Proxy)) {
            store().write(mode)
            val route = routeControllerFor(RouteModeStore.of(context), torOffered = false)
            assertEquals(mode, route.mode, "$mode")
            assertEquals(mode, RouteModeStore.of(context).read(), "$mode")
            assertFalse(RouteModeStore.of(context).torHeldNoticePending(), "$mode")
        }

        store().write(RouteMode.Tor)
        val route = routeControllerFor(RouteModeStore.of(context), torOffered = true)
        assertEquals(RouteMode.Tor, route.mode)
        assertEquals(RouteState.Blocked(RouteBlock.Starting(null)), route.state.value)
        assertFalse(RouteModeStore.of(context).torHeldNoticePending())
    }

    @Test
    fun aValueNobodyCanReadIsStillNeverTakenForOffEvenWhenTorIsHeld() {
        store()
        context.getSharedPreferences("hejtownik_route", Context.MODE_PRIVATE).edit().putString("mode", "Mixnet").commit()
        val route = routeControllerFor(RouteModeStore.of(context), torOffered = false)
        assertEquals(RouteState.Blocked(RouteBlock.Starting(null)), route.state.value, "an unreadable file is not a stored Tor: it keeps the gate closed")
        assertFailsWith<RouteBlockedException> { route.check() }
        assertFalse(RouteModeStore.of(context).torHeldNoticePending())
    }

    @Test
    fun aFallbackThatCannotBeWrittenKeepsTheGateClosedInsteadOfGoingDirect() {
        store().write(RouteMode.Tor)
        val real = context.getSharedPreferences("hejtownik_route", Context.MODE_PRIVATE)
        val prefs = object : android.content.SharedPreferences by real {
            override fun edit(): android.content.SharedPreferences.Editor =
                object : android.content.SharedPreferences.Editor by real.edit() {
                    override fun commit() = false
                    override fun putString(key: String?, value: String?) = this
                    override fun putBoolean(key: String?, value: Boolean) = this
                }
        }
        val route = routeControllerFor(RouteModeStore(prefs), torOffered = false)
        assertEquals(RouteMode.Tor, route.mode, "the stored mode could not be changed: nothing pretends it was")
        assertFailsWith<RouteBlockedException> { route.check() }
    }

    @Test
    fun aStaleNoticeIsForgottenWhenTorIsOfferedAgain() {
        store().write(RouteMode.Tor)
        routeControllerFor(RouteModeStore.of(context), torOffered = false)
        assertTrue(RouteModeStore.of(context).torHeldNoticePending())
        routeControllerFor(RouteModeStore.of(context), torOffered = true)
        assertFalse(RouteModeStore.of(context).torHeldNoticePending())
    }
}
