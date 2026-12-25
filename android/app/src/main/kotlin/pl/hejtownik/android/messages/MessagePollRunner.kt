package pl.hejtownik.android.messages

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import pl.hejtownik.android.messages.notify.ReplyItem
import pl.hejtownik.android.notifications.NotificationKind
import pl.hejtownik.android.notifications.NotificationStrings
import pl.hejtownik.android.notifications.toItem
import pl.hejtownik.android.settings.MessageTextMode
import pl.hejtownik.android.settings.MessagingSettings
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.model.MessagingAccess
import pl.hejtownik.core.model.Notification
import pl.hejtownik.core.repo.ConversationListStatus
import pl.hejtownik.core.repo.ConversationRepository
import pl.hejtownik.core.repo.NotificationRepository
import pl.hejtownik.core.repo.NotificationScope
import pl.hejtownik.core.repo.UserRepository
import pl.hejtownik.core.route.RouteBlockedException
import pl.hejtownik.core.route.RoutePolicy
import java.time.ZoneId
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

enum class PollOutcome { Done, Retry, Stop }

interface PollSession {
    suspend fun loggedInUser(): String?
}

interface PollNotifier {
    fun announceMessage(candidate: MessageCandidate, mode: MessageTextMode)
    fun announceReplies(items: List<ReplyItem>, mode: MessageTextMode)
}

