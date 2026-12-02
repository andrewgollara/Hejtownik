package pl.hejtownik.android.messages

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import pl.hejtownik.android.messages.notify.PendingIntentKind
import pl.hejtownik.android.messages.notify.PendingIntentSpec
import pl.hejtownik.android.messages.notify.REPLY_INPUT_KEY
import pl.hejtownik.android.messages.notify.IntentVerdict
import pl.hejtownik.android.messages.notify.ReceiverGuard
import pl.hejtownik.android.messages.notify.ReplyOutcome
import pl.hejtownik.android.settings.MessageTextMode
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.repo.ConversationRepository

fun interface ReceiverSession {
    suspend fun current(): SessionState
}

class SessionManagerReceiverSession(private val sessions: SessionManager) : ReceiverSession {
    override suspend fun current(): SessionState {
        if (sessions.state.value is SessionState.Unknown) {
            try {
                sessions.restore()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {

            }
        }
        return sessions.state.value
    }
}

interface ReceiverNotifier {

    fun reply(conversation: String, outcome: ReplyOutcome, mode: MessageTextMode)

    fun cancelConversation(conversation: String)
}

class DraftStore {
    private val drafts = LinkedHashMap<String, String>()

    @Synchronized
    fun put(conversation: String, text: String) {
        drafts.remove(conversation)
        drafts[conversation] = text.take(MAX_DRAFT)
        while (drafts.size > MAX_DRAFTS) drafts.remove(drafts.keys.first())
    }

    @Synchronized
    fun take(conversation: String): String? = drafts.remove(conversation)

    @Synchronized
    fun clear() = drafts.clear()

    private companion object {
        const val MAX_DRAFT = 10_000
        const val MAX_DRAFTS = 20
    }
}

class ReplyHandler(
    private val sessions: ReceiverSession,
    private val state: () -> MessagingState,
    private val conversations: ConversationRepository,
    private val drafts: DraftStore,
    private val notifier: ReceiverNotifier,
    private val textMode: () -> MessageTextMode,
    private val onMarkedRead: (String) -> Unit,
    private val sendTimeoutMillis: Long = SEND_TIMEOUT_MILLIS,
    private val followUpTimeoutMillis: Long = FOLLOW_UP_TIMEOUT_MILLIS,
    private val totalTimeoutMillis: Long = TOTAL_TIMEOUT_MILLIS,
) {

    private class Progress {
        var settled: ReplyOutcome? = null
        var sendStarted = false
        var account: String? = null
    }

    suspend fun handle(data: String?, extra: String?, text: CharSequence?): ReplyOutcome {
        val conversation = PendingIntentSpec.parseConversationId(data, extra) ?: return ReplyOutcome.Dropped
        val typed = text?.toString()?.trim().orEmpty()
        val progress = Progress()
        return try {
            withTimeout(totalTimeoutMillis) { run(conversation, data, extra, typed, progress) }
        } catch (e: TimeoutCancellationException) {
            progress.settled ?: if (progress.sendStarted) {
                finish(conversation, failed(conversation, typed, unknown = true, account = progress.account), progress)
            } else {
                keepDraft(conversation, typed, progress.account)
                finish(conversation, ReplyOutcome.NotReady(typed), progress)
            }
        }
    }

    private suspend fun run(conversation: String, data: String?, extra: String?, typed: String, progress: Progress): ReplyOutcome {
        val session = sessions.current()
        if (session is SessionState.Unknown) {
            keepDraft(conversation, typed, null)
            return finish(conversation, ReplyOutcome.NotReady(typed), progress)
        }
        val verdict = ReceiverGuard.checkStrict(data, extra, session, state())
        if (verdict !is IntentVerdict.Accept) return finish(conversation, ReplyOutcome.Dropped, progress)
        progress.account = verdict.account
        if (typed.isEmpty()) return finish(conversation, ReplyOutcome.Blank, progress)

        progress.sendStarted = true
        val result = try {
            withTimeout(sendTimeoutMillis) { conversations.send(conversation, typed) }
        } catch (e: TimeoutCancellationException) {
            null
        }
        val outcome = when (result) {
            null -> failed(conversation, typed, unknown = true, account = verdict.account)
            is ApiResult.Err -> failed(conversation, typed, unknown = result.error.isUnknownOutcome(), account = verdict.account)
            is ApiResult.Ok -> {
                drafts.take(conversation)
                ReplyOutcome.Sent(typed)
            }
        }
        finish(conversation, outcome, progress)
        if (outcome is ReplyOutcome.Sent) markReadIfStillShown(conversation, verdict.account)
        return outcome
    }

    private fun failed(conversation: String, typed: String, unknown: Boolean, account: String?): ReplyOutcome {
        keepDraft(conversation, typed, account)
        return ReplyOutcome.Failed(typed, unknown)
    }

    private fun keepDraft(conversation: String, typed: String, account: String?) {
        if (typed.isEmpty()) return
        val current = state().account ?: return
        if (account != null && !MessagingState.sameAccount(current, account)) return
        drafts.put(conversation, typed)
    }

    private fun finish(conversation: String, outcome: ReplyOutcome, progress: Progress): ReplyOutcome {
        progress.settled = outcome
        notifier.reply(conversation, outcome, textMode())
        return outcome
    }

    private suspend fun markReadIfStillShown(conversation: String, account: String) {
        val shown = state().announced[conversation] ?: return
        withTimeoutOrNull(followUpTimeoutMillis) {
            val page = (conversations.messages(conversation, offset = 0, pageSize = CHECK_PAGE) as? ApiResult.Ok)?.value ?: return@withTimeoutOrNull
            val newestByOthers = page.items.firstOrNull { m -> m.author?.username?.equals(account, ignoreCase = true) == false }?.uuid
            if (newestByOthers != shown) return@withTimeoutOrNull
            if (conversations.markRead(conversation) is ApiResult.Ok) onMarkedRead(conversation)
        }
    }

    companion object {

        const val SEND_TIMEOUT_MILLIS = 6_000L
        const val FOLLOW_UP_TIMEOUT_MILLIS = 2_000L

        const val TOTAL_TIMEOUT_MILLIS = 8_500L
        const val CHECK_PAGE = 5
    }
}

internal fun ApiError.isUnknownOutcome(): Boolean = this is ApiError.Network || this is ApiError.Server || this is ApiError.Decoding

class MessageReplyReceiver : BroadcastReceiver(), KoinComponent {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != PendingIntentKind.Reply.action) return
        val data = intent.dataString
        val extra = intent.getStringExtra(PendingIntentSpec.EXTRA_CONVERSATION)

        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(REPLY_INPUT_KEY)
        val pending = goAsync()
        scope.launch {
            try {

                get<ReplyHandler>().handle(data, extra, text)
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
