package pl.hejtownik.android.notifications

import pl.hejtownik.android.messages.UnreadMessagesStore
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.standing.toBanNotice
import pl.hejtownik.android.profile.toViewerAccount
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.repo.UserRepository

class UnreadCountRefresher(
    private val users: UserRepository,
    private val store: UnreadNotificationsStore,
    private val viewer: ViewerStore,
    private val currentUser: (() -> String?)? = null,
    private val unreadMessages: UnreadMessagesStore = UnreadMessagesStore(),
    private val clock: kotlin.time.Clock = kotlin.time.Clock.System,
) {

    suspend fun refresh(): Boolean {
        val askedAs = currentUser?.invoke()
        val epoch = store.epoch
        val result = users.me()
        if (currentUser != null) {
            val now = currentUser.invoke()
            if (now == null || now != askedAs) return true
        }
        return when (result) {
            is ApiResult.Ok -> {

                if (store.epoch == epoch) store.set(result.value.numUnreadNotifications)
                unreadMessages.set(result.value.numUnreadConversations)
                viewer.setAccount(result.value.toViewerAccount())

                viewer.setBan(result.value.toBanNotice(clock.now()))
                true
            }
            is ApiResult.Err -> false
        }
    }
}
