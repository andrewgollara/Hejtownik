package pl.hejtownik.android.route.proxy

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.route.RouteModeStore
import pl.hejtownik.core.route.RouteMode
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class PrefsProxyEndpointStoreTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val prefs get() = context.getSharedPreferences("hejtownik_route", Context.MODE_PRIVATE)

    private fun store(): PrefsProxyEndpointStore = PrefsProxyEndpointStore.of(context).also { prefs.edit().clear().commit() }

    @Test
    fun nothingStoredMeansMissing() {
        assertEquals(ProxyStored.Missing, store().read())
    }

    @Test
    fun anEndpointRoundTrips() {
        val store = store()
        assertTrue(store.write(ProxyEndpoint("127.0.0.1", 9050), confirmed = false))
        assertEquals(ProxyStored.Saved(ProxyEndpoint("127.0.0.1", 9050)), PrefsProxyEndpointStore.of(context).read())
    }

    @Test
    fun aPublicAddressNeedsTheConfirmationToBeWrittenAndToBeRead() {
        val store = store()
        val far = ProxyEndpoint("203.0.113.9", 1080)
        assertFalse(store.write(far, confirmed = false))
        assertEquals(ProxyStored.Missing, store.read())
        assertTrue(store.write(far, confirmed = true))
        assertEquals(ProxyStored.Saved(far), store.read())

        prefs.edit().putBoolean("proxy_other_confirmed", false).commit()
        assertEquals(ProxyStored.Invalid, store.read())
    }

    @Test
    fun aDamagedValueIsInvalidNeverReady() {
        val store = store()
        for ((host, port) in listOf("proxy.example.org" to 1080, "localhost" to 9050, "127.0.0.1" to 0, "127.0.0.1" to 70000, "0.0.0.0" to 9050, "::1" to 9050)) {
            prefs.edit().clear().putString("proxy_host", host).putInt("proxy_port", port).commit()
            assertEquals(ProxyStored.Invalid, store.read(), "$host:$port")
        }
        prefs.edit().clear().putInt("proxy_host", 5).commit()
        assertEquals(ProxyStored.Invalid, store.read())
    }

    @Test
    fun clearRemovesIt() {
        val store = store()
        store.write(ProxyEndpoint("10.0.0.2", 1080), false)
        assertTrue(store.clear())
        assertEquals(ProxyStored.Missing, store.read())
    }

    @Test
    fun theRouteModeInTheSameFileIsUntouched() {
        val store = store()
        RouteModeStore.of(context).write(RouteMode.Proxy)
        store.write(ProxyEndpoint("10.0.0.2", 1080), false)
        store.clear()
        assertEquals(RouteMode.Proxy, RouteModeStore.of(context).read())
    }
}
