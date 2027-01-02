package pl.hejtownik.android.di

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.core.qualifier.named
import org.koin.dsl.module
import pl.hejtownik.android.comment.CommentComposerViewModel
import pl.hejtownik.android.detail.FocusComment
import pl.hejtownik.android.detail.PostDetailViewModel
import pl.hejtownik.android.detail.SimilarPostsViewModel
import pl.hejtownik.android.feed.ContentPreferencesSource
import pl.hejtownik.android.feed.FeedStrings
import pl.hejtownik.android.feed.FeedViewModel
import pl.hejtownik.android.feed.ResourceFeedStrings
import pl.hejtownik.android.feed.SavedPostsViewModel
import pl.hejtownik.android.feed.VideoFeedViewModel
import pl.hejtownik.android.community.CommunitiesHubViewModel
import pl.hejtownik.android.community.CommunityPageViewModel
import pl.hejtownik.android.community.CommunityPostsViewModel
import pl.hejtownik.android.community.CommunityPickerViewModel
import pl.hejtownik.android.taglists.TagListsViewModel
import pl.hejtownik.android.feed.TagPickerViewModel
import pl.hejtownik.android.image.ContentResolverImageReader
import pl.hejtownik.android.interact.InteractionRunner
import pl.hejtownik.android.interact.PostInteractions
import pl.hejtownik.android.interact.PostStateStore
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.image.createMediaSaveClient
import pl.hejtownik.android.image.routedImageEngine
import pl.hejtownik.android.automation.questAutomationModules
import pl.hejtownik.android.route.HttpTunnelPortSource
import pl.hejtownik.android.route.LazyWebViewGate
import pl.hejtownik.android.route.RouteSettingsViewModel
import pl.hejtownik.android.route.RouteWebViewGuard
import pl.hejtownik.android.route.WebViewGate
import pl.hejtownik.android.route.platformWebViewProxy
import pl.hejtownik.android.route.view
import pl.hejtownik.android.route.RouteModeStore
import pl.hejtownik.android.route.RouteSwitcher
import pl.hejtownik.android.route.TorHeldNotice
import pl.hejtownik.android.route.TorOffer
import pl.hejtownik.android.route.RoutedPlayers
import pl.hejtownik.android.route.createTorModuleManager
import pl.hejtownik.android.route.RouteEngine
import pl.hejtownik.android.route.defaultRouteEngines
import pl.hejtownik.android.route.torKeptInBackground
import pl.hejtownik.android.route.platformTorEngine
import pl.hejtownik.android.route.torEngineFor
import pl.hejtownik.android.route.torModuleManagerFor
import pl.hejtownik.android.BuildConfig
import pl.hejtownik.android.route.proxy.PrefsProxyEndpointStore
import pl.hejtownik.android.route.proxy.ProxyRoute
import pl.hejtownik.android.route.wg.WgConfigStore
import pl.hejtownik.android.route.wg.WireGuardRoute
import pl.hejtownik.android.route.wg.platformTunnelBackend
import pl.hejtownik.core.livewatch.source.liveReads
import pl.hejtownik.core.route.RouteController
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RoutePolicy
import pl.hejtownik.core.route.RouteProbe
import pl.hejtownik.android.mediasave.KtorMediaFetcher
import pl.hejtownik.android.mediasave.MediaSaveViewModel
import pl.hejtownik.android.mediasave.MediaSaver
import pl.hejtownik.android.mediasave.MediaStoreGallery
import pl.hejtownik.android.mediasave.VIDEO_SAVE_MAX_BYTES
import pl.hejtownik.android.login.LoginViewModel
import pl.hejtownik.android.messages.ConversationStarter
import pl.hejtownik.android.messages.DataStoreMessagingState
import pl.hejtownik.android.messages.ForegroundState
import pl.hejtownik.android.messages.ImageUploader
import pl.hejtownik.android.messages.MessagePollRunner
import pl.hejtownik.android.messages.MessageSeen
import pl.hejtownik.android.messages.MessagingCoordinator
import pl.hejtownik.android.messages.MessagingStateStore
import pl.hejtownik.android.messages.PollSession
import pl.hejtownik.android.messages.SessionPollSession
import pl.hejtownik.android.messages.SystemNotificationPermission
import pl.hejtownik.android.messages.WorkManagerScheduler
import pl.hejtownik.android.messages.notify.NotificationAdapter
import pl.hejtownik.android.messages.notify.ShortcutAdapter
import pl.hejtownik.android.messages.notify.ShortcutStore
import pl.hejtownik.android.messages.DefaultMessagingCleanup
import pl.hejtownik.android.editor.DraftPersistence
import pl.hejtownik.android.editor.KnownPeople
import pl.hejtownik.android.editor.KnownPeopleForgetter
import pl.hejtownik.android.editor.PreferencesDraftPersistence
import pl.hejtownik.android.messages.DraftStore
import pl.hejtownik.android.messages.MarkReadHandler
import pl.hejtownik.android.messages.MessagingCleanup
import pl.hejtownik.android.messages.ReceiverNotifier
import pl.hejtownik.android.messages.ReceiverSession
import pl.hejtownik.android.messages.ReplyHandler
import pl.hejtownik.android.messages.SessionManagerReceiverSession
import pl.hejtownik.android.messages.notify.NotificationChannels
import pl.hejtownik.android.messages.notify.NotificationSystem
import pl.hejtownik.android.messages.notify.NotifyStrings
import pl.hejtownik.android.messages.notify.PendingIntents
import pl.hejtownik.android.messages.notify.QuestNotificationAdapter
import pl.hejtownik.android.quests.reminder.DataStoreQuestReminderStore
import pl.hejtownik.android.quests.reminder.QuestNotifier
import pl.hejtownik.android.quests.reminder.QuestReminderCoordinator
import pl.hejtownik.android.quests.reminder.QuestReminderRunner
import pl.hejtownik.android.quests.reminder.QuestReminderScheduler
import pl.hejtownik.android.quests.reminder.QuestReminderStore
import pl.hejtownik.android.quests.reminder.WorkManagerQuestReminderScheduler
import pl.hejtownik.android.quests.widget.AppWidgetQuestWidgets
import pl.hejtownik.android.quests.widget.DataStoreQuestWidgetStore
import pl.hejtownik.android.quests.widget.QuestWidgetCoordinator
import pl.hejtownik.android.quests.widget.QuestWidgetHost
import pl.hejtownik.android.quests.widget.QuestWidgetPublisher
import pl.hejtownik.android.quests.widget.QuestWidgetRunner
import pl.hejtownik.android.quests.widget.QuestWidgetScheduler
import pl.hejtownik.android.quests.widget.QuestWidgetStore
import pl.hejtownik.android.quests.widget.QuestWidgetViews
import pl.hejtownik.android.quests.widget.StoringQuestWidgetPublisher
import pl.hejtownik.android.quests.widget.WorkManagerQuestWidgetScheduler
import pl.hejtownik.android.messages.notify.ResourceNotifyStrings
import pl.hejtownik.android.messages.notify.SystemSettingsLinks
import pl.hejtownik.android.nav.ShellRequests
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import pl.hejtownik.android.messages.ConversationViewModel
import pl.hejtownik.android.messages.MessageStrings
import pl.hejtownik.android.messages.MessagesViewModel
import pl.hejtownik.android.messages.MessagingAccessStore
import pl.hejtownik.android.messages.NewConversationViewModel
import pl.hejtownik.android.messages.ResourceMessageStrings
import pl.hejtownik.android.messages.StartConversationViewModel
import pl.hejtownik.android.messages.StartRequests
import pl.hejtownik.android.messages.UnreadMessagesStore
import pl.hejtownik.android.notifications.NotificationStrings
import pl.hejtownik.android.notifications.NotificationsViewModel
import pl.hejtownik.android.notifications.ResourceNotificationStrings
import pl.hejtownik.android.notifications.UnreadBadgeViewModel
import pl.hejtownik.android.notifications.UnreadCountRefresher
import pl.hejtownik.android.notifications.UnreadNotificationsStore
import pl.hejtownik.android.newpost.ComposePostViewModel
import pl.hejtownik.android.newpost.PostDraftSlot
import pl.hejtownik.android.share.SharedPostInbox
import pl.hejtownik.android.share.SharedPostToken
import pl.hejtownik.android.newpost.PickedImageReader
import pl.hejtownik.android.profileimages.BitmapProfileImageFitter
import pl.hejtownik.android.profileimages.ProfileImageFitter
import pl.hejtownik.android.profileimages.ProfileImagesGateway
import pl.hejtownik.android.profileimages.ProfileImagesViewModel
import pl.hejtownik.android.profileimages.RepositoryProfileImagesGateway
import pl.hejtownik.android.profile.ProfileViewModel
import pl.hejtownik.android.account.ViewerResolver
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.commandcenter.CommandCenterSessions
import pl.hejtownik.android.commandcenter.HistoryVault
import pl.hejtownik.android.trends.CommandCenterDataEraser
import pl.hejtownik.android.trends.HistoryForgetter
import pl.hejtownik.core.livewatch.hot.StaffActivityRules
import pl.hejtownik.android.trends.SecretHistoryVault
import pl.hejtownik.android.commandcenter.CommandCenterViewModel
import pl.hejtownik.android.commandcenter.LiveCommandCenterSessions
import pl.hejtownik.android.commandcenter.RequestUsageMemory
import pl.hejtownik.android.commandcenter.PulseBadge
import pl.hejtownik.android.commandcenter.WatchControls
import pl.hejtownik.android.commandcenter.demo.CommandCenterDemoViewModel
import pl.hejtownik.android.watch.RuntimeWatchControls
import pl.hejtownik.android.watch.SecretWatchListStore
import pl.hejtownik.android.watch.WatchEditorViewModel
import pl.hejtownik.android.watch.WatchListStore
import pl.hejtownik.android.watch.WatchRuntime
import pl.hejtownik.android.commandcenter.demo.DemoRuns
import pl.hejtownik.android.commandcenter.demo.SyntheticDemoRuns
import pl.hejtownik.android.moderation.ActionLogForgetter
import pl.hejtownik.android.moderation.ActionLogViewModel
import pl.hejtownik.android.moderation.ContentModerationViewModel
import pl.hejtownik.android.moderation.ModerationEffectTexts
import pl.hejtownik.android.moderation.ModerationFeatures
import pl.hejtownik.android.moderation.ReportGroupViewModel
import pl.hejtownik.android.moderation.ResourceModerationEffectTexts
import pl.hejtownik.android.login.AndroidWebLoginDriver
import pl.hejtownik.core.auth.WebLoginDriver
import pl.hejtownik.core.moderation.HejtoModerationWrites
import pl.hejtownik.core.moderation.ModerationWrites
import pl.hejtownik.core.moderation.UnavailableModerationWrites
import pl.hejtownik.android.moderation.ReportsViewModel
import pl.hejtownik.android.gift.ChristmasGiftAvailability
import pl.hejtownik.android.gift.ChristmasGiftViewModel
import pl.hejtownik.core.repo.ModerationRepository
import pl.hejtownik.core.repo.PostRepository
import pl.hejtownik.core.repo.QuestRepository
import pl.hejtownik.core.repo.UploadTarget
import pl.hejtownik.core.repo.moderationRepository
import pl.hejtownik.android.root.RootViewModel
import pl.hejtownik.android.mute.DataStoreMuteList
import pl.hejtownik.android.mute.MuteListStore
import pl.hejtownik.android.mute.MuteSettingsViewModel
import pl.hejtownik.android.search.DataStoreSearchHistory
import pl.hejtownik.android.search.SearchHistoryStore
import pl.hejtownik.android.search.SearchViewModel
import pl.hejtownik.android.users.UsersDirectoryViewModel
import pl.hejtownik.android.settings.AccountPreferences
import pl.hejtownik.android.settings.DataStoreLocalSettings
import pl.hejtownik.android.memorial.MemorialTextsViewModel
import pl.hejtownik.android.settings.AboutViewModel
import pl.hejtownik.android.settings.LocalSettingsStore
import pl.hejtownik.android.settings.MessagingSettingsViewModel
import pl.hejtownik.android.settings.SettingsViewModel
import pl.hejtownik.android.tag.TagViewModel
import pl.hejtownik.android.tinder.DataStoreTinderLimits
import pl.hejtownik.android.tinder.ActiveOnlyWordCache
import pl.hejtownik.android.tinder.DataStoreTinderStore
import pl.hejtownik.android.tinder.DataStoreWordCache
import pl.hejtownik.android.tinder.TinderForgetter
import pl.hejtownik.android.stats.DataStoreStatsLimits
import pl.hejtownik.android.stats.DataStoreStatsPairing
import pl.hejtownik.android.stats.HejtoStatsGate
import pl.hejtownik.android.stats.MyMonthFigures
import pl.hejtownik.android.stats.StatsChallengesViewModel
import pl.hejtownik.android.stats.StatsPairingStore
import pl.hejtownik.android.stats.StatsRankingViewModel
import pl.hejtownik.android.stats.StatsUserViewModel
import pl.hejtownik.android.stats.tinderHoldOff
import pl.hejtownik.android.tinder.TinderGate
import pl.hejtownik.android.tinder.TinderMyWordsViewModel
import pl.hejtownik.android.tinder.TinderStartupCheck
import pl.hejtownik.android.tinder.TinderStore
import pl.hejtownik.android.tinder.TinderViewModel
import pl.hejtownik.android.tinder.WordCacheStore
import pl.hejtownik.core.repo.LimitsStore
import pl.hejtownik.core.stats.HejtoStatsClient
import pl.hejtownik.core.stats.HejtoStatsRepository
import pl.hejtownik.core.stats.StatsLimitsStore
import pl.hejtownik.core.repo.WordMatchRepository
import pl.hejtownik.core.repo.WordMatchSession
import pl.hejtownik.core.repo.wordMatchRepository
import pl.hejtownik.android.reactions.ReactionsViewModel
import pl.hejtownik.android.summon.SummonViewModel
import pl.hejtownik.android.useractions.BlockedUsersStore
import pl.hejtownik.android.useractions.BlockedUsersSync
import pl.hejtownik.android.useractions.loggedInNames
import pl.hejtownik.android.standing.AccountRecordsViewModel
import pl.hejtownik.android.standing.RecordsKind
import pl.hejtownik.android.standing.WarningSheetViewModel
import pl.hejtownik.android.useractions.BlockedUsersViewModel
import pl.hejtownik.android.useractions.ReportViewModel
import pl.hejtownik.core.auth.SecretStore
import pl.hejtownik.core.moderation.ActionLog
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.di.authModule
import pl.hejtownik.core.di.contentModule
import pl.hejtownik.core.di.coreModule
import pl.hejtownik.core.platform.defaultUserAgent

