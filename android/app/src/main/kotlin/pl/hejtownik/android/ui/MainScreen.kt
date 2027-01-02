@file:OptIn(ExperimentalMaterial3Api::class)

package pl.hejtownik.android.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.zIndex
import android.os.SystemClock
import androidx.navigation3.runtime.NavKey
import kotlinx.coroutines.launch
import kotlin.time.Clock
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import pl.hejtownik.android.BuildConfig
import pl.hejtownik.android.R
import pl.hejtownik.android.interact.PostInteractions
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.feed.FeedTypeFilter
import pl.hejtownik.android.feed.FeedView
import pl.hejtownik.android.feed.FeedViewModel
import pl.hejtownik.android.nav.ComposePost
import pl.hejtownik.android.nav.ComposeShared
import pl.hejtownik.android.share.SharedPostInbox
import pl.hejtownik.android.share.SharedPostToken
import pl.hejtownik.android.nav.ResumePostDraft
import pl.hejtownik.android.editor.DraftPersistence
import pl.hejtownik.android.editor.NewPostEntry
import pl.hejtownik.android.editor.PostDrafts
import pl.hejtownik.android.newpost.ComposePostViewModel
import pl.hejtownik.android.newpost.PostDraftSlot
import pl.hejtownik.android.ui.newpost.NewPostChoiceDialog
import pl.hejtownik.android.nav.DraftsPage
import pl.hejtownik.android.nav.EditPost
import pl.hejtownik.android.nav.ConversationPage
import pl.hejtownik.android.commandcenter.PulseBadge
import pl.hejtownik.android.nav.DrawerCounts
import pl.hejtownik.android.nav.MessagesPage
import pl.hejtownik.android.nav.NewConversationPage
import pl.hejtownik.android.nav.StartConversationPage
import pl.hejtownik.android.nav.ContentNavigation
import pl.hejtownik.android.nav.ReactionTarget
import pl.hejtownik.android.ui.reactions.ReactionsSheet
import pl.hejtownik.android.summon.SummonRequest
import pl.hejtownik.android.ui.summon.SummonSheet
import pl.hejtownik.android.nav.ShellRequests
import pl.hejtownik.android.nav.ShellTarget
import pl.hejtownik.android.nav.DrawerTarget
import pl.hejtownik.android.nav.About
import pl.hejtownik.android.nav.Licenses
import pl.hejtownik.android.nav.LoreGuide
import pl.hejtownik.android.nav.MemorialTextsEditor
import pl.hejtownik.android.nav.QuestAutomationSettings
import pl.hejtownik.android.nav.RouteSettings
import pl.hejtownik.android.automation.QuestAutomationScreen
import pl.hejtownik.android.automation.questAutomationAvailable
import pl.hejtownik.android.nav.MainBackStack
import pl.hejtownik.android.nav.MainDrawer
import pl.hejtownik.android.nav.NavMotions
import pl.hejtownik.android.nav.TapOrigins
import pl.hejtownik.android.nav.MainDestination
import pl.hejtownik.android.nav.PostDetail
import pl.hejtownik.android.nav.BlockedUsers
import pl.hejtownik.android.nav.CommunitiesHub
import pl.hejtownik.android.nav.CommunityPage
import pl.hejtownik.android.nav.MuteList
import pl.hejtownik.android.nav.TagLists
import pl.hejtownik.android.ui.community.CommunitiesHubScreen
import pl.hejtownik.android.ui.community.CommunityPageScreen
import pl.hejtownik.android.ui.mute.MuteListScreen
import pl.hejtownik.android.ui.taglists.TagListsScreen
import pl.hejtownik.android.nav.Bans
import pl.hejtownik.android.nav.Warnings
import pl.hejtownik.android.nav.ProfileImages
import pl.hejtownik.android.ui.profileimages.ProfileImagesScreen
import pl.hejtownik.android.standing.RecordsKind
import pl.hejtownik.android.ui.standing.AccountRecordsScreen
import pl.hejtownik.android.nav.SavedPosts
import pl.hejtownik.android.nav.SearchPage
import pl.hejtownik.android.nav.TinderMyWordsPage
import pl.hejtownik.android.nav.QuestsPage
import pl.hejtownik.android.nav.GivePiorunyPage
import pl.hejtownik.android.ui.quests.QuestsScreen
import pl.hejtownik.android.ui.quests.GivePiorunyScreen
import pl.hejtownik.android.nav.TinderPage
import pl.hejtownik.android.nav.VideoFeedPage
import pl.hejtownik.android.stats.HejtoStatsGate
import pl.hejtownik.android.stats.hejtoStatsInDrawer
import pl.hejtownik.android.nav.HejtoStatsPage
import pl.hejtownik.android.nav.HejtoStatsRankingPage
import pl.hejtownik.android.nav.HejtoStatsUserPage
import pl.hejtownik.android.tinder.TinderGate
import pl.hejtownik.android.ui.stats.StatsChallengesScreen
import pl.hejtownik.android.ui.stats.StatsRankingScreen
import pl.hejtownik.android.ui.stats.StatsUserScreen
import pl.hejtownik.android.tinder.tinderInDrawer
import pl.hejtownik.android.ui.tinder.TinderMyWordsScreen
import pl.hejtownik.android.ui.tinder.TinderScreen
import pl.hejtownik.android.nav.UsersDirectory
import pl.hejtownik.android.nav.ChristmasGiftPage
import pl.hejtownik.android.gift.ChristmasGiftAvailability
import pl.hejtownik.android.ui.gift.ChristmasGiftScreen
import pl.hejtownik.android.nav.ReportGroupPage
import pl.hejtownik.android.nav.CommandCenterDemoPage
import pl.hejtownik.android.nav.WatchEditorPage
import pl.hejtownik.android.nav.CommandCenterPage
import pl.hejtownik.android.nav.ReportsPage
import pl.hejtownik.android.ui.commandcenter.demo.CommandCenterDemoScreen
import pl.hejtownik.android.ui.watch.WatchEditorScreen
import pl.hejtownik.android.ui.moderation.CommandCenterRoute
import pl.hejtownik.android.ui.moderation.ReportGroupScreen
import pl.hejtownik.android.ui.moderation.ReportsScreen
import pl.hejtownik.android.nav.Settings
import pl.hejtownik.android.nav.TagPage
import pl.hejtownik.android.nav.UserProfile
import pl.hejtownik.android.nav.mainTabs
import pl.hejtownik.android.nav.titleRes
import pl.hejtownik.android.notifications.NotificationsViewModel
import pl.hejtownik.android.messages.StartRequests
import pl.hejtownik.android.messages.UnreadMessagesStore
import pl.hejtownik.android.notifications.UnreadBadgeViewModel
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.settings.LocalSettingsStore
import pl.hejtownik.android.ui.detail.PostDetailScreen
import pl.hejtownik.android.ui.drafts.DraftsScreen
import pl.hejtownik.android.ui.feed.FeedScreen
import pl.hejtownik.android.ui.feed.FeedViewTitle
import pl.hejtownik.android.ui.feed.SavedPostsScreen
import pl.hejtownik.android.ui.feed.VideoFeedScreen
import pl.hejtownik.android.ui.users.UsersDirectoryScreen
import pl.hejtownik.android.ui.messages.ConversationScreen
import pl.hejtownik.android.ui.messages.MessagesScreen
import pl.hejtownik.android.ui.messages.NewConversationScreen
import pl.hejtownik.android.ui.messages.StartConversationScreen
import pl.hejtownik.android.ui.newpost.ComposePostScreen
import pl.hejtownik.android.ui.notifications.MarkAllReadAction
import pl.hejtownik.android.ui.notifications.NotificationsScreen
import pl.hejtownik.android.ui.profile.GuestProfilePanel
import pl.hejtownik.android.ui.profile.OwnProfileContent
import pl.hejtownik.android.ui.profile.UserProfileScreen
import pl.hejtownik.android.ui.search.SearchScreen
import pl.hejtownik.android.ui.settings.AboutScreen
import pl.hejtownik.android.ui.settings.LicencesScreen
import pl.hejtownik.android.ui.settings.LoreGuideScreen
import pl.hejtownik.android.ui.route.LocalOpenRouteSettings
import pl.hejtownik.android.ui.route.RouteSettingsScreen
import pl.hejtownik.android.ui.settings.MemorialTextsScreen
import pl.hejtownik.android.ui.settings.SettingsScreen
import pl.hejtownik.android.ui.useractions.BlockedUsersScreen
import pl.hejtownik.android.ui.tag.TagPageScreen
import pl.hejtownik.designsystem.component.HejtoBottomBar
import pl.hejtownik.designsystem.motion.LocalReducedMotion
import pl.hejtownik.designsystem.component.LocalBottomBarState
import pl.hejtownik.designsystem.component.clearOfBottomBar
import pl.hejtownik.designsystem.component.rememberBottomBarScroll
import pl.hejtownik.designsystem.component.HejtoTopAppBarDefaults
import pl.hejtownik.designsystem.component.hejtoTopBarHeight
import pl.hejtownik.designsystem.component.NavBarItem
import pl.hejtownik.designsystem.icon.HejtoIcons

