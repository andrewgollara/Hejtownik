package pl.hejtownik.android.messages

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import pl.hejtownik.android.messages.notify.IntentVerdict
import pl.hejtownik.android.messages.notify.PendingIntentKind
import pl.hejtownik.android.messages.notify.PendingIntentSpec
import pl.hejtownik.android.messages.notify.ReceiverGuard
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.repo.ConversationRepository

enum class MarkReadOutcome { Done, Dropped, Failed }

class MarkReadHandler(
    private val sessions: ReceiverSession,
    private val state: () -> MessagingState,
    private val conversations: ConversationRepository,
    private val notifier: ReceiverNotifier,
    private val onMarkedRead: (String) -> Unit,
    private val timeoutMillis: Long = TIMEOUT_MILLIS,
    private val totalTimeoutMillis: Long = TOTAL_TIMEOUT_MILLIS,
) {

    suspend fun handle(data: String?, extra: String?): MarkReadOutcome {
        if (PendingIntentSpec.parseConversationId(data, extra) == null) return MarkReadOutcome.Dropped
        return try {
            withTimeout(totalTimeoutMillis) { run(data, extra) }
        } catch (e: TimeoutCancellationException) {
            MarkReadOutcome.Failed
        }
    }

    private suspend fun run(data: String?, extra: String?): MarkReadOutcome {
        val session = sessions.current()
        if (session is SessionState.Unknown) return MarkReadOutcome.Failed
        val verdict = ReceiverGuard.checkStrict(data, extra, session, state()) as? IntentVerdict.Accept ?: return MarkReadOutcome.Dropped
        val result = try {
            withTimeout(timeoutMillis) { conversations.markRead(verdict.conversation) }
        } catch (e: TimeoutCancellationException) {
            return MarkReadOutcome.Failed
        }
        if (result !is ApiResult.Ok) return MarkReadOutcome.Failed
        notifier.cancelConversation(verdict.conversation)
        onMarkedRead(verdict.conversation)
        return MarkReadOutcome.Done
    }

    companion object {
        const val TIMEOUT_MILLIS = 8_000L

        const val TOTAL_TIMEOUT_MILLIS = 8_500L
    }
}

class MessageMarkReadReceiver : BroadcastReceiver(), KoinComponent {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != PendingIntentKind.MarkRead.action) return
        val data = intent.dataString
        val extra = intent.getStringExtra(PendingIntentSpec.EXTRA_CONVERSATION)
        val pending = goAsync()
        scope.launch {
            try {

                get<MarkReadHandler>().handle(data, extra)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {

            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}
