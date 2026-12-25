package pl.hejtownik.android.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToNode
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.route.RouteAvailability
import pl.hejtownik.android.route.RouteCheck
import pl.hejtownik.android.route.RouteFailure
import pl.hejtownik.android.route.RouteSettingsUi
import pl.hejtownik.android.route.RouteUnavailable
import pl.hejtownik.android.route.RouteView
import pl.hejtownik.android.route.TorInstallFailure
import pl.hejtownik.android.route.TorModuleState
import pl.hejtownik.android.route.wg.WgSetup
import pl.hejtownik.android.route.wg.WgSummary
import pl.hejtownik.android.ui.route.RouteBanner
import pl.hejtownik.android.ui.route.RouteSettingsContent
import pl.hejtownik.core.route.RouteBlock
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RouteState
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.ThemeMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class RouteScreenshotTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private val notThere = RouteAvailability.Unavailable(RouteUnavailable.NotInThisVersion)
    private val off = RouteSettingsUi(RouteView(RouteMode.Off, RouteState.Off), notThere, notThere)
    private val heldAtAClosedGate = RouteSettingsUi(
        view = RouteView(RouteMode.Tor, RouteState.Blocked(RouteBlock.Failed(RouteFailure.NotAvailable))),
        tor = notThere,
        wireGuard = notThere,
        checkResult = RouteCheck.NotAvailable,
    )

    @Composable
    private fun Screen(state: RouteSettingsUi, banner: RouteView? = null) {
        Surface(Modifier.fillMaxSize()) {
            Column {
                if (banner != null) RouteBanner(view = banner, onRetry = {}, onDisable = {})
                Scaffold(
                    modifier = Modifier.fillMaxWidth(),
                    topBar = { HejtoDetailTopBar(title = "Kierowanie ruchu", onBack = {}) },
                ) { padding ->
                    RouteSettingsContent(state, onSelect = {}, onDisable = {}, onRetry = {}, onCheck = {}, modifier = Modifier.padding(padding))
                }
            }
        }
    }

    private fun capture(name: String, scrollTo: String? = null, content: @Composable () -> Unit) {
        var mode by mutableStateOf(ThemeMode.Light)
        compose.setContent { HejtownikTheme(themeMode = mode, dynamicColor = false) { content() } }
        if (scrollTo != null) compose.onNode(hasScrollAction()).performScrollToNode(hasText(scrollTo, substring = true))
        for (each in listOf(ThemeMode.Light, ThemeMode.Dark)) {
            mode = each
            compose.waitForIdle()
            compose.onRoot().shoot("route-$name-${if (each == ThemeMode.Dark) "dark" else "light"}")
        }
    }

    @Test
    fun screenOff() = capture("settings-off") { Screen(off) }

    @Test
    fun screenAtAClosedGate() = capture("settings-blocked") { Screen(heldAtAClosedGate) }

    @Test
    fun bannerNotAvailableYet() = capture("banner-not-available") { Screen(off, banner = heldAtAClosedGate.view) }

    @Test
    fun bannerStarting() = capture("banner-starting") {
        Screen(off, banner = RouteView(RouteMode.Tor, RouteState.Blocked(RouteBlock.Starting(45))))
    }


    private val moduleSize = 7_508_592L

    @Test
    fun moduleNotInstalled() = capture("module-not-installed") { Screen(off.copy(module = TorModuleState.NotInstalled(moduleSize))) }

    @Test
    fun moduleDownloading() = capture("module-downloading") { Screen(off.copy(module = TorModuleState.Downloading(3_145_728, moduleSize))) }

    @Test
    fun moduleInstalled() = capture("module-installed") { Screen(off.copy(module = TorModuleState.Installed(moduleSize))) }

    @Test
    fun moduleNeedsAnUpdate() = capture("module-outdated") { Screen(off.copy(module = TorModuleState.Outdated(moduleSize))) }

    @Test
    fun moduleFailedTheCheck() = capture("module-failed-check") { Screen(off.copy(module = TorModuleState.Failed(TorInstallFailure.BadDigest, moduleSize))) }


    private val imported = WgSummary(
        endpoint = "vpn.example.test:51820",
        publicKey = "cHVibGljLWtleS1mb3ItdGVzdHMtb25seS0wMDAwMDA=",
        dns = listOf("10.8.0.1"),
        allowedIps = listOf("0.0.0.0/0", "::/0"),
    )
    private val wgNothingImported = RouteSettingsUi(
        view = RouteView(RouteMode.Off, RouteState.Off),
        tor = notThere,
        wireGuard = RouteAvailability.Unavailable(RouteUnavailable.NoConfig),
        wgSetup = WgSetup.None,
    )
    private val wgReady = RouteSettingsUi(
        view = RouteView(RouteMode.WireGuard, RouteState.Ready),
        tor = notThere,
        wireGuard = RouteAvailability.Available,
        checkResult = RouteCheck.Handshake(ageSeconds = 12, rxBytes = 18_432, txBytes = 4_096),
        wgSetup = WgSetup.Saved(imported),
    )
    private val wgNeedsConsent = RouteSettingsUi(
        view = RouteView(RouteMode.WireGuard, RouteState.Blocked(RouteBlock.ConsentNeeded)),
        tor = notThere,
        wireGuard = RouteAvailability.Available,
        wgSetup = WgSetup.Saved(imported),
    )

    @Test
    fun wireGuardNothingImported() = capture("wg-none", scrollTo = "Konfiguracja WireGuard") { Screen(wgNothingImported) }

    @Test
    fun wireGuardReadyWithAConfiguration() = capture("wg-ready", scrollTo = "Konfiguracja WireGuard") { Screen(wgReady) }

    @Test
    fun wireGuardWaitingForTheSystemConsent() = capture("wg-consent") { Screen(wgNeedsConsent) }
}