class MessagePollRunner(
    private val session: PollSession,
    private val users: UserRepository,
    private val conversations: ConversationRepository,
    private val notifications: NotificationRepository,
    private val store: MessagingStateStore,
    private val settings: () -> MessagingSettings,
    private val isForeground: () -> Boolean,
    private val notifier: PollNotifier,
    private val notificationStrings: NotificationStrings,
    private val clock: Clock = Clock.System,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val route: RoutePolicy = RoutePolicy.Off,
) {
    suspend fun run(attempt: Int): PollOutcome {
        val wanted = settings()
        if (!wanted.anyKindOn) return PollOutcome.Done

        try {
            route.check()
        } catch (_: RouteBlockedException) {
            return if (attempt < MAX_NETWORK_RETRIES) PollOutcome.Retry else PollOutcome.Done
        }
        val user = session.loggedInUser() ?: return PollOutcome.Stop

        val known = store.state.value
        if (!MessagingState.sameAccount(known.account, user)) {

            store.commit { it.forAccount(user) }
            return PollOutcome.Done
        }

        val messagesWanted = wanted.messagingEnabledByUser && known.access == MessagingAccess.Verified
        if (!messagesWanted && !wanted.repliesEnabled) return PollOutcome.Done
        val now = clock.now()
        if (known.notBefore?.let { it > now } == true) return PollOutcome.Done

        val account = when (val result = users.me()) {
            is ApiResult.Ok -> result.value
            is ApiResult.Err -> return failed(result.error, attempt, user)
        }
        val unreadConversations = account.numUnreadConversations.coerceAtLeast(0)
        val unreadNotifications = account.numUnreadNotifications.coerceAtLeast(0)
        if (isForeground() || QuietHours.isQuiet(wanted.quietHours, now, zone())) {


            commitIfCurrent(user) { it.copy(unreadConversations = unreadConversations) }
            return PollOutcome.Done
        }

        if (messagesWanted && (unreadConversations > 0 || !known.baselined)) {
            when (val result = conversations.list(ConversationListStatus.Active, null, 0, LIST_PAGE)) {
                is ApiResult.Ok -> if (!announceMessages(result.value.items, user, known, wanted)) return PollOutcome.Done
                is ApiResult.Err -> return failed(result.error, attempt, user)
            }
        }
        if (wanted.repliesEnabled && (known.repliesWatermark == null || unreadNotifications > known.unreadNotifications)) {
            when (val result = notifications.list(1, NotificationScope.My, LIST_PAGE, refreshOn401 = false)) {
                is ApiResult.Ok -> if (!announceReplies(result.value.items, user, wanted)) return PollOutcome.Done
                is ApiResult.Err -> return failed(result.error, attempt, user)
            }
        }
        commitIfCurrent(user) { it.copy(unreadConversations = unreadConversations, unreadNotifications = unreadNotifications, notBefore = null) }
        return PollOutcome.Done
    }

    private fun stillCurrent(user: String, needsVerdict: Boolean): Boolean {
        val state = store.state.value
        return MessagingState.sameAccount(state.account, user) && (!needsVerdict || state.access == MessagingAccess.Verified)
    }

    private suspend fun commitIfCurrent(user: String, needsVerdict: Boolean = false, transform: (MessagingState) -> MessagingState) {
        store.commit { if (MessagingState.sameAccount(it.account, user) && (!needsVerdict || it.access == MessagingAccess.Verified)) transform(it) else it }
    }

    private suspend fun announceMessages(items: List<pl.hejtownik.core.model.Conversation>, user: String, known: MessagingState, wanted: MessagingSettings): Boolean {
        val selection = selectCandidates(items, user, known.announced, known.baselined)
        var toAnnounce = selection.candidates
        if (wanted.onlyFromFollowed && toAnnounce.isNotEmpty()) toAnnounce = onlyFollowed(toAnnounce)
        for (candidate in toAnnounce) {

            currentCoroutineContext().ensureActive()
            if (!stillCurrent(user, needsVerdict = true)) return false
            notifier.announceMessage(candidate, wanted.textMode)
        }

        commitIfCurrent(user, needsVerdict = true) { it.withSeen(selection.seen).copy(baselined = true) }
        return true
    }

    private suspend fun onlyFollowed(candidates: List<MessageCandidate>): List<MessageCandidate> {
        val verdicts = HashMap<String, Boolean>()
        for (sender in candidates.map { it.sender }.distinct()) {
            verdicts[sender] = when (val result = users.user(sender)) {
                is ApiResult.Ok -> result.value.isFollowed
                is ApiResult.Err -> true
            }
        }
        return candidates.filter { verdicts[it.sender] == true }
    }

    private suspend fun announceReplies(items: List<Notification>, user: String, wanted: MessagingSettings): Boolean {
        val watermark = store.state.value.repliesWatermark
        val newest = items.maxOfOrNull { it.createdAt }
        if (watermark != null) {
            val now = clock.now()
            val zoneNow = zone()
            val fresh = items.filter { n ->
                n.createdAt > watermark && !isMessageNotification(n)
            }.map { it.toItem(now, zoneNow, notificationStrings) }
                .filter { it.unread && (it.kind == NotificationKind.Comment || it.kind == NotificationKind.Mention) }
            if (fresh.isNotEmpty()) {
                currentCoroutineContext().ensureActive()
                if (!stillCurrent(user, needsVerdict = false)) return false
                notifier.announceReplies(fresh.map { ReplyItem(it.title, it.excerpt, it.target) }, wanted.textMode)
            }
        }

        val next = listOfNotNull(watermark, newest).maxOrNull() ?: clock.now()
        commitIfCurrent(user) { it.copy(repliesWatermark = next) }
        return true
    }

    private fun isMessageNotification(notification: Notification): Boolean {
        val labels = listOfNotNull(notification.resourceName, notification.type, notification.groupType).map { it.lowercase() }
        return labels.any { "conversation" in it || "message" in it }
    }

    private suspend fun failed(error: ApiError, attempt: Int, user: String): PollOutcome = when (error) {
        is ApiError.RateLimited -> {
            val wait = (error.retryAfter ?: DEFAULT_RATE_LIMIT_WAIT).coerceIn(MIN_RATE_LIMIT_WAIT, MAX_RATE_LIMIT_WAIT)
            commitIfCurrent(user) { it.copy(notBefore = clock.now() + wait) }
            PollOutcome.Done
        }

        is ApiError.Network -> if (attempt < MAX_NETWORK_RETRIES) PollOutcome.Retry else PollOutcome.Done
        else -> PollOutcome.Done
    }

    companion object {
        const val LIST_PAGE = 20

        const val MAX_NETWORK_RETRIES = 1
        val DEFAULT_RATE_LIMIT_WAIT: Duration = 15.minutes
        val MIN_RATE_LIMIT_WAIT: Duration = 1.minutes
        val MAX_RATE_LIMIT_WAIT: Duration = 1.hours
    }
}
