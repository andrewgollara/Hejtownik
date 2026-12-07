package pl.hejtownik.android.settings

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.feed.toFeedError
import pl.hejtownik.android.messages.BubbleOffer
import pl.hejtownik.android.messages.BubbleOfferState
import pl.hejtownik.android.messages.BubbleOfferTrigger
import pl.hejtownik.android.messages.MessagingAccessStore
import pl.hejtownik.android.messages.MessagingCleanup
import pl.hejtownik.android.messages.MessagingState
import pl.hejtownik.android.messages.MessagingStateStore
import pl.hejtownik.android.messages.notify.BubbleDiagnosis
import pl.hejtownik.android.messages.notify.BubbleLink
import pl.hejtownik.android.messages.notify.BubblePolicy
import pl.hejtownik.android.messages.notify.SystemNotificationStatus
import pl.hejtownik.android.ui.messages.ConsentInputs
import pl.hejtownik.android.ui.messages.onEnablePressed
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.model.MessagingAccess
import pl.hejtownik.core.repo.ConversationListStatus
import pl.hejtownik.core.repo.ConversationRepository

sealed interface MessagingNotice {
    data object None : MessagingNotice

    data object Checking : MessagingNotice

    data class Checked(val unreadConversations: Int, val atLeast: Boolean = false) : MessagingNotice

    data class Failed(val error: FeedError) : MessagingNotice

    data object NoAccess : MessagingNotice

    data object TooSoon : MessagingNotice

    data object Cleared : MessagingNotice

    data object TestBubbleSent : MessagingNotice

    data object TestBubbleNotPosted : MessagingNotice
}

data class MessagingPanel(
    val settings: MessagingSettings = MessagingSettings(),
    val access: MessagingAccess = MessagingAccess.Unknown,
    val permissionRequired: Boolean = false,
    val system: SystemNotificationStatus = SystemNotificationStatus(),
    val bubblesAvailable: Boolean = false,
    val offer: BubbleOfferState = BubbleOfferState.Hidden,
    val notice: MessagingNotice = MessagingNotice.None,
) {
    private val noAccess: Boolean get() = access is MessagingAccess.NoAccess

    val appBlockedBySystem: Boolean get() = settings.anyKindOn && !system.appAllowed

    val messagesUnchecked: Boolean get() = settings.messagingEnabledByUser && access == MessagingAccess.Unknown

    val messagesSwitchEnabled: Boolean get() = !noAccess || settings.messagingEnabledByUser

    val repliesSwitchEnabled: Boolean get() = true

    val timingRowsEnabled: Boolean get() = settings.anyKindOn

    val messageRowsEnabled: Boolean get() = settings.messagingEnabledByUser

    val messagesChannelOff: Boolean get() = system.appAllowed && !system.messagesChannelOn

    val repliesChannelOff: Boolean get() = system.appAllowed && !system.repliesChannelOn

    val bubbleLink: BubbleLink get() = if (!bubblesAvailable) BubbleLink.PlatformTooOld else BubbleDiagnosis.firstMissing(BubblePolicy.MIN_SDK, settings, system)

    val testBubbleLink: BubbleLink get() = if (!bubblesAvailable) BubbleLink.PlatformTooOld else BubbleDiagnosis.firstMissingForTest(BubblePolicy.MIN_SDK, system)

    val bubbleSystemNote: BubbleOfferState get() = BubbleOffer.stateFor(settings.bubblesEnabled, system.bubblesAllowed)
}

