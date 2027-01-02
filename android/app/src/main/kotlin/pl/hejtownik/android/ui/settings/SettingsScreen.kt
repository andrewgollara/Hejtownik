package pl.hejtownik.android.ui.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import pl.hejtownik.designsystem.component.LocalSettingsQuery
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.text.SettingsSearch
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import pl.hejtownik.android.quests.reminder.QuestReminderCoordinator
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.BuildConfig
import pl.hejtownik.android.R
import pl.hejtownik.android.community.CommunityPick
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.settings.AccountPanel
import pl.hejtownik.android.settings.AnimatedImages
import pl.hejtownik.android.settings.AppVersion
import pl.hejtownik.android.settings.BannerSource
import pl.hejtownik.android.settings.FontSizeChoice
import pl.hejtownik.android.settings.EmbedPolicy
import pl.hejtownik.android.settings.HomeChoice
import pl.hejtownik.android.settings.InterfaceSizeChoice
import pl.hejtownik.android.messages.notify.SystemSettingsLinks
import pl.hejtownik.android.settings.LocalSettings
import pl.hejtownik.android.settings.MessagingSettingsViewModel
import pl.hejtownik.android.settings.SettingsUiState
import pl.hejtownik.android.settings.SettingsViewModel
import pl.hejtownik.android.settings.ThemeChoice
import pl.hejtownik.android.settings.appVersionOf
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.android.ui.community.CommunityPickerSheet
import pl.hejtownik.android.ui.profile.LogoutDialog
import pl.hejtownik.android.commandcenter.WidgetLayout
import pl.hejtownik.core.livewatch.LiveProfile
import pl.hejtownik.core.model.AccountFlag
import pl.hejtownik.core.model.AccountSettings
import pl.hejtownik.core.model.DefaultPostType
import pl.hejtownik.core.model.DefaultSort
import pl.hejtownik.designsystem.component.HejtoChoice
import pl.hejtownik.designsystem.component.HejtoChoiceDialog
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.component.HejtoSettingsGroupSurface
import pl.hejtownik.designsystem.component.HejtoSettingsFold
import pl.hejtownik.designsystem.component.HejtoSettingsHeader
import pl.hejtownik.designsystem.component.ThrobberStyle
import pl.hejtownik.designsystem.theme.AvatarShape
import pl.hejtownik.designsystem.theme.CardDensity
import pl.hejtownik.designsystem.theme.CornerStyle
import pl.hejtownik.designsystem.motion.LocalReducedMotion
import pl.hejtownik.designsystem.theme.HejtoPalette
import pl.hejtownik.designsystem.theme.HejtoSettingsMetrics
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onRequireLogin: () -> Unit,
    onLogout: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenLoreLibrary: () -> Unit,
    onOpenMemorialTexts: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = koinViewModel(),
    onOpenRouteSettings: () -> Unit = {},
    onOpenQuestAutomation: () -> Unit = {},
    onOpenBlockedUsers: () -> Unit = {},
    onOpenTinderWords: () -> Unit = {},
    onOpenTagLists: () -> Unit = {},
    onOpenWarnings: () -> Unit = {},
    onOpenBans: () -> Unit = {},
    onOpenProfileImages: () -> Unit = {},
    onOpenCommandCenterDemo: () -> Unit = {},
    onOpenWatchEditor: () -> Unit = {},
    onOpenMuteList: () -> Unit = {},
    messagingViewModel: MessagingSettingsViewModel = koinViewModel(),
) {
    val accountState by viewModel.state.collectAsStateWithLifecycle()
    val messagingState by messagingViewModel.state.collectAsStateWithLifecycle()
    val state = remember(accountState, messagingState) { accountState.copy(messaging = messagingState) }
    val context = LocalContext.current
    val links = koinInject<SystemSettingsLinks>()


    val questCoordinator = koinInject<QuestReminderCoordinator>()
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        messagingViewModel.onSystemChanged()
        questCoordinator.recheck()
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, messagingViewModel) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) { messagingViewModel.onSystemChanged(); questCoordinator.recheck() } }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val version = remember(context) { appVersionOf(context) }
    VersionTapHost(modifier = modifier, unlockedMessage = R.string.settings_elite_unlocked) { onVersionTap ->
        val actions = remember(viewModel, messagingViewModel, links, permissionLauncher, onVersionTap, onRequireLogin, onLogout, onOpenAbout, onOpenLoreLibrary, onOpenMemorialTexts, onOpenRouteSettings, onOpenQuestAutomation, onOpenBlockedUsers, onOpenTinderWords, onOpenTagLists, onOpenWarnings, onOpenBans, onOpenProfileImages, onOpenCommandCenterDemo, onOpenWatchEditor, onOpenMuteList) {
            SettingsActions(
                messaging = MessagingActions(
                    onMessages = { on -> if (messagingViewModel.setMessagesEnabled(on)) permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                    onReplies = { on -> if (messagingViewModel.setRepliesEnabled(on)) permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                    onOnlyFromFollowed = messagingViewModel::setOnlyFromFollowed,
                    onQuietHours = messagingViewModel::setQuietHoursEnabled,
                    onQuietFrom = messagingViewModel::setQuietFrom,
                    onQuietTo = messagingViewModel::setQuietTo,
                    onInterval = messagingViewModel::setPollInterval,
                    onTextMode = messagingViewModel::setTextMode,
                    onBubbles = messagingViewModel::setBubbles,
                    onBubbleAnswer = messagingViewModel::answerBubbleOffer,
                    onBubbleDismiss = messagingViewModel::dismissBubbleOffer,
                    onCheckNow = messagingViewModel::checkNow,
                    onClear = messagingViewModel::clearData,
                    onOpenAppNotificationSettings = links::openAppNotificationSettings,
                    onOpenChannelSettings = links::openChannelSettings,
                    onOpenBubbleSettings = links::openBubbleSettings,
                    onTestBubble = messagingViewModel::sendTestBubble,
                ),
                onCommandCenterProfile = viewModel::setCommandCenterProfile,
                onStaffBreakdown = viewModel::setStaffBreakdown,
                onCommandCenterDayCap = viewModel::setCommandCenterDayCap,
                onCommandCenterLayout = viewModel::setCommandCenterLayout,
                onClearCommandCenterData = viewModel::clearCommandCenterData,
                onTheme = viewModel::setTheme,
                onAmoled = viewModel::setAmoled,
                onDynamicColor = viewModel::setDynamicColor,
                onPreviewsFromOtherSites = viewModel::setPreviewsFromOtherSites,
                onEmbedPolicy = viewModel::setEmbedPolicy,
                onAnimatedAvatars = viewModel::setAnimatedAvatars,
                onAnimatedImages = viewModel::setAnimatedImages,
                onThrobber = viewModel::setThrobber,
                onHomeView = viewModel::setHomeView,
                onFontSize = viewModel::setFontSize,
                onInterfaceSize = viewModel::setInterfaceSize,
                onPalette = viewModel::setPalette,
                onCardDensity = viewModel::setCardDensity,
                onCornerStyle = viewModel::setCornerStyle,
                onAvatarShape = viewModel::setAvatarShape,
                onShowCounters = viewModel::setShowCounters,
                onShowRankBadges = viewModel::setShowRankBadges,
                onNaturalFeedImages = viewModel::setNaturalFeedImages,
                onCompactBars = viewModel::setCompactBars,
                onMirrorBottomBar = viewModel::setMirrorBottomBar,
                onDoubleTapLike = viewModel::setDoubleTapLike,
                onBannerSource = viewModel::setBannerSource,
                onDefaultCommunity = viewModel::setDefaultCommunity,
                onResetAppearance = viewModel::resetAppearance,
                onFlag = { flag, value -> viewModel.setFlag(flag, value, onRequireLogin) },
                onSort = { viewModel.setDefaultSort(it, onRequireLogin) },
                onPostType = { viewModel.setDefaultPostType(it, onRequireLogin) },
                onRetry = viewModel::retry,
                onLogin = onRequireLogin,
                onLogout = onLogout,
                onForgetPassword = viewModel::forgetPassword,
                onLockElite = viewModel::lockElite,
                onQuestReminders = { on ->
                    viewModel.setQuestReminders(on)
                    if (on && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                },
                onStatsEnable = viewModel::enableStats,
                onStatsDisable = viewModel::disableStats,
                onTinderEnable = viewModel::enableTinder,
                onTinderDisable = viewModel::disableTinder,
                onTinderDeleteData = viewModel::deleteTinderData,
                onOpenTinderWords = onOpenTinderWords,
                onOpenAbout = onOpenAbout,
                onVersionTap = onVersionTap,
                onOpenLoreLibrary = onOpenLoreLibrary,
                onOpenMemorialTexts = onOpenMemorialTexts,
                onOpenRouteSettings = onOpenRouteSettings,
                onOpenQuestAutomation = onOpenQuestAutomation,
                onOpenBlockedUsers = onOpenBlockedUsers,
                onOpenMuteList = onOpenMuteList,
                onOpenTagLists = onOpenTagLists,
                onOpenWarnings = onOpenWarnings,
                onOpenBans = onOpenBans,
                onOpenProfileImages = onOpenProfileImages,
                onOpenCommandCenterDemo = onOpenCommandCenterDemo,
                onOpenWatchEditor = onOpenWatchEditor,
            )
        }
        Scaffold(
            topBar = { HejtoDetailTopBar(title = stringResource(R.string.settings_title), onBack = onBack) },
            snackbarHost = { ShellSnackbarHost() },
        ) { innerPadding ->
            SettingsContent(state = state, version = version, actions = actions, modifier = Modifier.padding(innerPadding))
        }
    }
}

class SettingsActions(
    val onCommandCenterProfile: (LiveProfile) -> Unit = {},
    val onStaffBreakdown: (Boolean) -> Unit = {},
    val onCommandCenterDayCap: (Int?) -> Unit = {},
    val onCommandCenterLayout: (WidgetLayout) -> Unit = {},
    val onClearCommandCenterData: () -> Unit = {},
    val onTheme: (ThemeChoice) -> Unit = {},
    val onAmoled: (Boolean) -> Unit = {},
    val onDynamicColor: (Boolean) -> Unit = {},
    val onPreviewsFromOtherSites: (Boolean) -> Unit = {},
    val onEmbedPolicy: (EmbedPolicy) -> Unit = {},
    val onAnimatedAvatars: (Boolean) -> Unit = {},
    val onAnimatedImages: (AnimatedImages) -> Unit = {},
    val onThrobber: (ThrobberStyle) -> Unit = {},
    val onHomeView: (HomeChoice) -> Unit = {},
    val onFontSize: (FontSizeChoice) -> Unit = {},
    val onInterfaceSize: (InterfaceSizeChoice) -> Unit = {},
    val onPalette: (HejtoPalette) -> Unit = {},
    val onCardDensity: (CardDensity) -> Unit = {},
    val onCornerStyle: (CornerStyle) -> Unit = {},
    val onAvatarShape: (AvatarShape) -> Unit = {},
    val onShowCounters: (Boolean) -> Unit = {},
    val onShowRankBadges: (Boolean) -> Unit = {},
    val onNaturalFeedImages: (Boolean) -> Unit = {},
    val onCompactBars: (Boolean) -> Unit = {},
    val onMirrorBottomBar: (Boolean) -> Unit = {},
    val onDoubleTapLike: (Boolean) -> Unit = {},
    val onBannerSource: (BannerSource) -> Unit = {},
    val onDefaultCommunity: (CommunityPick?) -> Unit = {},
    val onResetAppearance: () -> Unit = {},
    val onFlag: (AccountFlag, Boolean) -> Unit = { _, _ -> },
    val onSort: (DefaultSort) -> Unit = {},
    val onPostType: (DefaultPostType) -> Unit = {},
    val onRetry: () -> Unit = {},
    val onLogin: () -> Unit = {},
    val onLogout: () -> Unit = {},
    val onForgetPassword: () -> Unit = {},
    val onLockElite: () -> Unit = {},
    val onQuestReminders: (Boolean) -> Unit = {},
    val onStatsEnable: () -> Unit = {},
    val onStatsDisable: () -> Unit = {},
    val onTinderEnable: () -> Unit = {},
    val onTinderDisable: () -> Unit = {},
    val onTinderDeleteData: () -> Unit = {},
    val onOpenTinderWords: () -> Unit = {},
    val onOpenAbout: () -> Unit = {},
    val onVersionTap: () -> Unit = {},
    val onOpenLoreLibrary: () -> Unit = {},
    val onOpenMemorialTexts: () -> Unit = {},
    val onOpenRouteSettings: () -> Unit = {},
    val onOpenQuestAutomation: () -> Unit = {},
    val onOpenBlockedUsers: () -> Unit = {},
    val onOpenTagLists: () -> Unit = {},
    val onOpenWarnings: () -> Unit = {},
    val onOpenBans: () -> Unit = {},
    val onOpenProfileImages: () -> Unit = {},
    val onOpenCommandCenterDemo: () -> Unit = {},
    val onOpenWatchEditor: () -> Unit = {},
    val onOpenMuteList: () -> Unit = {},
    val messaging: MessagingActions = MessagingActions(),
)

internal fun groupHeaderIndex(groups: List<SettingsGroup>, id: String, pinPreviews: Boolean, flipped: List<String>): Int {
    var index = 1
    for (group in groups) {
        if (group.id == id) return index
        index++
        if (group.openByDefault != (group.id in flipped)) {
            if (!pinPreviews && group.pinnedPreview != null) index++
            index++
        }
    }
    return -1
}

private enum class Choosing { None, Sort, PostType, Home, Community }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SettingsContent(
    state: SettingsUiState,
    version: AppVersion,
    actions: SettingsActions,
    modifier: Modifier = Modifier,
    routeRows: Boolean = BuildConfig.ROUTE_SETTINGS,
) {
    var choosing by rememberSaveable { mutableStateOf(Choosing.None) }
    var askingToLogOut by rememberSaveable { mutableStateOf(false) }
    var askingToForgetPassword by rememberSaveable { mutableStateOf(false) }

    val dialogs = SettingsDialogRequests(
        onChooseHome = { choosing = Choosing.Home },
        onChooseCommunity = { choosing = Choosing.Community },
        onChooseSort = { choosing = Choosing.Sort },
        onChoosePostType = { choosing = Choosing.PostType },
        onLogout = { askingToLogOut = true },
        onForgetPassword = { askingToForgetPassword = true },
    )
    val groups = settingsGroups(SettingsGroupScope(state, version, actions, dialogs, routeRows))


    val density = LocalDensity.current
    val pinPreviews = shouldPinPreview(
        windowHeightDp = LocalWindowInfo.current.containerSize.height / density.density,
        textScale = density.fontScale * state.local.interfaceSize.scale,
        interfaceSize = state.local.interfaceSize,
    )

    var query by rememberSaveable { mutableStateOf("") }

    var flipped by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val searching = SettingsSearch.words(query).isNotEmpty()
    val listState = rememberLazyListState()

    var nothingFound by remember { mutableStateOf(false) }
    val groupCount = groups.size
    val reducedMotion = LocalReducedMotion.current


    val unlocked = state.local.elite.unlocked
    var wasUnlocked by remember { mutableStateOf(unlocked) }
    LaunchedEffect(unlocked) {
        if (unlocked && !wasUnlocked && !searching) {
            if (SettingsGroupIds.Elite in flipped) flipped = ArrayList(flipped - SettingsGroupIds.Elite)
            val index = groupHeaderIndex(groups, SettingsGroupIds.Elite, pinPreviews, flipped)
            if (index >= 0) {
                if (reducedMotion) listState.scrollToItem(index) else listState.animateScrollToItem(index)
            }
        }
        wasUnlocked = unlocked
    }
    LaunchedEffect(searching, groupCount) {
        snapshotFlow {
            val found = listState.layoutInfo.visibleItemsInfo.filter { (it.key as? String)?.startsWith(FoundKeyPrefix) == true }
            searching && found.size == groupCount && found.all { it.size == 0 }
        }.collect { nothingFound = it }
    }

    LazyColumn(state = listState, modifier = modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = HejtoSpacing.xl)) {
        item(key = "#search", contentType = "search") {
            SettingsSearchField(query = query, onQueryChange = { query = it })
        }
        if (searching) {
            for (group in groups) {
                item(key = FoundKeyPrefix + group.id, contentType = "found") { FoundGroup(group, query) }
            }
            if (nothingFound) {
                item(key = "#nothing", contentType = "nothing") {
                    Text(
                        text = stringResource(R.string.settings_search_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(HejtoSpacing.xxl).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
        } else {
            for (group in groups) {
                val preview = group.pinnedPreview
                val open = group.openByDefault != (group.id in flipped)
                stickyHeader(key = "#header:${group.id}", contentType = "header") {
                    GroupHeader(
                        title = stringResource(group.titleRes),
                        infoNote = group.infoRes?.let { stringResource(it) },
                        preview = if (pinPreviews) preview else null,
                        open = open,
                        onToggle = { flipped = if (group.id in flipped) ArrayList(flipped - group.id) else ArrayList(flipped + group.id) },
                    )
                }
                if (open) {
                    if (!pinPreviews && preview != null) {
                        item(key = "#preview:${group.id}", contentType = "preview") { PreviewBlock(preview) }
                    }
                    item(key = "#group:${group.id}", contentType = "group") {
                        HejtoSettingsGroupSurface(content = group.content)
                    }
                }
            }
        }
    }

    val ready = (state.account as? AccountPanel.Ready)?.settings
    if (choosing == Choosing.Community) {

        CommunityPickerSheet(
            selectedSlug = state.local.defaultCommunity?.slug,
            onPick = { actions.onDefaultCommunity(it) },
            onClear = { actions.onDefaultCommunity(null) },
            onDismiss = { choosing = Choosing.None },
        )
    }
    if (choosing == Choosing.Home) {
        HejtoChoiceDialog(
            title = stringResource(R.string.settings_home_view),
            choices = HomeChoice.entries.map { HejtoChoice(it, stringResource(it.labelRes)) },
            selected = state.local.homeView,
            onSelect = actions.onHomeView,
            onDismiss = { choosing = Choosing.None },
            dismissLabel = stringResource(R.string.settings_choice_cancel),
        )
    }
    if (choosing == Choosing.Sort && ready != null) {
        HejtoChoiceDialog(
            title = stringResource(R.string.settings_default_sort),
            choices = SortChoices.map { HejtoChoice(it, stringResource(checkNotNull(it.labelRes))) },
            selected = ready.defaultSort,
            onSelect = actions.onSort,
            onDismiss = { choosing = Choosing.None },
            dismissLabel = stringResource(R.string.settings_choice_cancel),
        )
    }
    if (choosing == Choosing.PostType && ready != null) {
        HejtoChoiceDialog(
            title = stringResource(R.string.settings_default_post_type),
            choices = PostTypeChoices.map { HejtoChoice(it, stringResource(checkNotNull(it.labelRes))) },
            selected = ready.defaultPostType,
            onSelect = actions.onPostType,
            onDismiss = { choosing = Choosing.None },
            dismissLabel = stringResource(R.string.settings_choice_cancel),
        )
    }
    if (askingToLogOut) {
        LogoutDialog(
            onConfirm = {
                askingToLogOut = false
                actions.onLogout()
            },
            onDismiss = { askingToLogOut = false },
        )
    }
    if (askingToForgetPassword) {
        ForgetPasswordDialog(
            onConfirm = {
                askingToForgetPassword = false
                actions.onForgetPassword()
            },
            onDismiss = { askingToForgetPassword = false },
        )
    }
}

private const val PinnedPreviewMinWindowHeightDp = 1000

private const val PinnedPreviewMaxTextScale = 1.15f

internal fun shouldPinPreview(windowHeightDp: Float, textScale: Float, interfaceSize: InterfaceSizeChoice): Boolean =
    windowHeightDp >= PinnedPreviewMinWindowHeightDp && textScale < PinnedPreviewMaxTextScale && interfaceSize != InterfaceSizeChoice.Comfortable

@Composable
private fun GroupHeader(title: String, infoNote: String?, preview: (@Composable () -> Unit)?, open: Boolean, onToggle: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxWidth()) {
        Column {
            val action = stringResource(if (open) R.string.settings_group_fold else R.string.settings_group_unfold)
            HejtoSettingsHeader(title, infoNote = infoNote, fold = HejtoSettingsFold(open = open, label = action, onToggle = onToggle))
            if (preview != null && open) {
                PreviewBlock(preview)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

private const val FoundKeyPrefix = "#found:"

private const val EmptyGroupSlackPx = 3

@Composable
private fun FoundGroup(group: SettingsGroup, query: String) {
    val nameMatches = SettingsSearch.matches(query, stringResource(group.titleRes))

    val emptyHeight = with(LocalDensity.current) { (HejtoSettingsMetrics.groupPaddingVertical * 2).roundToPx() + EmptyGroupSlackPx }
    CompositionLocalProvider(LocalSettingsQuery provides if (nameMatches) null else query) {
        Layout(
            content = {
                HejtoSettingsHeader(stringResource(group.titleRes), infoNote = group.infoRes?.let { stringResource(it) })
                HejtoSettingsGroupSurface(content = group.content)
            },
        ) { measurables, constraints ->
            val placeables = measurables.map { it.measure(constraints.copy(minHeight = 0)) }
            val surface = placeables.last()
            if (surface.height <= emptyHeight) {
                layout(0, 0) {}
            } else {
                layout(constraints.maxWidth, placeables.sumOf { it.height }) {
                    var y = 0
                    for (placeable in placeables) {
                        placeable.place(0, y)
                        y += placeable.height
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSearchField(query: String, onQueryChange: (String) -> Unit) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        placeholder = { Text(stringResource(R.string.settings_search_hint)) },
        leadingIcon = { Icon(HejtoIcons.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(HejtoIcons.Close, contentDescription = stringResource(R.string.settings_search_clear))
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        shape = CircleShape,
        modifier = Modifier.fillMaxWidth().padding(horizontal = HejtoSpacing.l, vertical = HejtoSpacing.s),
    )
}

@Composable
private fun PreviewBlock(preview: @Composable () -> Unit) {
    Box(Modifier.padding(start = HejtoSettingsMetrics.groupMargin, end = HejtoSettingsMetrics.groupMargin, bottom = HejtoSpacing.s)) { preview() }
}

@Composable
private fun ForgetPasswordDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_forget_password_dialog_title)) },
        text = { Text(stringResource(R.string.settings_forget_password_dialog_body)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.settings_forget_password_dialog_confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_choice_cancel)) } },
    )
}

private val PreviewVersion = AppVersion(name = "0.1.0", code = 1)

@PreviewLightDark
@PreviewFontScale
@Composable
private fun SettingsMemberPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            SettingsContent(
                state = SettingsUiState(
                    local = LocalSettings(theme = ThemeChoice.Dark),
                    accountName = "kasia",
                    account = AccountPanel.Ready(AccountSettings(showNsfw = true, defaultSort = DefaultSort.Top7d)),
                    passwordStored = true,
                ),
                version = PreviewVersion,
                actions = SettingsActions(),
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun SettingsGuestPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            SettingsContent(state = SettingsUiState(), version = PreviewVersion, actions = SettingsActions())
        }
    }
}

@PreviewLightDark
@Composable
private fun SettingsFailedPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            SettingsContent(
                state = SettingsUiState(accountName = "kasia", account = AccountPanel.Failed(FeedError.Network)),
                version = PreviewVersion,
                actions = SettingsActions(),
            )
        }
    }
}
