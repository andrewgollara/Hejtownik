package pl.hejtownik.android.ui.messages

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import pl.hejtownik.android.R
import pl.hejtownik.android.messages.MessagingCoordinator
import pl.hejtownik.android.messages.MessagingStateStore
import pl.hejtownik.android.messages.notify.SystemSettingsLinks
import pl.hejtownik.android.settings.LocalSettingsStore
import pl.hejtownik.core.model.MessagingAccess
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
fun ConsentCardHost(access: MessagingAccess, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val settingsStore = koinInject<LocalSettingsStore>()
    val stateStore = koinInject<MessagingStateStore>()
    val coordinator = koinInject<MessagingCoordinator>()
    val links = koinInject<SystemSettingsLinks>()
    val settings by settingsStore.settings.collectAsStateWithLifecycle()
    val state by stateStore.state.collectAsStateWithLifecycle()
    val notificationManager = remember(context) { NotificationManagerCompat.from(context.applicationContext) }
    var granted by remember { mutableStateOf(notificationManager.areNotificationsEnabled()) }
    var requesting by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        requesting = false
        granted = notificationManager.areNotificationsEnabled()
        coordinator.recheck()
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                granted = notificationManager.areNotificationsEnabled()
                coordinator.recheck()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val inputs = ConsentInputs(
        loggedIn = true,
        access = access,
        consent = settings.messaging.messagingEnabledByUser,
        dismissed = state.cardDismissed,
        permissionRequired = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
        permissionGranted = granted,
        requesting = requesting,
    )
    ConsentCardContent(
        card = consentCard(inputs),
        onEnable = {
            val action = onEnablePressed(inputs)
            if (action.recordConsent) settingsStore.update { it.copy(messaging = it.messaging.copy(messagingEnabledByUser = true)) }
            if (action.requestPermission) {
                requesting = true
                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                coordinator.recheck()
            }
        },
        onNotNow = { stateStore.update { it.copy(cardDismissed = true) } },
        onOpenSystemSettings = links::openAppNotificationSettings,
        modifier = modifier,
    )
}

@Composable
fun ConsentCardContent(
    card: ConsentCard,
    onEnable: () -> Unit,
    onNotNow: () -> Unit,
    onOpenSystemSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (card) {
        ConsentCard.Hidden -> Unit
        ConsentCard.Offer -> Card(
            modifier = modifier.fillMaxWidth().padding(horizontal = HejtoSpacing.screenMargin, vertical = HejtoSpacing.s),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer),
        ) {
            Column(Modifier.padding(HejtoSpacing.l), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
                Text(stringResource(R.string.consent_card_title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.consent_card_body), style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onNotNow, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.consent_card_not_now)) }
                    TextButton(onClick = onEnable, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.consent_card_enable)) }
                }
            }
        }
        ConsentCard.PermissionDenied -> Card(
            modifier = modifier.fillMaxWidth().padding(horizontal = HejtoSpacing.screenMargin, vertical = HejtoSpacing.s),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
        ) {
            Column(Modifier.padding(HejtoSpacing.l), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
                Text(stringResource(R.string.consent_denied_body), style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onOpenSystemSettings, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.consent_denied_action)) }
                }
            }
        }
    }
}