class MessagingSettingsViewModel(
    private val local: LocalSettingsStore,
    private val stateStore: MessagingStateStore,
    private val accessStore: MessagingAccessStore,
    private val conversations: ConversationRepository,
    private val sessionManager: SessionManager,
    private val cleanup: MessagingCleanup,

    private val recheck: () -> Unit,
    private val readSystem: () -> SystemNotificationStatus,

    private val postTestBubble: () -> Boolean = { false },

    private val appScope: CoroutineScope,
    private val sdk: Int = Build.VERSION.SDK_INT,
) : ViewModel() {

    private var account: String? = (sessionManager.state.value as? SessionState.LoggedIn)?.username

    private val _state = MutableStateFlow(
        MessagingPanel(
            settings = local.settings.value.messaging,
            access = accessStore.access.value,
            permissionRequired = sdk >= Build.VERSION_CODES.TIRAMISU,
            system = readSystem(),
            bubblesAvailable = BubblePolicy.available(sdk),
        ),
    )
    val state: StateFlow<MessagingPanel> = _state.asStateFlow()

    init {
        accessStore.bind(account)
        _state.update { it.copy(access = accessStore.access.value) }
        viewModelScope.launch { local.settings.map { it.messaging }.distinctUntilChanged().collect { messaging -> _state.update { it.copy(settings = messaging) } } }
        viewModelScope.launch { accessStore.access.collect { access -> _state.update { it.copy(access = access) } } }
        viewModelScope.launch {
            sessionManager.state.map { (it as? SessionState.LoggedIn)?.username }.distinctUntilChanged().collect { user ->

                if (user.equals(account, ignoreCase = true)) return@collect
                account = user
                accessStore.bind(user)
                _state.update { it.copy(access = accessStore.access.value, offer = BubbleOfferState.Hidden, notice = MessagingNotice.None) }
            }
        }
    }

    private fun changeMessaging(transform: (MessagingSettings) -> MessagingSettings) {
        _state.update { it.copy(notice = MessagingNotice.None) }
        local.update { it.copy(messaging = transform(it.messaging)) }
    }

    fun setMessagesEnabled(on: Boolean): Boolean {
        changeMessaging { it.copy(messagingEnabledByUser = on) }
        if (!on) {
            takeDownNotificationsWhenNothingIsWanted()
            return false
        }
        probeWhenUnknown()
        return mustAskForPermission()
    }

    fun setRepliesEnabled(on: Boolean): Boolean {
        changeMessaging { it.copy(repliesEnabled = on) }
        if (!on) {
            takeDownNotificationsWhenNothingIsWanted()
            return false
        }
        return mustAskForPermission()
    }

    private fun mustAskForPermission(): Boolean = onEnablePressed(
        ConsentInputs(
            loggedIn = account != null,
            access = accessStore.access.value,
            consent = true,
            dismissed = false,
            permissionRequired = _state.value.permissionRequired,
            permissionGranted = readSystem().appAllowed,
        ),
    ).requestPermission

    private fun takeDownNotificationsWhenNothingIsWanted() {
        if (!local.settings.value.messaging.anyKindOn) cleanup.cancelNotifications()
    }

    private fun probeWhenUnknown() {
        if (account == null || accessStore.access.value != MessagingAccess.Unknown || !accessStore.mayProbe()) return
        probe(thenList = false)
    }

    fun onSystemChanged() {
        _state.update { it.copy(system = readSystem()) }
        recheck()
    }

    fun setOnlyFromFollowed(on: Boolean) = changeMessaging { it.copy(onlyFromFollowed = on) }

    fun setQuietHoursEnabled(on: Boolean) = changeMessaging { it.copy(quietHours = it.quietHours.copy(enabled = on)) }

    fun setQuietFrom(minute: Int) = changeMessaging { it.copy(quietHours = it.quietHours.copy(fromMinute = QuietHoursSetting.minuteOrDefault(minute, it.quietHours.fromMinute))) }

    fun setQuietTo(minute: Int) = changeMessaging { it.copy(quietHours = it.quietHours.copy(toMinute = QuietHoursSetting.minuteOrDefault(minute, it.quietHours.toMinute))) }

    fun setPollInterval(interval: PollInterval) = changeMessaging { it.copy(pollInterval = interval) }

    fun setTextMode(mode: MessageTextMode) = changeMessaging { it.copy(textMode = mode) }

    fun setBubbles(on: Boolean) {
        if (!on) {
            changeMessaging { it.copy(bubblesEnabled = false) }
            _state.update { it.copy(offer = BubbleOfferState.Hidden) }
            return
        }
        val settings = local.settings.value.messaging
        val ask = BubbleOffer.shouldOffer(sdk, settings.bubblesEnabled, stateStore.state.value.bubbleOffered, BubbleOfferTrigger.Settings)
        if (ask) _state.update { it.copy(offer = BubbleOfferState.Asking, notice = MessagingNotice.None, system = readSystem()) }
    }

    fun sendTestBubble() {
        val system = readSystem()
        _state.update { it.copy(system = system) }
        val posted = _state.value.testBubbleLink == BubbleLink.Ready && postTestBubble()
        _state.update { it.copy(notice = if (posted) MessagingNotice.TestBubbleSent else MessagingNotice.TestBubbleNotPosted) }
    }

    fun answerBubbleOffer(yes: Boolean) {
        val answer = BubbleOffer.answer(yes, readSystem().bubblesAllowed)
        if (answer.enable) changeMessaging { it.copy(bubblesEnabled = true) }
        val name = account
        if (answer.markOffered && name != null) stateStore.update { it.forAccount(name).withBubbleOffered() }

        val next = if (answer.state == BubbleOfferState.EnabledButSystemOff) answer.state else BubbleOfferState.Hidden
        _state.update { it.copy(offer = next, system = readSystem()) }
    }

    fun dismissBubbleOffer() {
        if (_state.value.offer == BubbleOfferState.Asking) answerBubbleOffer(false) else _state.update { it.copy(offer = BubbleOfferState.Hidden) }
    }

    fun checkNow() {
        if (account == null || _state.value.notice == MessagingNotice.Checking) return
        when {
            accessStore.access.value == MessagingAccess.Verified -> list()
            accessStore.mayProbe() -> probe(thenList = true)
            else -> _state.update { it.copy(notice = if (accessStore.access.value is MessagingAccess.NoAccess) MessagingNotice.TooSoon else MessagingNotice.None) }
        }
    }

    private fun probe(thenList: Boolean) {
        val askedFor = account ?: return
        if (thenList) _state.update { it.copy(notice = MessagingNotice.Checking) }
        viewModelScope.launch {
            when (val result = conversations.checkAccess()) {
                is ApiResult.Ok -> {
                    if (!askedFor.equals(account, ignoreCase = true)) return@launch
                    accessStore.set(askedFor, result.value)
                    when {
                        result.value is MessagingAccess.NoAccess -> _state.update { it.copy(notice = MessagingNotice.NoAccess) }
                        thenList -> list()
                    }
                }
                is ApiResult.Err -> _state.update { it.copy(notice = MessagingNotice.Failed(result.error.toFeedError())) }
            }
        }
    }

    private fun list() {
        val askedFor = account ?: return
        _state.update { it.copy(notice = MessagingNotice.Checking) }
        viewModelScope.launch {
            val notice = when (val result = conversations.list(ConversationListStatus.Active, null, 0, CHECK_PAGE_SIZE)) {
                is ApiResult.Ok -> result.value.items.count { !it.isRead }.let { MessagingNotice.Checked(it, atLeast = it >= CHECK_PAGE_SIZE) }
                is ApiResult.Err -> MessagingNotice.Failed(result.error.toFeedError())
            }
            if (askedFor.equals(account, ignoreCase = true)) _state.update { it.copy(notice = notice) }
        }
    }

    fun clearData() {
        val name = account
        val before = stateStore.state.value.access
        appScope.launch {
            stateStore.commit { MessagingState(account = it.account ?: name) }
            cleanup.cancelNotifications()
            cleanup.removeShortcutsAndDrafts()
            stateStore.commit { if (MessagingState.sameAccount(it.account, name)) it.copy(access = before) else it }
            _state.update { it.copy(notice = MessagingNotice.Cleared, offer = BubbleOfferState.Hidden) }
        }
    }

    private companion object {

        const val CHECK_PAGE_SIZE = 20
    }
}
