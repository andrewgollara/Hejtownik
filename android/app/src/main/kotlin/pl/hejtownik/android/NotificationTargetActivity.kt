package pl.hejtownik.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import org.koin.android.ext.android.inject
import pl.hejtownik.android.messages.notify.OpenRequest
import pl.hejtownik.android.messages.notify.PendingIntentSpec
import pl.hejtownik.android.messages.notify.PendingIntents
import pl.hejtownik.android.nav.ShellRequests
import pl.hejtownik.android.nav.ShellTarget

class NotificationTargetActivity : ComponentActivity() {

    private val shellRequests: ShellRequests by inject()
    private val pendingIntents: PendingIntents by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (savedInstanceState == null) {
            val request = PendingIntentSpec.parseOpen(intent?.action, intent?.getStringExtra(PendingIntentSpec.EXTRA_OPEN), intent?.getStringExtra(PendingIntentSpec.EXTRA_NAME))
            when (request) {
                null -> Unit
                is OpenRequest.Post -> shellRequests.requestContent(ShellTarget.Post(request.slug, fromNotification = true))
                is OpenRequest.Profile -> shellRequests.requestContent(ShellTarget.Profile(request.username))
            }
            pendingIntents.startShell()
        }
        finish()
    }
}
