package pl.hejtownik.android.ui.profile

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import pl.hejtownik.android.R
import pl.hejtownik.android.feed.PostListState
import pl.hejtownik.android.nav.ContentNavigation
import pl.hejtownik.android.memorial.MemorialTexts
import pl.hejtownik.android.profile.ProfileHeaderState
import pl.hejtownik.android.profile.ProfileTarget
import pl.hejtownik.android.profile.ProfileUiState
import pl.hejtownik.android.profile.ProfileViewModel
import pl.hejtownik.android.settings.LocalSettingsStore
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.android.ui.common.LoadingPanel
import pl.hejtownik.android.ui.common.NotFoundPanel
import pl.hejtownik.android.ui.feed.FeedErrorState
import pl.hejtownik.android.ui.feed.PostListActions
import pl.hejtownik.android.ui.feed.PostListSection
import pl.hejtownik.android.ui.useractions.NoteEditorSheet
import pl.hejtownik.android.ui.useractions.ReportHost
import pl.hejtownik.android.useractions.ReportViewModel
import pl.hejtownik.core.repo.ReportTarget
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.component.HejtoNavBarDefaults
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme

@Composable
fun UserProfileScreen(
    username: String,
    onBack: () -> Unit,
    navigation: ContentNavigation,
    onRequireLogin: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ProfileViewModel = koinViewModel(parameters = { parametersOf(ProfileTarget.User(username)) }),
    reportViewModel: ReportViewModel = koinViewModel(),
    onWriteMessage: ((username: String) -> Unit)? = null,
    localSettings: LocalSettingsStore = koinInject(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val memorialTexts = localSettings.settings.collectAsStateWithLifecycle().value.elite.texts

    val userActions = remember(viewModel, reportViewModel, username, onRequireLogin, onWriteMessage) {
        ProfileUserActions(
            onReport = { reportViewModel.start(ReportTarget.User(username), onRequireLogin) },
            onEditNote = { viewModel.openNoteEditor(onRequireLogin) },
            onWriteMessage = onWriteMessage?.let { write -> { write(username) } },
        )
    }
    Scaffold(
        modifier = modifier,
        topBar = { HejtoDetailTopBar(title = stringResource(R.string.profile_title_user, username), onBack = onBack) },
        snackbarHost = { ShellSnackbarHost() },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            ProfileContent(
                state = state,
                navigation = navigation,
                actions = viewModel.postActions(onRequireLogin),
                onFollowToggle = { wants -> viewModel.toggleFollow(wants, onRequireLogin) },
                onBlockToggle = { wants -> viewModel.toggleBlock(wants, onRequireLogin) },
                onBack = onBack,
                bottomPadding = HejtoSpacing.screenMargin,
                userActions = userActions,
                memorialTexts = memorialTexts,
            )
        }
    }
    state.noteEditor?.let { editor ->
        NoteEditorSheet(
            username = username,
            editor = editor,
            onDraft = viewModel::setNoteDraft,
            onSave = { viewModel.saveNote(onRequireLogin) },
            onDelete = { viewModel.deleteNote(onRequireLogin) },
            onClose = viewModel::closeNoteEditor,
        )
    }
    ReportHost(viewModel = reportViewModel, onRequireLogin = onRequireLogin)
}

class ProfileUserActions(
    val onReport: (() -> Unit)? = null,
    val onEditNote: (() -> Unit)? = null,
    val onWriteMessage: (() -> Unit)? = null,
) {
    val any: Boolean get() = onReport != null || onEditNote != null || onWriteMessage != null

    companion object {
        val None = ProfileUserActions()
    }
}

