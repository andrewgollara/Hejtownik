package pl.hejtownik.android.route

import pl.hejtownik.android.BuildConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RouteDistributionTest {

    @Test
    fun theRoutingRowIsInBothFlavors() {
        assertTrue(BuildConfig.ROUTE_SETTINGS, "flavor ${BuildConfig.FLAVOR}")
    }

    @Test
    fun torAndWireGuardFollowTheFlavor() {
        assertEquals(BuildConfig.FLAVOR == "github", BuildConfig.ROUTE_TOR, "flavor ${BuildConfig.FLAVOR}")
        assertEquals(BuildConfig.FLAVOR == "github", BuildConfig.ROUTE_WIREGUARD, "flavor ${BuildConfig.FLAVOR}")
    }
}
