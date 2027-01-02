package pl.hejtownik.android

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.android.ext.android.inject
import pl.hejtownik.android.messages.notify.PendingIntentKind
import pl.hejtownik.android.messages.notify.PendingIntentSpec
import pl.hejtownik.android.nav.ShellRequests
import pl.hejtownik.android.settings.LocalSettingsStore
import pl.hejtownik.android.settings.toDisplayScale
import pl.hejtownik.android.share.SharedPostInbox
import pl.hejtownik.android.share.takeSharedPost
import pl.hejtownik.android.ui.RootScreen
import pl.hejtownik.android.ui.toThemeMode
import pl.hejtownik.android.ui.media.LocalEmbedPolicy
import pl.hejtownik.designsystem.component.LocalLoadPreviewsFromOtherSites
import pl.hejtownik.designsystem.theme.HejtownikTheme

class MainActivity : ComponentActivity() {

    private val localSettings: LocalSettingsStore by inject()
    private val shellRequests: ShellRequests by inject()
    private val sharedPosts: SharedPostInbox by inject()

    override fun onCreate(savedInstanceState: Bundle?) {

        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleNotificationTap(intent, allowQuests = savedInstanceState == null)
        if (savedInstanceState == null) handleShare(intent)

        val store = localSettings
        setContent {
            val settings by store.settings.collectAsStateWithLifecycle()
            val dark = settings.theme.isDark(systemDark = isSystemInDarkTheme())

            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(LightNavigationScrim, DarkNavigationScrim) { dark },
                )
                onDispose { }
            }
            CompositionLocalProvider(LocalLoadPreviewsFromOtherSites provides settings.previewsFromOtherSites, LocalEmbedPolicy provides settings.embedPolicy) {
                HejtownikTheme(themeMode = settings.theme.toThemeMode(), amoled = settings.amoled, dynamicColor = settings.dynamicColor, displayScale = settings.toDisplayScale(), look = settings.look, throbber = settings.throbber) {
                    RootScreen()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleNotificationTap(intent)
        handleShare(intent)
    }

    private fun handleNotificationTap(intent: Intent?, allowQuests: Boolean = true) {
        if (intent?.action == PendingIntentKind.OpenReplies.action && intent.getStringExtra(PendingIntentSpec.EXTRA_OPEN) == PendingIntentSpec.OPEN_NOTIFICATIONS) {
            shellRequests.requestNotificationsTab()
        }
        if (allowQuests && intent?.action == PendingIntentKind.OpenQuests.action) shellRequests.requestQuests()
    }

    private fun handleShare(intent: Intent?) {
        takeSharedPost(intent)?.let(sharedPosts::offer)
    }

    private companion object {
        val LightNavigationScrim = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
        val DarkNavigationScrim = Color.argb(0x80, 0x1b, 0x1b, 0x1b)
    }
}
