package pl.hejtownik.android.settings

import pl.hejtownik.android.commandcenter.CommandCenterGate
import pl.hejtownik.android.commandcenter.WidgetLayout
import pl.hejtownik.android.stats.HejtoStatsGate
import pl.hejtownik.core.livewatch.LiveCadence
import pl.hejtownik.core.livewatch.LiveProfile
import pl.hejtownik.core.livewatch.hot.StaffActivityRules
import pl.hejtownik.android.tinder.TinderGate
import pl.hejtownik.designsystem.component.ThrobberStyle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.feed.toFeedError
import pl.hejtownik.android.interact.InteractionRunner
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.interact.SnackbarMessage
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.interact.Toggle
import pl.hejtownik.android.route.view
import pl.hejtownik.android.trends.CommandCenterDataEraser
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RoutePolicy
import pl.hejtownik.android.interact.WriteKind
import pl.hejtownik.android.media.EmbedConsentEpoch
import pl.hejtownik.android.profile.ViewerAccount
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.community.CommunityPick
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.model.AccountFlag
import pl.hejtownik.core.model.AccountSettings
import pl.hejtownik.core.model.DefaultPostType
import pl.hejtownik.core.model.DefaultSort
import pl.hejtownik.core.repo.AccountSettingsChange
import pl.hejtownik.core.repo.AccountSettingsRepository
import pl.hejtownik.designsystem.theme.AvatarShape
import pl.hejtownik.designsystem.theme.CardDensity
import pl.hejtownik.designsystem.theme.CornerStyle
import pl.hejtownik.designsystem.theme.HejtoPalette

sealed interface AccountPanel {
    data object Guest : AccountPanel

    data object Loading : AccountPanel

    data class Failed(val error: FeedError) : AccountPanel

    data class Ready(val settings: AccountSettings) : AccountPanel
}

data class SettingsUiState(
    val local: LocalSettings = LocalSettings(),
    val accountName: String? = null,
    val account: AccountPanel = AccountPanel.Guest,
    val passwordStored: Boolean = false,
    val viewer: ViewerAccount? = null,
    val messaging: MessagingPanel = MessagingPanel(),
    val tinder: TinderPanel = TinderPanel(),
    val stats: StatsPanel = StatsPanel(),
    val moderator: Boolean = false,
    val admin: Boolean = false,
    val routeMode: RouteMode = RouteMode.Off,
)

data class TinderPanel(val enabled: Boolean = false)

data class StatsPanel(val enabled: Boolean = false)