internal const val APPLICATION_SCOPE = "applicationScope"

internal const val HISTORY_STORE = "historyStore"
internal const val TOR_ENGINE = "torEngine"

val appModule: Module = module {



    viewModel {
        RootViewModel(
            sessionManager = get(),
            savedStateHandle = get(),
            beforeLogout = {
                try {
                    get<MessagingCoordinator>().beforeLogout()
                } finally {
                    get<WatchRuntime>().deleteOnLogout()
                }
            },
        )
    }

    viewModelOf(::LoginViewModel)

    single<FeedStrings> {
        val viewerStore = get<ViewerStore>()
        ResourceFeedStrings(androidContext(), moderatorLevel = { viewerStore.moderatorLevel.value })
    }




    single { PostStateStore() }

    single { KnownPeople() }
    single { KnownPeopleForgetter(sessionManager = get(), known = get(), scope = get(named(APPLICATION_SCOPE))) }
    single { SnackbarController() }



    single {
        MediaSaver(
            fetcher = KtorMediaFetcher {
                val route = get<RoutePolicy>()
                createMediaSaveClient(maxBytes = VIDEO_SAVE_MAX_BYTES, engine = routedImageEngine(route, VIDEO_SAVE_MAX_BYTES))
            },
            gallery = MediaStoreGallery(androidContext()),
            io = Dispatchers.IO,
        )
    }
    viewModel { MediaSaveViewModel(get()) }

    single { RoutedPlayers(route = get()) }


    single { WgConfigStore(get<SecretStore>()) }
    single {
        WireGuardRoute(
            backend = platformTunnelBackend(androidContext()),
            store = get(),
            scope = get(named(APPLICATION_SCOPE)),

            foreground = get<ForegroundState>().foreground,
        )
    }

    single { ProxyRoute(store = PrefsProxyEndpointStore.of(androidContext()), scope = get(named(APPLICATION_SCOPE))) }




    single<RouteEngine>(named(TOR_ENGINE)) {
        torEngineFor(TorOffer.offered) {
            platformTorEngine(
                context = androidContext(),
                scope = get(named(APPLICATION_SCOPE)),
                foreground = get<ForegroundState>().foreground,
                keepInBackground = combine(get<SessionManager>().state, get<LocalSettingsStore>().settings) { session, settings ->
                    torKeptInBackground(session is SessionState.LoggedIn, settings.messaging.anyKindOn, settings.elite.questRemindersActive)
                }.distinctUntilChanged(),
            )
        }
    }


    single {
        RouteSwitcher(
            controller = get<RoutePolicy>() as? RouteController,
            engines = defaultRouteEngines(wireGuard = get<WireGuardRoute>(), tor = get<RouteEngine>(named(TOR_ENGINE)), proxy = get<ProxyRoute>()),
            scope = get(named(APPLICATION_SCOPE)),
        )
    }



    single { torModuleManagerFor(TorOffer.offered) { createTorModuleManager(androidContext(), get(named(APPLICATION_SCOPE)), get()) } }
    single { RouteModeStore.of(androidContext()).let { store -> TorHeldNotice(!TorOffer.offered && store.torHeldNoticePending()) { store.clearTorHeldNotice() } } }
    viewModel {
        RouteSettingsViewModel(
            switcher = get(),
            wireGuard = get<WireGuardRoute>(),
            module = get(),
            proxy = get<ProxyRoute>(),
            offersTor = TorOffer.offered,
            offersWireGuard = BuildConfig.ROUTE_WIREGUARD,
            torHeldNotice = get(),
            notificationsAllowed = { SystemNotificationPermission(androidContext()).allowed() },
            probe = RouteProbe(routed = get(), direct = { RouteProbe.directClient() }, userAgent = defaultUserAgent()),
        )
    }
    single {
        PostInteractions(
            posts = get(),
            sessionManager = get(),
            store = get(),
            messages = get(),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
        )
    }



    single {
        InteractionRunner(
            isLoggedIn = { get<SessionManager>().state.value is SessionState.LoggedIn },
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
            messages = get(),
        )
    }


    single { UnreadNotificationsStore() }

    single(named(APPLICATION_SCOPE)) { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }

    single { ViewerStore() }

    single<ModerationRepository> {
        val viewerStore = get<ViewerStore>()
        moderationRepository(get()) { viewerStore.moderatorLevel.value }
    }
    viewModel { ChristmasGiftViewModel(repository = get()) }
    viewModel { pl.hejtownik.android.quests.QuestsViewModel(repository = get(), sessionManager = get(), preferences = get(), widget = get()) }
    viewModel {
        pl.hejtownik.android.quests.GivePiorunyViewModel(
            posts = get(), quests = get<QuestRepository>(), sessionManager = get(), interactions = get(), strings = get(), savedState = get(), contentPreferences = get(),
        )
    }
    single { ChristmasGiftAvailability(repository = get()) }


    single<ModerationWrites> {
        val viewerStore = get<ViewerStore>()
        if (ModerationFeatures.writesEnabled) HejtoModerationWrites(get()) { viewerStore.moderatorLevel.value } else UnavailableModerationWrites
    }



    single<WebViewGate> {
        RouteWebViewGuard(
            route = get(),
            proxy = platformWebViewProxy(),
            httpTunnelPort = { (get<RouteEngine>(named(TOR_ENGINE)) as? HttpTunnelPortSource)?.httpTunnelPort?.value },
            scope = get(named(APPLICATION_SCOPE)),
        )
    }
    single<WebLoginDriver> {
        val scope = this
        AndroidWebLoginDriver(contextProvider = { scope.androidContext() }, gate = LazyWebViewGate(lazy { get<WebViewGate>() }))
    }
    single<ModerationEffectTexts> { ResourceModerationEffectTexts(androidContext()) }





    single<CommandCenterSessions> {
        val viewerStore = get<ViewerStore>()
        val refresher = get<UnreadCountRefresher>()
        val route = get<RoutePolicy>()
        LiveCommandCenterSessions(
            reads = liveReads(get(), level = { viewerStore.moderatorLevel.value }),
            clock = kotlin.time.Clock.System,
            refreshSession = { refresher.refresh() },
            onBaseForbidden = { viewerStore.revokeModerator() },
            routeSlow = route.view().map { it.mode != RouteMode.Off }.distinctUntilChanged()
                .stateIn(get<CoroutineScope>(named(APPLICATION_SCOPE)), SharingStarted.Eagerly, route.mode != RouteMode.Off),
            watch = get<WatchControls>(),
            vault = get(),
            staffNames = { viewerStore.moderatorLevel.value.hasAtLeast(StaffActivityRules.BREAKDOWN_MIN_LEVEL) },
            account = { viewerStore.username.value },
            usage = get(),
        )
    }

    single { RequestUsageMemory() }
    single { PulseBadge() }
    viewModel { CommandCenterViewModel(sessions = get(), viewer = get(), settings = get(), messages = get(), badge = get()) }

    single { SecretHistoryVault(secrets = get<SecretStore>(named(HISTORY_STORE)), legacy = get<SecretStore>()) }
    single<HistoryVault> { get<SecretHistoryVault>() }
    single<CommandCenterDataEraser> { get<SecretHistoryVault>() }
    single { HistoryForgetter(sessionManager = get(), vault = get(), settings = get(), scope = get(named(APPLICATION_SCOPE)), usage = get()) }

    single<WatchListStore> { SecretWatchListStore(get<SecretStore>()) }
    single { WatchRuntime(store = get(), viewer = get(), clock = kotlin.time.Clock.System, scope = get(named(APPLICATION_SCOPE))) }
    single<WatchControls> { RuntimeWatchControls(runtime = get(), clock = kotlin.time.Clock.System, scope = get(named(APPLICATION_SCOPE))) }
    viewModel { WatchEditorViewModel(runtime = get()) }

    single<DemoRuns> { SyntheticDemoRuns() }
    viewModel { CommandCenterDemoViewModel(runs = get()) }
    viewModel { ReportsViewModel(moderation = get(), viewer = get()) }
    viewModel { (type: String, identifier: String) -> ReportGroupViewModel(type = type, identifier = identifier, moderation = get(), viewer = get(), writes = get(), log = get<ActionLog>(), messages = get()) }
    viewModel { ContentModerationViewModel(viewer = get(), writes = get(), log = get<ActionLog>(), messages = get()) }


    single { ActionLog(secrets = get<SecretStore>(), clock = kotlin.time.Clock.System) }
    single { ActionLogForgetter(sessionManager = get(), log = get(), scope = get(named(APPLICATION_SCOPE))) }
    viewModel { ActionLogViewModel(log = get(), viewer = get()) }

    single { ViewerResolver(users = get(), sessionManager = get(), viewer = get()) }


    single {
        BlockedUsersStore().also { store ->
            val sessions = get<SessionManager>()
            BlockedUsersSync(store, sessions.loggedInNames(), get(), get(named(APPLICATION_SCOPE))).start()
        }
    }
    viewModel { ReportViewModel(reports = get(), sessionManager = get()) }
    viewModel { WarningSheetViewModel(users = get()) }
    viewModel { (kind: RecordsKind) -> AccountRecordsViewModel(kind = kind, users = get(), sessionManager = get(), viewer = get()) }
    viewModel { BlockedUsersViewModel(users = get(), sessionManager = get(), blocked = get(), messages = get()) }


    single<LocalSettingsStore> { DataStoreLocalSettings.open(androidContext()) }
    single<NotificationStrings> { ResourceNotificationStrings(androidContext()) }


    single { AccountPreferences(sessionManager = get(), repository = get(), scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)) }
    single<ContentPreferencesSource> { get<AccountPreferences>() }


    viewModel {
        FeedViewModel(
            posts = get(),
            sessionManager = get(),
            interactions = get(),
            strings = get(),
            savedState = get(),
            localSettings = get(),
            contentPreferences = get(),
            muteList = get(),
        )
    }
    viewModelOf(::TagPickerViewModel)

    single<SearchHistoryStore> { DataStoreSearchHistory.open(androidContext()) }

    single<MuteListStore> { DataStoreMuteList.open(androidContext()) }

    viewModel {
        SearchViewModel(
            posts = get(),
            users = get(),
            communities = get(),
            tags = get(),
            sessionManager = get(),
            interactions = get(),
            strings = get(),
            history = get(),
            savedState = get(),
            contentPreferences = get(),
            blocked = get(),
        )
    }

    viewModel { UsersDirectoryViewModel(users = get(), savedState = get(), blocked = get()) }

    viewModel {
        SavedPostsViewModel(posts = get(), sessionManager = get(), interactions = get(), strings = get(), savedState = get(), contentPreferences = get())
    }

    viewModel { pl.hejtownik.android.drafts.DraftsViewModel(persistence = get(), sessionManager = get(), messages = get()) }

    viewModel {
        VideoFeedViewModel(posts = get(), sessionManager = get(), interactions = get(), strings = get(), savedState = get(), contentPreferences = get())
    }

    single<PickedImageReader> { ContentResolverImageReader(androidContext()) }
    single<ProfileImageFitter> { BitmapProfileImageFitter() }
    single<ProfileImagesGateway> {
        val refresher = get<UnreadCountRefresher>()
        RepositoryProfileImagesGateway(posts = get(), images = get(), refresh = { refresher.refresh() })
    }
    viewModel { ProfileImagesViewModel(reader = get(), fitter = get(), gateway = get(), sessionManager = get()) }
    single<ImageUploader> { val posts = get<PostRepository>(); ImageUploader { bytes, name, mime -> posts.uploadImage(bytes, name, mime, UploadTarget.Attachment) } }

    viewModel { params ->
        ComposePostViewModel(
            posts = get(),
            sessionManager = get(),
            interactions = get(),
            reader = get(),
            savedState = get(),
            localSettings = get(),
            tags = get(),
            persist = get(),
            editSlug = params.getOrNull<String>(),
            draft = params.getOrNull<PostDraftSlot>()?.id,
            messages = get(),
            shared = params.getOrNull<SharedPostToken>()?.let { get<SharedPostInbox>().take(it.value) },
            fromShare = params.getOrNull<SharedPostToken>() != null,
            onSharedSettled = { params.getOrNull<SharedPostToken>()?.let { token -> get<SharedPostInbox>().markSettled(token.value) } },
        )
    }

    viewModel { params -> CommunityPickerViewModel(communities = get(), localSettings = get(), requiredType = params.getOrNull<String>()) }

    viewModel { params ->
        CommentComposerViewModel(
            slug = params.get(),
            posts = get(),
            sessionManager = get(),
            interactions = get(),
            savedState = get(),
            persist = get(),
            reader = get(),
        )
    }

    viewModel { params ->
        ProfileViewModel(
            target = params.get(),
            users = get(),
            posts = get(),
            sessionManager = get(),
            viewer = get(),
            interactions = get(),
            runner = get(),
            messages = get(),
            strings = get(),
            savedState = get(),
            contentPreferences = get(),
            blocked = get(),
            viewerResolver = get(),
        )
    }

    viewModel { params ->
        TagViewModel(
            name = params.get(),
            tags = get(),
            posts = get(),
            sessionManager = get(),
            interactions = get(),
            runner = get(),
            messages = get(),
            strings = get(),
            savedState = get(),
            contentPreferences = get(),
            muteList = get(),
        )
    }

    viewModel { params -> CommunityPageViewModel(slug = params.get(), communities = get(), sessionManager = get(), messages = get()) }

    viewModel { params ->
        CommunityPostsViewModel(
            slug = params.get(),
            posts = get(),
            sessionManager = get(),
            interactions = get(),
            strings = get(),
            savedState = get(),
            contentPreferences = get(),
            muteList = get(),
        )
    }
    viewModel { CommunitiesHubViewModel(communities = get(), sessionManager = get(), localSettings = get(), savedState = get()) }
    viewModel { TagListsViewModel(tags = get(), sessionManager = get(), messages = get()) }
    viewModel { MuteSettingsViewModel(store = get()) }

    viewModel {
        NotificationsViewModel(
            notifications = get(),
            sessionManager = get(),
            unread = get(),
            unreadCount = get(),
            messages = get(),
            strings = get(),
            savedState = get(),
            applicationScope = get(named(APPLICATION_SCOPE)),
        )
    }


    single { UnreadMessagesStore() }

    single<MessagingStateStore> { DataStoreMessagingState.open(androidContext()) }
    single { MessagingAccessStore(persist = get()) }
    single { MessageSeen(get()) }

    single { StartRequests() }
    single<MessageStrings> { ResourceMessageStrings(androidContext()) }
    single { ConversationStarter(conversations = get(), sessionManager = get(), viewer = get(), accessStore = get()) }
    single {
        val session = get<SessionManager>()
        UnreadCountRefresher(
            users = get(), store = get(), viewer = get(),
            currentUser = { (session.state.value as? SessionState.LoggedIn)?.username },
            unreadMessages = get(),
        )
    }


    single { ForegroundState() }
    single { ShellRequests() }
    single { SharedPostInbox() }
    single<NotifyStrings> { ResourceNotifyStrings(androidContext()) }
    single { NotificationChannels(androidContext()) }
    single { PendingIntents(androidContext()) }
    single { SystemSettingsLinks(androidContext(), ensureChannels = { get<NotificationChannels>().ensure() }) }

    single { ShortcutAdapter(androidContext(), get()) }
    single<ShortcutStore> { get<ShortcutAdapter>() }
    single { DraftStore() }
    single<DraftPersistence> { PreferencesDraftPersistence(androidContext()) }
    single {
        NotificationAdapter(
            androidContext(), get(), get(), get(), shortcuts = get(),
            bubblesEnabled = { get<LocalSettingsStore>().settings.value.messaging.bubblesEnabled },
        )
    }
    single<ReceiverNotifier> { get<NotificationAdapter>() }
    single<MessagingCleanup> { DefaultMessagingCleanup(notifications = get<NotificationAdapter>(), shortcuts = get(), drafts = get(), editorDrafts = get()) }

    single<ReceiverSession> { SessionManagerReceiverSession(get()) }
    single {
        ReplyHandler(
            sessions = get(), state = { get<MessagingStateStore>().state.value }, conversations = get(), drafts = get(), notifier = get(),
            textMode = { get<LocalSettingsStore>().settings.value.messaging.textMode },
            onMarkedRead = { get<UnreadMessagesStore>().noteOpened(it) },
        )
    }
    single {
        MarkReadHandler(
            sessions = get(), state = { get<MessagingStateStore>().state.value }, conversations = get(), notifier = get(),
            onMarkedRead = { get<UnreadMessagesStore>().noteOpened(it) },
        )
    }
    single<PollSession> { SessionPollSession(get()) }


    single<QuestReminderStore> { DataStoreQuestReminderStore.open(androidContext()) }
    single<QuestNotifier> { QuestNotificationAdapter(androidContext(), get(), get()) }
    single {
        QuestReminderRunner(
            session = get(),
            quests = get<QuestRepository>(),
            store = get(),
            enabled = { get<LocalSettingsStore>().settings.value.elite.questRemindersActive },
            quietHours = { get<LocalSettingsStore>().settings.value.messaging.quietHours },
            notificationsAllowed = { SystemNotificationPermission(androidContext()).allowed() },
            isForeground = { get<ForegroundState>().isForeground },
            notifier = get(),
            route = get(),
        )
    }
    single<QuestReminderScheduler> { WorkManagerQuestReminderScheduler(androidContext()) }
    single {
        QuestReminderCoordinator(
            sessions = get<SessionManager>().state,
            wanted = get<LocalSettingsStore>().settings.map { it.elite.questRemindersActive }.distinctUntilChanged(),
            store = get(),
            scheduler = get(),
            notifier = get(),
            permission = SystemNotificationPermission(androidContext()),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        )
    }
    single<QuestWidgetStore> { DataStoreQuestWidgetStore.open(androidContext()) }
    single { AppWidgetQuestWidgets(androidContext(), store = get(), session = get(), views = QuestWidgetViews(androidContext(), get())) }
    single<QuestWidgetHost> { get<AppWidgetQuestWidgets>() }
    single<QuestWidgetScheduler> { WorkManagerQuestWidgetScheduler(androidContext()) }
    single<QuestWidgetPublisher> { StoringQuestWidgetPublisher(
            store = get(), host = get(), scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
            account = { (get<SessionManager>().state.value as? SessionState.LoggedIn)?.username },
        ) }
    single {
        QuestWidgetRunner(
            session = get(),
            quests = get<QuestRepository>(),
            store = get(),
            host = get(),
            questsOff = { get<ContentPreferencesSource>().preferences.value.let { it.settled && it.questsOff } },
            quietHours = { get<LocalSettingsStore>().settings.value.messaging.quietHours },
            isForeground = { get<ForegroundState>().isForeground },
            route = get(),
        )
    }
    single {
        QuestWidgetCoordinator(
            sessions = get<SessionManager>().state,
            host = get(),
            store = get(),
            scheduler = get(),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        )
    }
    single {
        MessagePollRunner(
            session = get(),
            users = get(),
            conversations = get(),
            notifications = get(),
            store = get(),
            settings = { get<LocalSettingsStore>().settings.value.messaging },
            isForeground = { get<ForegroundState>().isForeground },
            notifier = get<NotificationAdapter>(),
            notificationStrings = get(),
            route = get(),
        )
    }
    single {
        MessagingCoordinator(
            sessions = get<SessionManager>().state,
            settings = get<LocalSettingsStore>().settings.map { it.messaging }.distinctUntilChanged(),
            store = get(),
            scheduler = WorkManagerScheduler(androidContext()),
            cleanup = get(),
            permission = SystemNotificationPermission(androidContext()),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),

            clearConsent = {
                get<LocalSettingsStore>().update { it.copy(messaging = it.messaging.copy(messagingEnabledByUser = false, repliesEnabled = false, bubblesEnabled = false)) }
            },
        )
    }

    single { NotificationSystem(androidContext(), ensureChannels = { get<NotificationChannels>().ensure() }) }
    viewModel {
        MessagingSettingsViewModel(
            local = get(), stateStore = get(), accessStore = get(), conversations = get(), sessionManager = get(), cleanup = get(),
            recheck = { get<MessagingCoordinator>().recheck() },
            readSystem = { get<NotificationSystem>().read() },
            postTestBubble = { get<NotificationAdapter>().postTestBubble() },
            appScope = get(named(APPLICATION_SCOPE)),
        )
    }


    single<TinderStore> { DataStoreTinderStore.open(androidContext()) }
    single<WordCacheStore> {
        val store = get<TinderStore>()
        ActiveOnlyWordCache(DataStoreWordCache.open(androidContext())) { store.state.value.active }
    }
    single<LimitsStore> { DataStoreTinderLimits.open(androidContext()) }
    single { TinderForgetter(sessionManager = get(), store = get(), words = get(), scope = get(named(APPLICATION_SCOPE))) }
    single { TinderStartupCheck(store = get(), words = get(), sessionManager = get(), scope = get(named(APPLICATION_SCOPE))) }
    single { TinderGate(store = get(), words = get(), sessionManager = get(), settings = get(), scope = get(named(APPLICATION_SCOPE))) }
    single<WordMatchRepository> { wordMatchRepository(api = get(), limits = get(), now = { System.currentTimeMillis() }) }
    viewModel {
        val repository = get<WordMatchRepository>()
        TinderViewModel(
            session = WordMatchSession(repository, get<WordCacheStore>(), now = { System.currentTimeMillis() }),
            repository = repository,
            sessionManager = get(),
            viewer = get(),
            blocked = get(),
            store = get(),
            enabled = get<TinderGate>().enabled,
            contentPreferences = get(),
        )
    }
    viewModel { TinderMyWordsViewModel(cache = get(), store = get()) }
    viewModel { UnreadBadgeViewModel(users = get(), sessionManager = get(), store = get(), viewer = get(), unreadMessages = get()) }
    viewModel {
        MessagesViewModel(
            conversations = get(), sessionManager = get(), viewer = get(), unreadMessages = get(), accessStore = get(),
            blocked = get(), messages = get(), strings = get(), seen = get(), knownPeople = get(),
        )
    }

    viewModel { params ->
        ConversationViewModel(
            uuid = params.get(), conversations = get(), sessionManager = get(), viewer = get(), blocked = get(), accessStore = get(), unreadMessages = get(), users = get(),
            runner = get(), messages = get(), strings = get(), seen = get(), drafts = get(), reader = get(),
            uploader = get(),
        )
    }

    viewModel { params -> StartConversationViewModel(username = params.get(), starter = get(), requests = get()) }
    viewModel { NewConversationViewModel(users = get(), sessionManager = get(), viewer = get(), blocked = get()) }


    viewModel {
        SettingsViewModel(
            accountSettings = get(),
            sessionManager = get(),
            local = get(),
            viewer = get(),
            runner = get(),
            reportAccount = get<AccountPreferences>()::report,
            tinder = get(),
            stats = get(),
            route = get(),
            notices = get(),
            commandCenterData = get(),
        )
    }

    viewModel { AboutViewModel(local = get()) }
    viewModel { MemorialTextsViewModel(local = get()) }

    viewModel { params -> ReactionsViewModel(target = params.get(), reactions = get()) }

    viewModel { params -> SummonViewModel(request = params.get(), engaged = get()) }

    viewModel { params ->
        SimilarPostsViewModel(slug = params.get(), posts = get(), sessionManager = get(), contentPreferences = get(), strings = get(), blocked = get())
    }

    viewModel { params ->
        PostDetailViewModel(
            slug = params.get(),

            fromNotification = params.getOrNull<Boolean>() ?: false,
            focusComment = params.getOrNull<FocusComment>()?.uuid,
            posts = get(),
            notifications = get(),
            sessionManager = get(),
            interactions = get(),
            unreadCount = get(),
            applicationScope = get(named(APPLICATION_SCOPE)),
            strings = get(),
            savedState = get(),
            contentPreferences = get(),
            blocked = get(),
            knownPeople = get(),
        )
    }
}

