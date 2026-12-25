package pl.hejtownik.android

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.unit.dp
import pl.hejtownik.android.messages.notify.TEST_BUBBLE_CONVERSATION
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.android.ext.android.inject
import pl.hejtownik.android.messages.BubbleOffer
import pl.hejtownik.android.ui.route.RouteLeaveHost
import pl.hejtownik.android.ui.route.WebViewAccessHost
import pl.hejtownik.android.messages.BubbleOfferState
import pl.hejtownik.android.messages.BubbleOfferTrigger
import pl.hejtownik.android.messages.MessagingStateStore
import pl.hejtownik.android.messages.notify.BubbleSystem
import pl.hejtownik.android.messages.notify.IntentVerdict
import pl.hejtownik.android.messages.notify.PendingIntentKind
import pl.hejtownik.android.messages.notify.PendingIntentSpec
import pl.hejtownik.android.messages.notify.PendingIntents
import pl.hejtownik.android.messages.notify.ReceiverGuard
import pl.hejtownik.android.messages.notify.SystemSettingsLinks
import pl.hejtownik.android.nav.ContentNavigation
import pl.hejtownik.android.nav.ShellRequests
import pl.hejtownik.android.nav.ShellTarget
import pl.hejtownik.android.ui.messages.BubbleOfferSheet
import pl.hejtownik.android.settings.LocalSettingsStore
import pl.hejtownik.android.settings.toDisplayScale
import pl.hejtownik.android.ui.SplashScreen
import pl.hejtownik.android.ui.common.NotFoundPanel
import pl.hejtownik.android.ui.messages.ConversationScreen
import pl.hejtownik.android.ui.messages.SecureMessagesWindow
import pl.hejtownik.android.ui.toThemeMode
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.android.ui.media.LocalEmbedPolicy
import pl.hejtownik.designsystem.component.LocalLoadPreviewsFromOtherSites
import pl.hejtownik.designsystem.theme.HejtownikTheme

class ConversationActivity : ComponentActivity() {

    private val localSettings: LocalSettingsStore by inject()
    private val sessions: SessionManager by inject()
    private val messagingState: MessagingStateStore by inject()
    private val shellRequests: ShellRequests by inject()
    private val pendingIntents: PendingIntents by inject()
    private val systemLinks: SystemSettingsLinks by inject()
    private val routePolicy: pl.hejtownik.core.route.RoutePolicy by inject()
    private val webViewGate: pl.hejtownik.android.route.WebViewGate by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val conversation = PendingIntentSpec.parseConversationId(intent?.dataString, intent?.getStringExtra(PendingIntentSpec.EXTRA_CONVERSATION))

        val fromNotification = intent?.action == PendingIntentKind.OpenConversation.action
        val store = localSettings
        setContent {
            val settings by store.settings.collectAsStateWithLifecycle()
            val dark = settings.theme.isDark(systemDark = isSystemInDarkTheme())
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(Color.argb(0xe6, 0xFF, 0xFF, 0xFF), Color.argb(0x80, 0x1b, 0x1b, 0x1b)) { dark },
                )
                onDispose { }
            }
            CompositionLocalProvider(LocalLoadPreviewsFromOtherSites provides settings.previewsFromOtherSites, LocalEmbedPolicy provides settings.embedPolicy) {
                HejtownikTheme(themeMode = settings.theme.toThemeMode(), amoled = settings.amoled, dynamicColor = settings.dynamicColor, displayScale = settings.toDisplayScale(), look = settings.look, throbber = settings.throbber) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {

                        WebViewAccessHost(webViewGate) { RouteLeaveHost(routePolicy) { Content(conversation, fromNotification) } }
                    }
                }
            }
        }
    }

    @Composable
    private fun Content(conversation: String?, fromNotification: Boolean) {

        if (conversation == TEST_BUBBLE_CONVERSATION) {
            TestBubbleContent()
            return
        }
        val session by sessions.state.collectAsStateWithLifecycle()
        val persisted by messagingState.state.collectAsStateWithLifecycle()

        LaunchedEffect(Unit) { if (sessions.state.value is SessionState.Unknown) sessions.restore() }
        when {
            ReceiverGuard.unknownIsPending(session) -> SplashScreen()
            session is SessionState.LoggedOut -> {
                LaunchedEffect(Unit) { finish() }
                SplashScreen()
            }
            else -> {


                val verdict = ReceiverGuard.check(
                    data = conversation?.let { "${PendingIntentSpec.SCHEME}://${PendingIntentSpec.CONVERSATION_HOST}/$it" },
                    extra = null,
                    session = session,
                    state = persisted,
                )
                if (verdict is IntentVerdict.Accept) {
                    ConversationScreen(uuid = verdict.conversation, onBack = ::finish, navigation = shellNavigation(), onRequireLogin = ::finish)
                    BubbleOfferHost(account = verdict.account, fromNotification = fromNotification, offered = persisted.bubbleOffered)
                } else {

                    SecureMessagesWindow()
                    NotFoundPanel(message = stringResource(R.string.messages_problem_missing), backLabel = stringResource(R.string.detail_back), onBack = ::finish)
                }
            }
        }
    }

    @Composable
    private fun TestBubbleContent() {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
            Text(stringResource(R.string.bubble_test_title), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.bubble_test_body), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 12.dp))
        }
    }

    private fun shellNavigation(): ContentNavigation {
        val handOver = { target: ShellTarget ->
            shellRequests.requestContent(target)
            pendingIntents.startShell()
        }
        return ContentNavigation(
            openPost = { handOver(ShellTarget.Post(it)) },
            openPostFromNotification = { handOver(ShellTarget.Post(it)) },
            openProfile = { handOver(ShellTarget.Profile(it)) },
            openTag = { handOver(ShellTarget.Tag(it)) },
        )
    }

    @Composable
    private fun BubbleOfferHost(account: String, fromNotification: Boolean, offered: Boolean) {
        val settings by localSettings.settings.collectAsStateWithLifecycle()
        var offer by remember { mutableStateOf(BubbleOfferState.Hidden) }
        val system = remember { BubbleSystem(applicationContext) }
        LaunchedEffect(fromNotification, offered, settings.messaging.bubblesEnabled) {
            if (offer == BubbleOfferState.Hidden && fromNotification &&
                BubbleOffer.shouldOffer(android.os.Build.VERSION.SDK_INT, settings.messaging.bubblesEnabled, offered, BubbleOfferTrigger.OpenedFromNotification)
            ) {
                offer = BubbleOfferState.Asking
            }
        }
        fun answer(yes: Boolean) {
            val result = BubbleOffer.answer(yes, system.allowed())
            if (result.enable) localSettings.update { it.copy(messaging = it.messaging.copy(bubblesEnabled = true)) }
            if (result.markOffered) messagingState.update { it.forAccount(account).withBubbleOffered() }
            offer = if (result.state == BubbleOfferState.EnabledButSystemOff) result.state else BubbleOfferState.Hidden
        }
        if (offer == BubbleOfferState.Asking || offer == BubbleOfferState.EnabledButSystemOff) {
            BubbleOfferSheet(
                state = offer,
                onYes = { answer(true) },
                onNo = { answer(false) },
                onOpenSystemSettings = {
                    systemLinks.openBubbleSettings()
                    offer = BubbleOfferState.Hidden
                },
                onDone = { offer = BubbleOfferState.Hidden },
            )
        }
    }
}
