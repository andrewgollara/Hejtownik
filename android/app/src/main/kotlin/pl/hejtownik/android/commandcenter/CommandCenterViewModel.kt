package pl.hejtownik.android.commandcenter

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.interact.SnackbarMessage
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.settings.LocalSettingsStore
import pl.hejtownik.core.livewatch.LiveProfile
import pl.hejtownik.core.livewatch.LiveSource
import pl.hejtownik.core.livewatch.hot.StaffActivityRules
import pl.hejtownik.core.livewatch.RefreshResult
import pl.hejtownik.core.watch.ContentKind
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@Immutable
sealed interface CommandCenterScreenState {
    data object Closed : CommandCenterScreenState

    @Immutable
    data class Ready(val state: CommandCenterState, val notice: CommandCenterNotice? = null, val profile: LiveProfile) : CommandCenterScreenState
}

enum class CommandCenterNotice { JustRefreshed }

class CommandCenterViewModel(
    private val sessions: CommandCenterSessions,
    private val viewer: ViewerStore,
    private val settings: LocalSettingsStore,
    private val messages: SnackbarController,
    private val idleClose: Duration = IDLE_CLOSE,
    private val badge: PulseBadge = PulseBadge(),
) : ViewModel() {

    private val current = MutableStateFlow<CommandCenterSession?>(null)
    private val markState = MutableStateFlow(PanelMarks.None)
    private var lastModeration: Pair<Boolean, String>? = null
    private val notice = MutableStateFlow<CommandCenterNotice?>(null)
    private var openedFor: String? = null
    private var screenStarted = false
    private var noticeJob: Job? = null
    private var idleJob: Job? = null
    private var lastAllowed = false
    private var lastAccount: String? = null
    private var reconciled = false
    private var roleLostSaid = false

    val state: StateFlow<CommandCenterScreenState> = combine(
        current.flatMapLatest { session -> session?.state ?: flowOf(null) },
        notice,
        settings.settings.map { it.commandCenter.profile }.distinctUntilChanged(),
    ) { state, note, profile -> if (state == null) CommandCenterScreenState.Closed else CommandCenterScreenState.Ready(state, note, profile) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, CommandCenterScreenState.Closed)

    val widgets: StateFlow<LiveWidgets> = current.flatMapLatest { session ->
        val feed = session?.feed ?: return@flatMapLatest flowOf(LiveWidgets.Empty)
        combine(feed.reports, feed.posts, feed.comments, feed.decisions, ::LiveWidgets)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, LiveWidgets.Empty)

    val allowed: StateFlow<Boolean> = viewer.moderatorLevel.map { CommandCenterGate.allows(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, CommandCenterGate.allows(viewer.moderatorLevel.value))

    val staffAccess: StateFlow<StaffAccess> = combine(viewer.moderatorLevel, settings.settings.map { it.commandCenter.staffBreakdown }.distinctUntilChanged(), ::StaffAccess)
        .stateIn(viewModelScope, SharingStarted.Eagerly, StaffAccess(viewer.moderatorLevel.value, settings.settings.value.commandCenter.staffBreakdown))

    val visibleWidgets: StateFlow<Set<CommandCenterWidget>> = viewer.moderatorLevel.map { CommandCenterGate.visibleWidgets(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, CommandCenterGate.visibleWidgets(viewer.moderatorLevel.value))

    val layout: StateFlow<WidgetLayout> = settings.settings.map { WidgetLayout.of(it.commandCenter.widgetOrder, it.commandCenter.hiddenWidgets) }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, settings.settings.value.commandCenter.let { WidgetLayout.of(it.widgetOrder, it.hiddenWidgets) })

    val marks: StateFlow<PanelMarks> = markState.asStateFlow()

    fun markSeen(keys: Collection<String>) {
        if (keys.isEmpty() || current.value == null) return
        markState.update { it.withSeen(keys) }
    }

    fun moderationRequested(isComment: Boolean, id: String) {
        lastModeration = isComment to id
    }

    fun moderationDone() {
        val (isComment, id) = lastModeration ?: return
        lastModeration = null
        if (current.value != null) markState.update { it.withHandled(handledKeyOf(isComment, id)) }
    }

    val watchActions: WatchActions = object : WatchActions {
        private fun told(result: (WatchChange) -> Unit): (WatchChange) -> Unit = { change ->
            when (change) {
                WatchChange.Saved -> Unit
                WatchChange.NotKept -> messages.show(SnackbarMessage(SnackbarText.WatchChangeFailed(notKept = true)))
                WatchChange.Unavailable -> messages.show(SnackbarMessage(SnackbarText.WatchChangeFailed(notKept = false)))
            }
            result(change)
        }

        private fun unavailable(result: (WatchChange) -> Unit) = told(result)(WatchChange.Unavailable)

        override fun ignoreAuthor(username: String, until: Instant?, result: (WatchChange) -> Unit) {
            val actions = current.value?.watchActions
            if (actions == null) unavailable(result) else actions.ignoreAuthor(username, until, told(result))
        }

        override fun ignoreThread(slug: String, until: Instant, result: (WatchChange) -> Unit) {
            val actions = current.value?.watchActions
            if (actions == null) unavailable(result) else actions.ignoreThread(slug, until, told(result))
        }

        override fun snoozeWord(entryId: String, until: Instant, result: (WatchChange) -> Unit) {
            val actions = current.value?.watchActions
            if (actions == null) unavailable(result) else actions.snoozeWord(entryId, until, told(result))
        }

        override fun falseAlarm(key: String) = current.value?.watchActions?.falseAlarm(key) ?: Unit

        override fun addException(key: String, entryId: String, matched: String, kind: ContentKind, result: (ExceptionOutcome) -> Unit) {
            val actions = current.value?.watchActions
            if (actions == null) result(ExceptionOutcome.Unavailable) else actions.addException(key, entryId, matched, kind, result)
        }
    }

    init {
        viewModelScope.launch {
            combine(viewer.moderatorLevel, viewer.username) { level, name -> CommandCenterGate.allows(level) to name?.lowercase() }
                .distinctUntilChanged()
                .collect { (allowed, account) -> reconcile(allowed, account) }
        }
        viewModelScope.launch {

            viewer.moderatorLevel.map { it.hasAtLeast(StaffActivityRules.BREAKDOWN_MIN_LEVEL) }.distinctUntilChanged().collect { admin ->
                if (!admin) current.value?.feed?.clearStaffNames()
            }
        }
        viewModelScope.launch {
            settings.settings.map { it.commandCenter.profile }.distinctUntilChanged().collect { current.value?.setProfile(it) }
        }
        viewModelScope.launch {
            settings.settings.map { it.commandCenter.dayCap }.distinctUntilChanged().collect { current.value?.setDayCap(it) }
        }
        viewModelScope.launch {

            state.collect { screen ->
                val ready = screen as? CommandCenterScreenState.Ready
                val reportsAt = ready?.state?.status?.sources?.get(LiveSource.Reports)?.lastSuccessAt
                if (ready == null || reportsAt == null) badge.clear() else badge.publish(ready.state.pulse.pending.value, reportsAt)
            }
        }
    }

    private fun reconcile(allowed: Boolean, account: String?) {
        val before = lastAccount
        val wasAllowed = lastAllowed
        val first = !reconciled
        reconciled = true
        lastAllowed = allowed
        lastAccount = account
        val session = current.value
        if (!allowed) {
            session?.close()
            current.value = null
            openedFor = null
            markState.value = PanelMarks.None
            val lostIt = account != null && (first || (wasAllowed && before == account))
            if (!roleLostSaid && lostIt) {
                roleLostSaid = true
                messages.show(SnackbarMessage(SnackbarText.ModeratorRoleLost))
            }
            return
        }
        roleLostSaid = false
        if (session != null && openedFor == account) return
        session?.close()
        val fresh = sessions.open(settings.settings.value.commandCenter.profile)
        fresh.setDayCap(settings.settings.value.commandCenter.dayCap)
        openedFor = account
        markState.value = PanelMarks.None
        current.value = fresh
        fresh.start()
        fresh.setScreenStarted(screenStarted)
    }

    fun setScreenStarted(started: Boolean) {
        screenStarted = started
        idleJob?.cancel()
        idleJob = null
        if (started) {
            if (current.value == null && lastAllowed) reconcile(lastAllowed, lastAccount)
        } else if (current.value != null) {
            idleJob = viewModelScope.launch {
                delay(idleClose)
                current.value?.close()
                current.value = null
                openedFor = null
                markState.value = PanelMarks.None
            }
        }
        current.value?.setScreenStarted(started)
    }

    fun refresh() {
        when (current.value?.refresh()) {
            RefreshResult.TooSoon -> showNotice(CommandCenterNotice.JustRefreshed)
            else -> Unit
        }
    }

    fun togglePause() {
        current.value?.togglePause()
    }

    fun setProfile(profile: LiveProfile) = settings.update { it.copy(commandCenter = it.commandCenter.copy(profile = profile)) }

    fun touch() {
        current.value?.touch()
    }

    fun retrySession() {
        current.value?.retrySession()
    }

    private fun showNotice(value: CommandCenterNotice) {
        notice.value = value
        noticeJob?.cancel()
        noticeJob = viewModelScope.launch {
            delay(NOTICE_FOR)
            notice.value = null
        }
    }

    override fun onCleared() {
        current.value?.close()
        current.value = null
        badge.clear()
        super.onCleared()
    }

    private companion object {
        val NOTICE_FOR: Duration = 2.seconds
        val IDLE_CLOSE: Duration = 10.minutes
    }
}