@Composable
fun OwnProfileContent(
    navigation: ContentNavigation,
    onRequireLogin: () -> Unit,
    onLogout: () -> Unit,
    onOpenSavedPosts: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ProfileViewModel = koinViewModel(parameters = { parametersOf(ProfileTarget.Own) }),
    localSettings: LocalSettingsStore = koinInject(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val memorialTexts = localSettings.settings.collectAsStateWithLifecycle().value.elite.texts
    var askingToLogOut by rememberSaveable { mutableStateOf(false) }
    ProfileContent(
        state = state,
        navigation = navigation,
        actions = viewModel.postActions(onRequireLogin),
        onFollowToggle = {},
        onBlockToggle = {},
        onBack = {},
        onLogoutClick = { askingToLogOut = true },
        onOpenSavedPosts = onOpenSavedPosts,
        modifier = modifier,
        memorialTexts = memorialTexts,
    )
    if (askingToLogOut) {
        LogoutDialog(
            onConfirm = {
                askingToLogOut = false
                onLogout()
            },
            onDismiss = { askingToLogOut = false },
        )
    }
}

private fun ProfileViewModel.postActions(onRequireLogin: () -> Unit) = PostListActions(
    onLikeToggle = { slug, wants -> toggleLike(slug, wants, onRequireLogin) },
    onFavoriteToggle = { slug, wants -> toggleFavorite(slug, wants, onRequireLogin) },
    onFollowToggle = { slug, wants -> toggleFollowPost(slug, wants, onRequireLogin) },
    onReveal = ::reveal,
    onRefresh = ::refresh,
    onRetry = ::retry,
    onLoadNext = ::loadNext,
    onResume = ::relabel,
)

@Composable
fun ProfileContent(
    state: ProfileUiState,
    navigation: ContentNavigation,
    actions: PostListActions,
    onFollowToggle: (wantsFollowed: Boolean) -> Unit,
    onBlockToggle: (wantsBlocked: Boolean) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onLogoutClick: (() -> Unit)? = null,
    onOpenSavedPosts: (() -> Unit)? = null,
    bottomPadding: Dp = HejtoNavBarDefaults.ContentBottomPadding,
    userActions: ProfileUserActions = ProfileUserActions.None,
    memorialTexts: List<String> = MemorialTexts.Defaults,
) {
    when (val header = state.header) {
        ProfileHeaderState.Loading -> LoadingPanel(stringResource(R.string.profile_loading), modifier)
        ProfileHeaderState.NotFound -> NotFoundPanel(
            message = stringResource(R.string.profile_not_found),
            backLabel = stringResource(R.string.profile_back),
            onBack = onBack,
            modifier = modifier,
        )
        is ProfileHeaderState.Error -> Box(modifier.fillMaxSize()) {
            FeedErrorState(kind = header.kind, onRetry = actions.onRetry, modifier = Modifier.align(Alignment.TopCenter))
        }
        is ProfileHeaderState.Content -> {
            val deleted = header.profile.isDeleted
            val list: @Composable (Modifier) -> Unit = { listModifier ->
                PostListSection(
                    list = state.list,
                    navigation = navigation,
                    actions = actions,
                    modifier = listModifier,
                    bottomPadding = bottomPadding,
                    header = {
                        item(key = "#profile", contentType = "profile") {
                            ProfileHeader(
                                profile = header.profile,
                                relation = state.relation,
                                isOwn = state.isOwn,
                                onFollowToggle = onFollowToggle,
                                onBlockToggle = onBlockToggle,
                                onLogoutClick = onLogoutClick,
                                onOpenSavedPosts = onOpenSavedPosts,
                                userActions = userActions,
                                modifier = if (deleted) Modifier.obituaryLook() else Modifier,
                            )
                        }
                        item(key = "#posts-heading", contentType = "heading") {
                            Text(
                                text = stringResource(R.string.profile_posts_heading),
                                style = MaterialTheme.typography.titleLarge,
                                modifier = Modifier.padding(horizontal = HejtoSpacing.screenMargin, vertical = HejtoSpacing.m).semantics { heading() },
                            )
                        }
                    },
                    empty = {
                        Text(
                            text = stringResource(if (state.isOwn) R.string.profile_own_posts_empty else R.string.profile_posts_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = HejtoSpacing.xxl, vertical = HejtoSpacing.xl),
                        )
                    },
                )
            }

            if (deleted) {
                Box(modifier) {
                    list(Modifier.fillMaxSize())
                    MemorialOverlay(texts = memorialTexts)
                }
            } else {
                list(modifier)
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun ProfileStatesPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            ProfileContent(
                state = ProfileUiState(isOwn = false, header = ProfileHeaderState.NotFound, list = PostListState()),
                navigation = ContentNavigation.None,
                actions = PostListActions({ _, _ -> }, { _, _ -> }, { _, _ -> }, {}, {}, {}, {}, {}),
                onFollowToggle = {},
                onBlockToggle = {},
                onBack = {},
            )
        }
    }
}
