package pl.hejtownik.android.messages.notify

import pl.hejtownik.android.messages.MessagingState
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.model.MessagingAccess

sealed interface IntentVerdict {

    class Accept(val conversation: String, val account: String) : IntentVerdict {
        override fun toString(): String = "Accept(conversation=$conversation)"
    }

    data object Drop : IntentVerdict
}

object ReceiverGuard {
    fun check(data: String?, extra: String?, session: SessionState, state: MessagingState): IntentVerdict {
        val conversation = PendingIntentSpec.parseConversationId(data, extra) ?: return IntentVerdict.Drop
        val login = session as? SessionState.LoggedIn ?: return IntentVerdict.Drop

        if (state.account != null && !MessagingState.sameAccount(state.account, login.username)) return IntentVerdict.Drop
        return IntentVerdict.Accept(conversation, login.username)
    }

    fun checkStrict(data: String?, extra: String?, session: SessionState, state: MessagingState): IntentVerdict {
        val conversation = PendingIntentSpec.parseConversationId(data, extra) ?: return IntentVerdict.Drop
        val login = session as? SessionState.LoggedIn ?: return IntentVerdict.Drop
        if (state.account == null || !MessagingState.sameAccount(state.account, login.username)) return IntentVerdict.Drop
        if (state.access != MessagingAccess.Verified) return IntentVerdict.Drop
        return IntentVerdict.Accept(conversation, login.username)
    }

    fun unknownIsPending(session: SessionState): Boolean = session is SessionState.Unknown
}