fun hejtownikModules(secretStore: SecretStore, route: RoutePolicy, userAgent: String = defaultUserAgent(), historyStore: SecretStore = secretStore): List<Module> = listOf(
    module { single<SecretStore>(named(HISTORY_STORE)) { historyStore } },


    module { single<RoutePolicy> { route } },
    coreModule(userAgent, route = route),
    authModule(secretStore, userAgent, route = route),
    contentModule(),
    statsModule(userAgent),
    appModule,
) + questAutomationModules()

internal fun statsModule(userAgent: String): Module = module {
    single<StatsLimitsStore> { DataStoreStatsLimits.open(androidContext()) }
    single<StatsPairingStore> { DataStoreStatsPairing.open(androidContext()) }
    single { MyMonthFigures() }
    single<HejtoStatsRepository> {
        HejtoStatsClient(
            client = get(),
            userAgent = userAgent,
            limits = get<StatsLimitsStore>(),

            holdOff = { tinderHoldOff(get<LimitsStore>()) { System.currentTimeMillis() }() },
        )
    }
    single { HejtoStatsGate(store = get(), sessionManager = get(), repository = get(), figures = get(), scope = get(named(APPLICATION_SCOPE))) }
    viewModel { StatsChallengesViewModel(paired = get<HejtoStatsGate>().enabled, sessionManager = get(), figures = get()) }
    viewModel { params -> StatsRankingViewModel(tag = params.get(), paired = get<HejtoStatsGate>().enabled, sessionManager = get(), repository = get(), figures = get()) }
    viewModel { params -> StatsUserViewModel(name = params.get(), paired = get<HejtoStatsGate>().enabled, sessionManager = get(), repository = get()) }
}
