package pl.hejtownik.android.route

import pl.hejtownik.android.BuildConfig
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlayRoutingClasspathTest {

    private val torAndWireGuard = listOf(
        "com.wireguard.android.backend.GoBackend",
        "com.wireguard.android.backend.GoBackend\$VpnService",
        "androidx.webkit.ProxyController",
        "pl.hejtownik.android.route.HttpTorModuleInstaller",
        "pl.hejtownik.android.route.OkHttpTorModuleTransport",
        "pl.hejtownik.android.route.DeviceTorModule",
        "pl.hejtownik.android.route.tor.TorRoute",
        "pl.hejtownik.android.route.tor.TorKeeper",
        "pl.hejtownik.android.route.wg.GoTunnelBackend",
    )

    private fun present(name: String): Boolean = try {
        Class.forName(name, false, javaClass.classLoader)
        true
    } catch (_: ClassNotFoundException) {
        false
    } catch (_: LinkageError) {

        true
    }

    @Test
    fun thePlayBuildHasNoTorNoTunnelAndNoDownloader() {
        if (BuildConfig.FLAVOR != "play") return
        for (name in torAndWireGuard) assertFalse(present(name), "$name must not be in the play build")
    }

    @Test
    fun theGithubBuildStillHasAllOfThem() {
        if (BuildConfig.FLAVOR != "github") return
        for (name in torAndWireGuard) assertTrue(present(name), "$name is missing from the github build")
    }

    @Test
    fun theExternalProxyIsInBothBuilds() {
        assertTrue(present("pl.hejtownik.android.route.proxy.ProxyRoute"))
    }
}