class SettingsViewModel(
    private val accountSettings: AccountSettingsRepository,
    private val sessionManager: SessionManager,
    private val local: LocalSettingsStore,
    private val viewer: ViewerStore,
    private val runner: InteractionRunner,
    private val reportAccount: (AccountSettings) -> Unit = {},
    private val tinder: TinderGate? = null,
    private val stats: HejtoStatsGate? = null,
    private val route: RoutePolicy = RoutePolicy.Off,
    private val notices: SnackbarController? = null,
    private val commandCenterData: CommandCenterDataEraser? = null,
) : ViewModel() {

    private var sessionName: String? = (sessionManager.state.value as? SessionState.LoggedIn)?.username

    private val _state = MutableStateFlow(
        SettingsUiState(
            local = local.settings.value,
            accountName = nameOfAccount(),
            account = if (sessionName != null) AccountPanel.Loading else AccountPanel.Guest,
            viewer = viewer.account.value,
            routeMode = route.mode,
        ),
    )
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    private var loadJob: Job? = null

    init {
        viewModelScope.launch { local.settings.collect { settings -> _state.update { it.copy(local = settings) } } }
        viewModelScope.launch { viewer.moderatorLevel.collect { level ->
                _state.update { it.copy(moderator = CommandCenterGate.allows(level), admin = level.hasAtLeast(StaffActivityRules.BREAKDOWN_MIN_LEVEL)) }
            } }
        viewModelScope.launch {
            _state.map { (it.account as? AccountPanel.Ready)?.settings }.filterNotNull().distinctUntilChanged().collect(reportAccount)
        }
        tinder?.let { gate -> viewModelScope.launch { gate.enabled.collect { on -> _state.update { it.copy(tinder = TinderPanel(on)) } } } }
        stats?.let { gate -> viewModelScope.launch { gate.enabled.collect { on -> _state.update { it.copy(stats = StatsPanel(on)) } } } }
        viewModelScope.launch { route.view().collect { view -> _state.update { it.copy(routeMode = view.mode) } } }
        viewModelScope.launch { viewer.account.collect { account -> _state.update { it.copy(viewer = account) } } }
        viewModelScope.launch { viewer.username.collect { _state.update { it.copy(accountName = nameOfAccount()) } } }
        viewModelScope.launch {

            sessionManager.state.map { (it as? SessionState.LoggedIn)?.username }.distinctUntilChanged().collect { username ->
                sessionName = username
                if (username == null) {
                    loadJob?.cancel()
                    _state.update { it.copy(account = AccountPanel.Guest, accountName = null, passwordStored = false) }
                } else {
                    _state.update { it.copy(accountName = nameOfAccount()) }
                    load()
                    _state.update { it.copy(passwordStored = sessionManager.hasStoredPassword()) }
                }
            }
        }
    }

    private fun nameOfAccount(): String? = sessionName?.let { viewer.username.value ?: it }

    fun setTheme(choice: ThemeChoice) = local.update { it.copy(theme = choice) }

    fun setAmoled(on: Boolean) = local.update { it.copy(amoled = on) }

    fun setDynamicColor(on: Boolean) = local.update { it.copy(dynamicColor = on) }

    fun setPreviewsFromOtherSites(on: Boolean) = local.update { it.copy(previewsFromOtherSites = on) }

    fun setAnimatedAvatars(on: Boolean) = local.update { it.copy(animatedAvatars = on) }

    fun setAnimatedImages(choice: AnimatedImages) = local.update { it.copy(animatedImages = choice) }

    fun setThrobber(style: ThrobberStyle) = local.update { it.copy(throbber = style) }

    fun setEmbedPolicy(policy: EmbedPolicy) {

        EmbedConsentEpoch.bump()
        local.update { it.copy(embedPolicy = policy) }
    }

    fun setHomeView(choice: HomeChoice) = local.update { it.copy(homeView = choice) }

    fun setDefaultCommunity(pick: CommunityPick?) = local.update { it.copy(defaultCommunity = pick) }

    fun setCommandCenterProfile(profile: LiveProfile) = local.update { it.copy(commandCenter = it.commandCenter.copy(profile = profile)) }

    fun setStaffBreakdown(on: Boolean) = local.update { it.copy(commandCenter = it.commandCenter.copy(staffBreakdown = on)) }

    fun setCommandCenterDayCap(cap: Int?) = local.update {
        it.copy(commandCenter = it.commandCenter.copy(dayCap = cap?.coerceIn(LiveCadence.MIN_DAY_CAP, LiveCadence.MAX_DAY_CAP)))
    }

    fun setCommandCenterLayout(layout: WidgetLayout) = local.update {
        it.copy(commandCenter = it.commandCenter.copy(widgetOrder = layout.encodedOrder(), hiddenWidgets = layout.encodedHidden()))
    }

    fun clearCommandCenterData() {
        commandCenterData?.let { eraser -> viewModelScope.launch { eraser.erase() } }
    }

    fun setFontSize(choice: FontSizeChoice) = local.update { it.copy(fontSize = choice) }

    fun setInterfaceSize(choice: InterfaceSizeChoice) = local.update { it.copy(interfaceSize = choice) }

    fun setPalette(palette: HejtoPalette) = local.update { it.copy(dynamicColor = false, look = it.look.copy(palette = palette)) }

    fun setCardDensity(density: CardDensity) = local.update { it.copy(look = it.look.copy(density = density)) }

    fun setCornerStyle(corners: CornerStyle) = local.update { it.copy(look = it.look.copy(corners = corners)) }

    fun setAvatarShape(shape: AvatarShape) = local.update { it.copy(look = it.look.copy(avatarShape = shape)) }

    fun setShowCounters(on: Boolean) = local.update { it.copy(look = it.look.copy(showCounters = on)) }

    fun setShowRankBadges(on: Boolean) = local.update { it.copy(look = it.look.copy(showRankBadges = on)) }

    fun setNaturalFeedImages(on: Boolean) = local.update { it.copy(look = it.look.copy(naturalFeedImages = on)) }

    fun setCompactBars(on: Boolean) = local.update { it.copy(look = it.look.copy(compactBars = on)) }

    fun setMirrorBottomBar(on: Boolean) = local.update { it.copy(look = it.look.copy(mirrorBottomBar = on)) }

    fun setDoubleTapLike(on: Boolean) = local.update { it.copy(look = it.look.copy(doubleTapLike = on)) }

    fun setBannerSource(source: BannerSource) = local.update { it.copy(bannerSource = source) }

    fun resetAppearance() = local.update { it.withDefaultAppearance() }

    fun retry() = load()

    fun setFlag(flag: AccountFlag, value: Boolean, onRequireLogin: () -> Unit) = change(
        key = flag.wire,
        current = { it.get(flag) },
        set = { settings, wanted -> settings.with(flag, wanted) },
        wanted = value,
        change = AccountSettingsChange.flag(flag, value),
        onRequireLogin = onRequireLogin,
    )

    fun setDefaultSort(sort: DefaultSort, onRequireLogin: () -> Unit) {
        if (sort == DefaultSort.Unknown) return
        change(
            key = "default_sort",
            current = { it.defaultSort },
            set = { settings, wanted -> settings.copy(defaultSort = wanted) },
            wanted = sort,
            change = AccountSettingsChange.defaultSort(sort),
            onRequireLogin = onRequireLogin,
        )
    }

    fun setDefaultPostType(type: DefaultPostType, onRequireLogin: () -> Unit) {
        if (type == DefaultPostType.Unknown) return
        change(
            key = "default_post_type",
            current = { it.defaultPostType },
            set = { settings, wanted -> settings.copy(defaultPostType = wanted) },
            wanted = type,
            change = AccountSettingsChange.defaultPostType(type),
            onRequireLogin = onRequireLogin,
        )
    }

    fun forgetPassword() {
        viewModelScope.launch {
            sessionManager.forgetPassword()
            _state.update { it.copy(passwordStored = sessionManager.hasStoredPassword()) }
        }
    }

    fun enableStats() {
        viewModelScope.launch { stats?.enable() }
    }

    fun disableStats() {
        viewModelScope.launch { stats?.disable() }
    }

    fun enableTinder() {
        viewModelScope.launch { tinder?.enable() }
    }

    fun disableTinder() {
        viewModelScope.launch { tinder?.disable() }
    }

    fun deleteTinderData() {
        viewModelScope.launch { tinder?.deleteData() }
    }

    fun setQuestReminders(on: Boolean) = local.update { it.copy(elite = it.elite.copy(questReminders = on)) }

    fun lockElite(): Boolean {
        if (route.mode != RouteMode.Off) {
            notices?.show(SnackbarMessage(SnackbarText.EliteLockRefused))
            return false
        }
        local.update { it.withEliteLocked() }
        return true
    }

    private fun load() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _state.update { it.copy(account = AccountPanel.Loading) }
            val answer = accountSettings.settings()
            _state.update {
                it.copy(
                    account = when (answer) {
                        is ApiResult.Ok -> AccountPanel.Ready(answer.value)
                        is ApiResult.Err -> AccountPanel.Failed(answer.error.toFeedError())
                    },
                )
            }
        }
    }

    private fun <T> change(
        key: String,
        current: (AccountSettings) -> T,
        set: (AccountSettings, T) -> AccountSettings,
        wanted: T,
        change: AccountSettingsChange,
        onRequireLogin: () -> Unit,
    ) {
        var putBack: ((AccountSettings) -> AccountSettings)? = null
        runner.run(
            Toggle(
                key = "setting:$key",
                what = WriteKind.Setting,
                target = key,
                wantsOn = false,
                onRequireLogin = onRequireLogin,
                applyOptimistic = apply@{
                    val ready = _state.value.account as? AccountPanel.Ready ?: return@apply false
                    val before = current(ready.settings)
                    if (before == wanted) return@apply false
                    putBack = { settings -> set(settings, before) }
                    _state.update { it.copy(account = AccountPanel.Ready(set(ready.settings, wanted))) }
                    true
                },
                rollback = {
                    _state.update { state ->
                        val ready = state.account as? AccountPanel.Ready
                        val restore = putBack
                        if (ready != null && restore != null && current(ready.settings) == wanted) state.copy(account = AccountPanel.Ready(restore(ready.settings))) else state
                    }
                },
                write = { accountSettings.update(change) },
                alreadySoCounts = false,
            ),
        )
    }

    private companion object {
        const val NANOS_PER_MILLI = 1_000_000L
    }
}
