package pl.hejtownik.android.messages

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.model.MessagingAccess
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes

class UnreadMessagesStore {
    private val _count = MutableStateFlow(0)
    val count: StateFlow<Int> = _count.asStateFlow()

    private val openedHere = LinkedHashSet<String>()

    @Synchronized
    fun set(count: Int) {
        openedHere.clear()
        _count.value = count.coerceAtLeast(0)
    }

    fun decrement() {
        _count.value = (_count.value - 1).coerceAtLeast(0)
    }

    @Synchronized
    fun noteOpened(uuid: String) {
        if (openedHere.add(uuid)) _count.value = (_count.value - 1).coerceAtLeast(0)
    }

    @Synchronized
    fun undoOpened(uuid: String) {
        if (openedHere.remove(uuid)) _count.value = _count.value + 1
    }
}

class MessagingAccessStore(
    private val clock: Clock = Clock.System,

    private val persist: MessagingStateStore? = null,
) {
    private val _access = MutableStateFlow<MessagingAccess>(MessagingAccess.Unknown)
    val access: StateFlow<MessagingAccess> = _access.asStateFlow()

    private var account: String? = null

    @Synchronized
    fun bind(account: String?) {
        if (account.sameAccountAs(this.account)) return
        this.account = account
        if (account == null || persist == null) {
            _access.value = MessagingAccess.Unknown
            return
        }
        val stored = persist.state.value
        if (MessagingState.sameAccount(stored.account, account)) {
            _access.value = stored.access
        } else {
            _access.value = MessagingAccess.Unknown
            persist.update { it.forAccount(account) }
        }
    }

    @Synchronized
    fun set(account: String, access: MessagingAccess) {
        if (!account.sameAccountAs(this.account)) return
        _access.value = access
        persist?.update { it.forAccount(account).copy(access = access) }
    }

    fun mayProbe(): Boolean = when (val known = _access.value) {
        MessagingAccess.Unknown -> true
        MessagingAccess.Verified -> false
        is MessagingAccess.NoAccess -> known.at?.let { clock.now() - it >= RECHECK_AFTER } ?: true
    }

    private fun String?.sameAccountAs(other: String?): Boolean = this != null && other != null && equals(other, ignoreCase = true) || this == null && other == null

    companion object {
        val RECHECK_AFTER = 1.days
    }
}

class PollBackoff(private val baseMillis: Long, private val maxMillis: Long = MAX_MILLIS) {
    private var failures = 0

    fun afterSuccess(): Long {
        failures = 0
        return baseMillis
    }

    fun afterFailure(error: ApiError?): Long {
        failures = (failures + 1).coerceAtMost(MAX_DOUBLINGS)
        val backedOff = (baseMillis shl failures).coerceAtMost(maxMillis)
        val hint = (error as? ApiError.RateLimited)?.retryAfter?.inWholeMilliseconds?.coerceIn(0L, MAX_HINT_MILLIS) ?: 0L
        return maxOf(backedOff, hint)
    }

    companion object {
        const val MAX_MILLIS = 120_000L
        val MAX_HINT_MILLIS = 10.minutes.inWholeMilliseconds
        private const val MAX_DOUBLINGS = 10
    }
}