@Composable
fun MainScreen(
    username: String?,
    onShowLogin: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val backStack = rememberNavBackStack(MainDestination.Feed)

    val shellRequests = koinInject<ShellRequests>()
    val openNotificationsTab by shellRequests.openNotifications.collectAsStateWithLifecycle()
    LaunchedEffect(openNotificationsTab) {
        if (openNotificationsTab) {
            if (username != null) MainBackStack.selectTopLevel(backStack, MainDestination.Notifications)
            shellRequests.consumeNotificationsTab()
        }
    }
    val openQuests by shellRequests.openQuests.collectAsStateWithLifecycle()
    LaunchedEffect(openQuests) {
        if (openQuests) {
            MainBackStack.openQuests(backStack)
            shellRequests.consumeQuests()
        }
    }

    val origins = remember { TapOrigins() }
    val transitions = rememberNavTransitions(origins)
    LaunchedEffect(backStack.size) { origins.retainOnly(backStack) }

    val pushing: (() -> Unit) -> Unit = { push ->
        val before = backStack.size
        push()
        if (backStack.size > before) origins.record(backStack.last(), SystemClock.uptimeMillis())
    }
    val sharedPosts = koinInject<SharedPostInbox>()
    val pendingShare by sharedPosts.pending.collectAsStateWithLifecycle()
    val hostState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val hostResumed = hostState.isAtLeast(Lifecycle.State.RESUMED)
    LaunchedEffect(pendingShare?.token, username, hostResumed) {
        if (!hostResumed) return@LaunchedEffect
        val share = sharedPosts.pending.value ?: return@LaunchedEffect
        when {
            username != null -> pushing { MainBackStack.openSharedPost(backStack, share.token, sharedPosts.untouched()) }
            !share.loginAsked -> {
                sharedPosts.markLoginAsked()
                onShowLogin()
            }
            else -> sharedPosts.clear()
        }
    }

    var reactionsTarget by remember { mutableStateOf<ReactionTarget?>(null) }

    val draftPersistence = koinInject<DraftPersistence>()
    var newPostAsk by remember { mutableStateOf<NewPostEntry.Ask?>(null) }

    var summonRequest by remember { mutableStateOf<SummonRequest?>(null) }

    val navigation = remember(backStack) {
        ContentNavigation(
            openPost = { slug -> pushing { MainBackStack.openPost(backStack, slug) } },
            openPostFromNotification = { slug -> pushing { MainBackStack.openPost(backStack, slug, fromNotification = true) } },
            openProfile = { username -> pushing { MainBackStack.openProfile(backStack, username) } },
            openComment = { slug, uuid -> pushing { MainBackStack.openPost(backStack, slug, commentUuid = uuid) } },
            openTag = { name -> pushing { MainBackStack.openTag(backStack, name) } },
            openCommunity = { slug -> pushing { MainBackStack.openCommunity(backStack, slug) } },
            openReactions = { target -> reactionsTarget = target },
            openSummon = { request -> summonRequest = request },
            openEditPost = { slug -> pushing { MainBackStack.openEditPost(backStack, slug) } },
        )
    }


    val contentRequest by shellRequests.content.collectAsStateWithLifecycle()
    LaunchedEffect(contentRequest) {
        val target = contentRequest ?: return@LaunchedEffect
        when (target) {
            is ShellTarget.Post -> if (target.fromNotification) navigation.openPostFromNotification(target.slug) else navigation.openPost(target.slug)
            is ShellTarget.Profile -> navigation.openProfile(target.username)
            is ShellTarget.Tag -> navigation.openTag(target.name)
        }
        shellRequests.consumeContent()
    }


    val snackbarController = koinInject<SnackbarController>()
    val snackbarHostState = remember { SnackbarHostState() }
    ShellSnackbarEffect(snackbarController, snackbarHostState)

    val (barState, barScroll) = rememberBottomBarScroll()

    val topOfStack = backStack.lastOrNull()
    LaunchedEffect(topOfStack) { barState.show() }

    var feedScrollToTop by rememberSaveable { mutableIntStateOf(0) }

    val interactions = koinInject<PostInteractions>()
    LaunchedEffect(interactions) { interactions.postPublished.collect { feedScrollToTop++ } }


    val badge = koinViewModel<UnreadBadgeViewModel>()
    val unreadCount by badge.count.collectAsStateWithLifecycle()

    val unreadMessages by koinInject<UnreadMessagesStore>().count.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(badge, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { badge.pollWhileActive() }
    }


    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val drawerScope = rememberCoroutineScope()
    var pendingFeedView by rememberSaveable { mutableStateOf<FeedView?>(null) }
    var pendingTypeFilter by rememberSaveable { mutableStateOf<FeedTypeFilter?>(null) }
    var shownFeedView by rememberSaveable { mutableStateOf(FeedView.Default) }
    var shownTypePick by rememberSaveable { mutableStateOf<FeedTypeFilter?>(null) }
    val reducedMotion = LocalReducedMotion.current
    val openDrawer: () -> Unit = remember(drawerState, drawerScope, reducedMotion) { { drawerScope.launch { drawerState.openSmoothly(reducedMotion) }; Unit } }
    val items = listOf(
        NavBarItem(HejtoIcons.Home, stringResource(R.string.title_feed)),
        NavBarItem(
            icon = HejtoIcons.Notifications,
            label = stringResource(R.string.title_notifications),
            badgeCount = unreadCount,
            badgeDescription = if (unreadCount > 0) stringResource(R.string.notifications_badge_description, unreadCount.toString()) else null,
        ),
        NavBarItem(HejtoIcons.Person, stringResource(R.string.title_profile)),
    )


    val viewerAccount by koinInject<ViewerStore>().account.collectAsStateWithLifecycle()
    val viewerName by koinInject<ViewerStore>().username.collectAsStateWithLifecycle()
    val startRequests = koinInject<StartRequests>()
    val localSettings = koinInject<LocalSettingsStore>()
    val shownSettings = localSettings.settings.collectAsStateWithLifecycle().value

    val openRouteSettings: (() -> Unit)? = if (shownSettings.elite.unlocked && BuildConfig.ROUTE_SETTINGS) ({ pushing { MainBackStack.openRouteSettings(backStack) } }) else null
    val bannerSource = shownSettings.bannerSource
    val tinderOn by koinInject<TinderGate>().enabled.collectAsStateWithLifecycle()
    val statsOn by koinInject<HejtoStatsGate>().enabled.collectAsStateWithLifecycle()
    val moderatorLevel by koinInject<ViewerStore>().moderatorLevel.collectAsStateWithLifecycle()

    val pulseSample by koinInject<PulseBadge>().sample.collectAsStateWithLifecycle()
    val pendingReports = remember(pulseSample, drawerState.targetValue) { PulseBadge.countAt(pulseSample, Clock.System.now()) }
    val giftAvailability = koinInject<ChristmasGiftAvailability>()
    val giftOffered by giftAvailability.offered.collectAsStateWithLifecycle()
    LaunchedEffect(viewerName) { giftAvailability.probe(viewerName) }
    val headerState = remember(viewerAccount, bannerSource) { drawerHeaderState(viewerAccount, bannerSource) }

    MainNavigationDrawer(
        drawerState = drawerState,
        selected = MainDrawer.selectedTarget(backStack, shownFeedView, shownTypePick),
        counts = DrawerCounts(notifications = unreadCount, messages = unreadMessages, pending = pendingReports),
        header = { DrawerHeader(state = headerState) },
        moderator = moderatorLevel.isModerator,
        gift = giftOffered,
        tinder = tinderInDrawer(enabled = tinderOn, loggedIn = username != null),
        hejtoStats = hejtoStatsInDrawer(paired = statsOn, loggedIn = username != null),
        edgeSwipe = MainBackStack.showsShellChrome(backStack),
        onSelect = { target ->

            barState.show()
            pushing {
                val request = MainDrawer.select(backStack, target)
                if (request != null) {
                    pendingTypeFilter = request.pickedType
                    pendingFeedView = request.view
                }
            }
        },
    ) {
        Box(modifier.fillMaxSize()) {
            val writeLabel = stringResource(R.string.compose_fab_new_post)
            val searchLabel = stringResource(R.string.search_open)
            AnimatedVisibility(
                visible = MainBackStack.showsShellChrome(backStack),
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it },
                modifier = Modifier.align(Alignment.BottomCenter).zIndex(1f),
            ) {
                HejtoBottomBar(
                    items = items,
                    selectedIndex = MainBackStack.selectedIndex(backStack),
                    onSelect = { index -> MainBackStack.selectTopLevel(backStack, mainTabs[index]) },
                    onReselect = { index ->
                        val feedWasShowing = MainBackStack.isFeedOnTop(backStack)
                        MainBackStack.selectTopLevel(backStack, mainTabs[index])
                        if (mainTabs[index] == MainDestination.Feed && feedWasShowing) {
                            feedScrollToTop++
                            barState.show()
                        }
                    },
                    onSearch = { pushing { MainBackStack.openSearch(backStack) } },

                    onCompose = {
                        if (username == null) {
                            onShowLogin()
                        } else {
                            when (val entry = PostDrafts(draftPersistence).entry()) {
                                NewPostEntry.Blank -> pushing { MainBackStack.openCompose(backStack) }
                                is NewPostEntry.Ask -> newPostAsk = entry
                            }
                        }
                    },
                    searchDescription = searchLabel,
                    composeDescription = writeLabel,
                    state = barState,
                )
            }

            SharedTransitionLayout(Modifier.fillMaxSize().trackTapOrigins(origins).nestedScroll(barScroll)) {
                CompositionLocalProvider(
                    LocalSharedTransitionScope provides this,
                    LocalSnackbarHostState provides snackbarHostState,
                    LocalBottomBarState provides barState,
                    LocalOpenRouteSettings provides openRouteSettings,
                ) {
                    NavDisplay(
                        backStack = backStack,
                        modifier = Modifier.fillMaxSize(),
                        onBack = { backStack.removeLastOrNull() },
                        entryDecorators = listOf(
                            rememberSaveableStateHolderNavEntryDecorator(),
                            rememberViewModelStoreNavEntryDecorator(),
                        ),
                        sharedTransitionScope = this@SharedTransitionLayout,
                        transitionSpec = transitions.push,
                        popTransitionSpec = transitions.pop,
                        predictivePopTransitionSpec = transitions.predictivePop,
                        entryProvider = entryProvider {
                            entry<MainDestination.Feed>(metadata = ::motionMetadata) {

                                val feedViewModel = koinViewModel<FeedViewModel>()
                                val feedState by feedViewModel.state.collectAsStateWithLifecycle()
                                LaunchedEffect(feedState.view) { shownFeedView = feedState.view }
                                LaunchedEffect(feedState.typeChoice) { shownTypePick = feedState.typeChoice }
                                LaunchedEffect(pendingFeedView) {
                                    pendingFeedView?.let { view ->

                                        feedViewModel.showFromMenu(view, pendingTypeFilter)
                                        pendingTypeFilter = null
                                        pendingFeedView = null
                                    }
                                }

                                TabScaffold(
                                    tab = MainDestination.Feed,
                                    onOpenDrawer = openDrawer,
                                    title = { FeedViewTitle(view = feedState.view, onSelect = feedViewModel::setView) },
                                ) {
                                    FeedScreen(
                                        viewModel = feedViewModel,
                                        navigation = navigation,
                                        onRequireLogin = onShowLogin,
                                        scrollToTopSignal = feedScrollToTop,
                                    )
                                }
                            }
                            entry<MainDestination.Notifications>(metadata = ::motionMetadata) {

                                val notificationsViewModel = koinViewModel<NotificationsViewModel>()
                                val notificationsState by notificationsViewModel.state.collectAsStateWithLifecycle()
                                TabScaffold(
                                    tab = MainDestination.Notifications,
                                    onOpenDrawer = openDrawer,
                                    actions = {
                                        if (notificationsState.showsMarkAllRead(unreadCount)) {
                                            MarkAllReadAction(
                                                enabled = notificationsState.canMarkAllRead(unreadCount),
                                                marking = notificationsState.markingRead,
                                                onClick = { notificationsViewModel.markAllRead(onShowLogin) },
                                            )
                                        }
                                    },
                                ) {
                                    NotificationsScreen(
                                        navigation = navigation,
                                        onRequireLogin = onShowLogin,
                                        viewModel = notificationsViewModel,
                                        onOpenWarnings = { pushing { MainBackStack.openWarnings(backStack) } },
                                    )
                                }
                            }
                            entry<MainDestination.Profile>(metadata = ::motionMetadata) {

                                TabScaffold(
                                    tab = MainDestination.Profile,
                                    onOpenDrawer = openDrawer,
                                    actions = {
                                        IconButton(onClick = { pushing { MainBackStack.openSettings(backStack) } }) {
                                            Icon(HejtoIcons.Settings, contentDescription = stringResource(R.string.settings_open))
                                        }
                                    },
                                ) {

                                    if (username == null) {
                                        GuestProfilePanel(onShowLogin = onShowLogin)
                                    } else {
                                        OwnProfileContent(
                                            navigation = navigation,
                                            onRequireLogin = onShowLogin,
                                            onLogout = onLogout,
                                            onOpenSavedPosts = { pushing { MainBackStack.openSavedPosts(backStack) } },
                                        )
                                    }
                                }
                            }
                            entry<UserProfile>(metadata = ::motionMetadata) { key ->
                                UserProfileScreen(
                                    username = key.username,
                                    onBack = { backStack.removeLastOrNull() },
                                    navigation = navigation,
                                    onRequireLogin = onShowLogin,


                                    onWriteMessage = if (username != null && !key.username.equals(viewerName ?: username, ignoreCase = true)) ({ name: String -> startRequests.request(name); pushing { MainBackStack.startConversation(backStack, name) } }) else null,
                                )
                            }
                            entry<MessagesPage>(metadata = ::motionMetadata) {
                                MessagesScreen(
                                    onBack = { backStack.removeLastOrNull() },
                                    onOpenConversation = { uuid -> pushing { MainBackStack.openConversation(backStack, uuid) } },
                                    onNewConversation = { pushing { MainBackStack.openNewConversation(backStack) } },
                                    onRequireLogin = onShowLogin,
                                )
                            }
                            entry<ConversationPage>(metadata = ::motionMetadata) { key ->
                                ConversationScreen(
                                    uuid = key.uuid,
                                    onBack = { backStack.removeLastOrNull() },
                                    navigation = navigation,
                                    onRequireLogin = onShowLogin,
                                )
                            }
                            entry<NewConversationPage>(metadata = ::motionMetadata) {
                                NewConversationScreen(
                                    onBack = { backStack.removeLastOrNull() },
                                    onPick = { name -> startRequests.request(name); pushing { MainBackStack.startConversationFromPicker(backStack, name) } },
                                    onRequireLogin = onShowLogin,
                                )
                            }
                            entry<StartConversationPage>(metadata = ::motionMetadata) { key ->
                                StartConversationScreen(
                                    username = key.username,
                                    onBack = { backStack.removeLastOrNull() },
                                    onOpened = { uuid -> MainBackStack.replaceStartWithConversation(backStack, uuid) },
                                    onRequireLogin = onShowLogin,
                                )
                            }
                            entry<TagPage>(metadata = ::motionMetadata) { key ->
                                TagPageScreen(
                                    name = key.name,
                                    onBack = { backStack.removeLastOrNull() },
                                    navigation = navigation,
                                    onRequireLogin = onShowLogin,
                                )
                            }
                            entry<CommunityPage>(metadata = ::motionMetadata) { key ->
                                CommunityPageScreen(
                                    slug = key.slug,
                                    onBack = { backStack.removeLastOrNull() },
                                    onRequireLogin = onShowLogin,
                                    onOpenProfile = navigation.openProfile,
                                    navigation = navigation,
                                )
                            }
                            entry<CommunitiesHub>(metadata = ::motionMetadata) {
                                CommunitiesHubScreen(
                                    onBack = { backStack.removeLastOrNull() },
                                    onOpenCommunity = navigation.openCommunity,
                                    onRequireLogin = onShowLogin,
                                )
                            }
                            entry<TagLists>(metadata = ::motionMetadata) {
                                TagListsScreen(
                                    onBack = { backStack.removeLastOrNull() },
                                    onRequireLogin = onShowLogin,
                                    onOpenTag = navigation.openTag,
                                )
                            }
                            entry<MuteList>(metadata = ::motionMetadata) {
                                MuteListScreen(onBack = { backStack.removeLastOrNull() })
                            }
                            entry<SavedPosts>(metadata = ::motionMetadata) {
                                SavedPostsScreen(
                                    onBack = { backStack.removeLastOrNull() },
                                    navigation = navigation,
                                    onRequireLogin = onShowLogin,
                                )
                            }
                            entry<VideoFeedPage>(metadata = ::motionMetadata) {
                                VideoFeedScreen(
                                    onBack = { backStack.removeLastOrNull() },
                                    navigation = navigation,
                                    onRequireLogin = onShowLogin,
                                )
                            }
                            entry<TinderPage>(metadata = ::motionMetadata) {
                                TinderScreen(
                                    onBack = { backStack.removeLastOrNull() },
                                    onOpenProfile = navigation.openProfile,
                                    onOpenPost = navigation.openPost,
                                )
                            }
                            entry<TinderMyWordsPage>(metadata = ::motionMetadata) {
                                TinderMyWordsScreen(onBack = { backStack.removeLastOrNull() })
                            }
                            entry<DraftsPage>(metadata = ::motionMetadata) {
                                DraftsScreen(
                                    onBack = { backStack.removeLastOrNull() },
                                    onOpenNewPost = { slot -> pushing { MainBackStack.openPostDraft(backStack, slot) } },
                                    onOpenPost = navigation.openPost,
                                    onOpenEdit = navigation.openEditPost,
                                    onRequireLogin = onShowLogin,
                                )
                            }
                            entry<QuestsPage>(metadata = ::motionMetadata) {
                                QuestsScreen(
                                    onBack = { backStack.removeLastOrNull() },
                                    onOpenGive = { pushing { MainBackStack.openGivePioruny(backStack) } },
                                    onOpenAutomation = { pushing { MainBackStack.openQuestAutomation(backStack) } },
                                    onRequireLogin = onShowLogin,
                                )
                            }
                            entry<HejtoStatsPage>(metadata = ::motionMetadata) {
                                StatsChallengesScreen(
                                    onBack = { backStack.removeLastOrNull() },
                                    onOpenRanking = { tag -> pushing { MainBackStack.openHejtoStatsRanking(backStack, tag) } },
                                    onOpenUser = { name -> pushing { MainBackStack.openHejtoStatsUser(backStack, name) } },
                                )
                            }
                            entry<HejtoStatsRankingPage>(metadata = ::motionMetadata) { key ->
                                StatsRankingScreen(
                                    tag = key.tag,
                                    onBack = { backStack.removeLastOrNull() },
                                    onOpenUser = { name -> pushing { MainBackStack.openHejtoStatsUser(backStack, name) } },
                                )
                            }
                            entry<HejtoStatsUserPage>(metadata = ::motionMetadata) { key ->
                                StatsUserScreen(name = key.name, onBack = { backStack.removeLastOrNull() })
                            }
                            entry<GivePiorunyPage>(metadata = ::motionMetadata) {
                                GivePiorunyScreen(
                                    onBack = { backStack.removeLastOrNull() },
                                    navigation = navigation,
                                    onRequireLogin = onShowLogin,
                                )
                            }
                            entry<ChristmasGiftPage>(metadata = ::motionMetadata) {
                                ChristmasGiftScreen(
                                    onBack = { backStack.removeLastOrNull() },
                                    onOpenMessages = { pushing { MainBackStack.openMessages(backStack) } },
                                )
                            }
                            entry<CommandCenterPage>(metadata = ::motionMetadata) {
                                CommandCenterRoute(
                                    onBack = { backStack.removeLastOrNull() },
                                    onRoleLost = { MainBackStack.leaveCommandCenter(backStack) },
                                    navigation = navigation,
                                    onOpenAllReports = { pushing { MainBackStack.openReports(backStack) } },
                                    onOpenReportGroup = { type, identifier -> pushing { MainBackStack.openReportGroup(backStack, type, identifier) } },
                                    onOpenWatchEditor = { pushing { MainBackStack.openWatchEditor(backStack) } },
                                )
                            }
                            entry<CommandCenterDemoPage>(metadata = ::motionMetadata) {
                                CommandCenterDemoScreen(onBack = { backStack.removeLastOrNull() })
                            }
                            entry<WatchEditorPage>(metadata = ::motionMetadata) {
                                WatchEditorScreen(onBack = { backStack.removeLastOrNull() }, onRoleLost = { MainBackStack.leaveWatchEditor(backStack) })
                            }
                            entry<ReportsPage>(metadata = ::motionMetadata) {
                                ReportsScreen(
                                    onBack = { backStack.removeLastOrNull() },
                                    onOpenGroup = { type, identifier -> pushing { MainBackStack.openReportGroup(backStack, type, identifier) } },
                                )
                            }
                            entry<ReportGroupPage>(metadata = ::motionMetadata) { key ->
                                ReportGroupScreen(
                                    type = key.type,
                                    identifier = key.identifier,
                                    onBack = { backStack.removeLastOrNull() },
                                    navigation = navigation,
                                )
                            }
                            entry<UsersDirectory>(metadata = ::motionMetadata) {
                                UsersDirectoryScreen(
                                    onBack = { backStack.removeLastOrNull() },
                                    navigation = navigation,
                                )
                            }
                            entry<SearchPage>(metadata = ::motionMetadata) {
                                SearchScreen(
                                    onBack = { backStack.removeLastOrNull() },
                                    navigation = navigation,
                                    onRequireLogin = onShowLogin,
                                )
                            }
                            entry<Settings>(metadata = ::motionMetadata) {
                                SettingsScreen(
                                    onBack = { backStack.removeLastOrNull() },
                                    onRequireLogin = onShowLogin,

                                    onLogout = {
                                        backStack.removeLastOrNull()
                                        onLogout()
                                    },
                                    onOpenAbout = { pushing { MainBackStack.openAbout(backStack) } },
                                    onOpenBlockedUsers = { pushing { MainBackStack.openBlockedUsers(backStack) } },
                                    onOpenTinderWords = { pushing { MainBackStack.openTinderMyWords(backStack) } },
                                    onOpenTagLists = { pushing { MainBackStack.openTagLists(backStack) } },
                                    onOpenMuteList = { pushing { MainBackStack.openMuteList(backStack) } },
                                    onOpenWarnings = { pushing { MainBackStack.openWarnings(backStack) } },
                                    onOpenBans = { pushing { MainBackStack.openBans(backStack) } },
                                    onOpenProfileImages = { pushing { MainBackStack.openProfileImages(backStack) } },
                                    onOpenCommandCenterDemo = { pushing { MainBackStack.openCommandCenterDemo(backStack) } },
                                    onOpenWatchEditor = { pushing { MainBackStack.openWatchEditor(backStack) } },
                                    onOpenMemorialTexts = { pushing { MainBackStack.openMemorialTexts(backStack) } },
                                    onOpenLoreLibrary = { pushing { MainBackStack.openLoreGuide(backStack) } },
                                    onOpenRouteSettings = { pushing { MainBackStack.openRouteSettings(backStack) } },
                                    onOpenQuestAutomation = { pushing { MainBackStack.openQuestAutomation(backStack) } },
                                )
                            }
                            entry<About>(metadata = ::motionMetadata) {
                                AboutScreen(
                                    onBack = { backStack.removeLastOrNull() },
                                    onOpenLicences = { pushing { MainBackStack.openLicenses(backStack) } },
                                )
                            }
                            entry<BlockedUsers>(metadata = ::motionMetadata) {
                                BlockedUsersScreen(
                                    onBack = { backStack.removeLastOrNull() },
                                    onRequireLogin = onShowLogin,
                                    onOpenProfile = navigation.openProfile,
                                )
                            }
                            entry<Warnings>(metadata = ::motionMetadata) {
                                AccountRecordsScreen(kind = RecordsKind.Warnings, onBack = { backStack.removeLastOrNull() })
                            }
                            entry<Bans>(metadata = ::motionMetadata) {
                                val ban by koinInject<ViewerStore>().ban.collectAsStateWithLifecycle()
                                AccountRecordsScreen(kind = RecordsKind.Bans, onBack = { backStack.removeLastOrNull() }, ban = ban)
                            }
                            entry<ProfileImages>(metadata = ::motionMetadata) {
                                ProfileImagesScreen(onBack = { backStack.removeLastOrNull() }, onRequireLogin = onShowLogin)
                            }
                            entry<Licenses>(metadata = ::motionMetadata) {
                                LicencesScreen(onBack = { backStack.removeLastOrNull() })
                            }
                            entry<LoreGuide>(metadata = ::motionMetadata) { key ->

                                val unlocked = localSettings.settings.collectAsStateWithLifecycle().value.elite.unlocked
                                if (unlocked) {
                                    LoreGuideScreen(onBack = { backStack.removeLastOrNull() }, celebrate = key.celebrate)
                                } else {
                                    LaunchedEffect(Unit) { backStack.removeLastOrNull() }
                                }
                            }
                            entry<RouteSettings>(metadata = ::motionMetadata) {


                                val unlocked = localSettings.settings.collectAsStateWithLifecycle().value.elite.unlocked
                                if (unlocked && BuildConfig.ROUTE_SETTINGS) {
                                    RouteSettingsScreen(onBack = { backStack.removeLastOrNull() })
                                } else {
                                    LaunchedEffect(Unit) { backStack.removeLastOrNull() }
                                }
                            }
                            entry<QuestAutomationSettings>(metadata = ::motionMetadata) {

                                val unlocked = localSettings.settings.collectAsStateWithLifecycle().value.elite.unlocked
                                if (unlocked && questAutomationAvailable()) {
                                    QuestAutomationScreen(onBack = { backStack.removeLastOrNull() })
                                } else {
                                    LaunchedEffect(Unit) { backStack.removeLastOrNull() }
                                }
                            }
                            entry<MemorialTextsEditor>(metadata = ::motionMetadata) {
                                MemorialTextsScreen(onBack = { backStack.removeLastOrNull() })
                            }
                            entry<ComposePost>(metadata = ::motionMetadata) {
                                ComposePostScreen(
                                    onClose = { backStack.removeLastOrNull() },
                                    onRequireLogin = onShowLogin,
                                )
                            }
                            entry<ResumePostDraft>(metadata = ::motionMetadata) { key ->
                                ComposePostScreen(
                                    onClose = { backStack.removeLastOrNull() },
                                    onRequireLogin = onShowLogin,
                                    viewModel = koinViewModel(parameters = { parametersOf(PostDraftSlot(key.draft)) }),
                                )
                            }
                            entry<ComposeShared>(metadata = ::motionMetadata) { key ->
                                val editor = koinViewModel<ComposePostViewModel>(parameters = { parametersOf(SharedPostToken(key.token)) })
                                if (editor.emptyShare) {
                                    LaunchedEffect(Unit) { backStack.removeLastOrNull() }
                                } else {
                                    ComposePostScreen(
                                        onClose = { backStack.removeLastOrNull() },
                                        onRequireLogin = onShowLogin,
                                        viewModel = editor,
                                    )
                                }
                            }
                            entry<EditPost>(metadata = ::motionMetadata) { key ->
                                ComposePostScreen(
                                    onClose = { backStack.removeLastOrNull() },
                                    onRequireLogin = onShowLogin,
                                    viewModel = koinViewModel(parameters = { parametersOf(key.slug) }),
                                )
                            }
                            entry<PostDetail>(metadata = ::motionMetadata) { key ->
                                PostDetailScreen(
                                    slug = key.slug,
                                    fromNotification = key.fromNotification,
                                    commentUuid = key.commentUuid,
                                    onBack = { backStack.removeLastOrNull() },
                                    navigation = navigation,
                                    onRequireLogin = onShowLogin,
                                )
                            }
                        },
                    )
                }
            }

            newPostAsk?.let { ask ->
                NewPostChoiceDialog(
                    ask = ask,
                    onResume = {
                        newPostAsk = null
                        val only = ask.only
                        pushing { if (only != null) MainBackStack.openPostDraft(backStack, only) else MainBackStack.openDrafts(backStack) }
                    },
                    onStartOver = {
                        newPostAsk = null
                        pushing { MainBackStack.openCompose(backStack) }
                    },
                    onDismiss = { newPostAsk = null },
                )
            }
            reactionsTarget?.let { target ->
                ReactionsSheet(
                    target = target,
                    onDismiss = { reactionsTarget = null },
                    onOpenProfile = { name -> navigation.openProfile(name) },
                )
            }
            summonRequest?.let { request ->
                SummonSheet(request = request.copy(viewerName = viewerName), onDismiss = { summonRequest = null })
            }
        }
    }
}

private fun motionMetadata(key: NavKey): Map<String, Any> = NavMotions.metadata(key)

@Composable
private fun TabScaffold(
    tab: MainDestination,
    onOpenDrawer: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    title: @Composable () -> Unit = { Text(stringResource(tab.titleRes)) },
    content: @Composable () -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
        topBar = {
            TopAppBar(
                title = title,

                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(HejtoIcons.Menu, contentDescription = stringResource(R.string.drawer_open))
                    }
                },
                actions = actions,
                scrollBehavior = scrollBehavior,
                colors = HejtoTopAppBarDefaults.colors(),
                expandedHeight = hejtoTopBarHeight(),
            )
        },

        snackbarHost = { ShellSnackbarHost(Modifier.clearOfBottomBar()) },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding).clearOfBottomBar()) { content() }
    }
}
