package pl.hejtownik.android.profile

import pl.hejtownik.android.account.ViewerResolver
import pl.hejtownik.android.account.ViewerStore

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.android.feed.ContentPreferencesSource
import pl.hejtownik.android.feed.FeedStrings
import pl.hejtownik.android.feed.FeedViewModel
import pl.hejtownik.android.feed.PostListLoader
import pl.hejtownik.android.feed.PostListState
import pl.hejtownik.android.feed.toFeedError
import pl.hejtownik.android.interact.InteractionRunner
import pl.hejtownik.android.interact.OwnChange
import pl.hejtownik.android.interact.PostInteractions
import pl.hejtownik.android.interact.RelationActions
import pl.hejtownik.android.interact.RelationState
import pl.hejtownik.android.interact.RelationSubject
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.interact.WriteOutcome
import pl.hejtownik.android.interact.toCreateOutcome
import pl.hejtownik.android.interact.toOutcome
import pl.hejtownik.android.interact.userWrites
import pl.hejtownik.android.useractions.ActionRefusal
import pl.hejtownik.android.useractions.BlockedUsersStore
import pl.hejtownik.android.useractions.loggedInNames
import pl.hejtownik.android.useractions.toRefusal
import pl.hejtownik.core.repo.USER_NOTE_MAX_LENGTH
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.model.Account
import pl.hejtownik.core.repo.FeedQuery
import pl.hejtownik.core.repo.PostRepository
import pl.hejtownik.core.repo.ProfileOrder
import pl.hejtownik.core.repo.UserRepository
import pl.hejtownik.designsystem.component.CommentUi
import java.time.ZoneId
import kotlin.time.Clock

class ProfileViewModel(
    private val target: ProfileTarget,
    private val users: UserRepository,
    private val posts: PostRepository,
    private val sessionManager: SessionManager,
    private val viewer: ViewerStore,
    private val interactions: PostInteractions,
    private val runner: InteractionRunner,
    private val messages: SnackbarController,
    private val strings: FeedStrings,
    private val savedState: SavedStateHandle,
    private val contentPreferences: ContentPreferencesSource = ContentPreferencesSource.None,
    private val clock: Clock = Clock.System,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val blocked: BlockedUsersStore = BlockedUsersStore(),
    private val viewerResolver: ViewerResolver? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(
        ProfileUiState(
            isOwn = isTheViewers(),
            view = savedState.get<String>(KEY_VIEW)?.let { name -> ProfileView.entries.firstOrNull { it.name == name } } ?: ProfileView.Posts,
            order = savedState.get<String>(KEY_ORDER)?.let { name -> ProfileOrder.entries.firstOrNull { it.name == name } } ?: ProfileOrder.Newest,
        ),
    )
    val state: StateFlow<ProfileUiState> = _state.asStateFlow()

    private var postsOf: String = (target as? ProfileTarget.User)?.username.orEmpty()
    private var listStarted = false
    private var relations: RelationActions? = null
    private var headerJob: Job? = null

    private var noteEpoch = 0
    private var headerGeneration = 0

    private val loaders: Map<ProfileView, PostListLoader<ProfileUiState>> = mapOf(
        ProfileView.Posts to postLoader(ProfileView.Posts, KEY_REVEALED) { state, list -> state.copy(list = list) },
        ProfileView.CommentedPosts to postLoader(ProfileView.CommentedPosts, "$KEY_REVEALED-commented") { state, list -> state.copy(commentedList = list) },
        ProfileView.LikedPosts to postLoader(ProfileView.LikedPosts, "$KEY_REVEALED-liked") { state, list -> state.copy(likedList = list) },
    )

    private val commentsLoader = UserCommentsLoader(
        scope = viewModelScope,
        posts = posts,
        sessionManager = sessionManager,
        strings = strings,
        clock = clock,
        zone = zone,
        holder = _state,
        asked = { postsOf to _state.value.order },
    )

    private val loadedFor = HashMap<ProfileView, Pair<String, ProfileOrder>>()
    private val startedViews = HashSet<ProfileView>()

    private fun postLoader(
        view: ProfileView,
        revealedKey: String,
        write: (ProfileUiState, PostListState) -> ProfileUiState,
    ) = PostListLoader(
        scope = viewModelScope,
        posts = posts,
        sessionManager = sessionManager,
        interactions = interactions,
        strings = strings,
        clock = clock,
        zone = zone,
        holder = _state,
        read = {
            when (view) {
                ProfileView.CommentedPosts -> it.commentedList
                ProfileView.LikedPosts -> it.likedList
                else -> it.list
            }
        },
        write = write,
        queryFor = { page -> view.posts!!.query(postsOf, _state.value.order, page, FeedViewModel.PAGE_SIZE) },
        revealed = (savedState.get<Any?>(revealedKey) as? List<*>)?.filterIsInstance<String>()?.toSet().orEmpty(),
        onRevealedChanged = { savedState[revealedKey] = ArrayList(it) },
        blurNsfw = { contentPreferences.preferences.value.blurNsfw },
        blurChanges = contentPreferences.preferences.map { it.blurNsfw },
    )

    private val activeLoader: PostListLoader<ProfileUiState>? get() = loaders[_state.value.view]

    init {
        loadHeader(keepContent = false)
        reloadWhenTheSessionChanges()
        followWhoTheViewerIs()
        learnWhoTheViewerIs()
        refreshWhenOwnContentChanges()
        refreshWhenTheViewersPicturesChange()
    }

    private fun refreshWhenTheViewersPicturesChange() {
        viewModelScope.launch {
            var shown: List<String?>? = null
            viewer.account.collect { account ->
                val pictures = account?.let { listOf(it.avatarUrl, it.backgroundUrl, it.userbarUrl) }
                val changed = shown != null && pictures != null && pictures != shown
                shown = pictures
                if (changed && _state.value.isOwn && _state.value.header is ProfileHeaderState.Content) loadHeader(keepContent = true)
            }
        }
    }

    private fun refreshWhenOwnContentChanges() {
        viewModelScope.launch {
            interactions.ownContentChanged.collect { event ->
                val affected = when (event.change) {
                    OwnChange.CommentEdited, OwnChange.CommentDeleted -> listOf(ProfileView.Comments)
                    OwnChange.PostEdited, OwnChange.PostDeleted -> listOf(ProfileView.Posts, ProfileView.CommentedPosts, ProfileView.LikedPosts)
                }
                for (view in affected) {
                    if (view !in startedViews) continue
                    if (view == _state.value.view) {
                        if (view == ProfileView.Comments) commentsLoader.refresh() else loaders.getValue(view).refresh()
                    } else {
                        loadedFor.remove(view)
                    }
                }
            }
        }
    }

    private fun learnWhoTheViewerIs() {
        if (target !is ProfileTarget.User || viewer.username.value != null) return
        val resolver = viewerResolver ?: return
        viewModelScope.launch { resolver.ensureName() }
    }

    private fun isTheViewers(): Boolean = target is ProfileTarget.Own || (target is ProfileTarget.User && viewer.isViewer(target.username))

    private fun followWhoTheViewerIs() {
        if (target !is ProfileTarget.User) return
        viewModelScope.launch {
            viewer.username.collect { _state.update { it.copy(isOwn = isTheViewers()) } }
        }
    }



    private fun loadHeader(keepContent: Boolean) {
        headerJob?.cancel()
        val generation = ++headerGeneration
        if (!keepContent) _state.update { it.copy(header = ProfileHeaderState.Loading) }

        val blockedGeneration = blocked.generation
        headerJob = viewModelScope.launch {

            var account: Account? = null
            val username = when (target) {
                is ProfileTarget.User -> target.username
                ProfileTarget.Own -> when (val answer = users.me()) {
                    is ApiResult.Ok -> {
                        account = answer.value
                        answer.value.username
                    }
                    is ApiResult.Err -> {
                        if (generation == headerGeneration) showHeaderError(answer.error, keepContent)
                        return@launch
                    }
                }
            }
            when (val result = users.user(username)) {
                is ApiResult.Ok -> if (generation == headerGeneration) {
                    val profile = result.value

                    val anotherUser = listStarted && !profile.username.equals(postsOf, ignoreCase = true)
                    postsOf = profile.username
                    relations = if (target is ProfileTarget.User) relationsOf(profile.username) else null
                    if (target is ProfileTarget.User) blocked.setIfCurrent(blockedGeneration, profile.username, profile.isBlocked)
                    _state.update {
                        it.copy(
                            header = ProfileHeaderState.Content(profile.toHeaderUi(zone(), account)),
                            relation = RelationState(followed = profile.isFollowed, blocked = profile.isBlocked),
                        )
                    }
                    listStarted = true
                    if (anotherUser) loadedFor.clear()
                    showContentOf(_state.value.view)
                }
                is ApiResult.Err -> if (generation == headerGeneration) showHeaderError(result.error, keepContent)
            }
        }
    }

    private fun showHeaderError(error: ApiError, keepContent: Boolean) {

        if (keepContent && _state.value.header is ProfileHeaderState.Content) return
        val header = if (error == ApiError.NotFound && target is ProfileTarget.User) {
            ProfileHeaderState.NotFound
        } else {
            ProfileHeaderState.Error(error.toFeedError())
        }
        _state.update { it.copy(header = header) }
    }

    private fun reloadWhenTheSessionChanges() {

        var shownFor: String? = (sessionManager.state.value as? SessionState.LoggedIn)?.username
        viewModelScope.launch {
            sessionManager.loggedInNames().collect { name ->
                if (name != shownFor) {
                    val previous = shownFor
                    shownFor = name


                    forgetTheNoteOfThePreviousAccount()
                    if (target is ProfileTarget.Own && (name == null || previous != null)) {

                        forgetTheAccountThatLeft()
                        if (name != null) loadHeader(keepContent = false)
                    } else {
                        loadHeader(keepContent = _state.value.header is ProfileHeaderState.Content)
                    }
                }
            }
        }
    }

    private fun forgetTheNoteOfThePreviousAccount() {
        noteEpoch++
        _state.update { state ->
            val header = state.header
            val cleared = if (header is ProfileHeaderState.Content && header.profile.note != null) {
                ProfileHeaderState.Content(header.profile.copy(note = null))
            } else {
                header
            }
            state.copy(header = cleared, noteEditor = null)
        }
    }

    private fun forgetTheAccountThatLeft() {
        headerJob?.cancel()
        headerGeneration++
        postsOf = ""
        relations = null
        loaders.values.forEach { it.clear() }
        commentsLoader.clear()
        loadedFor.clear()
        _state.update { it.copy(header = ProfileHeaderState.Loading, relation = RelationState(), noteEditor = null) }
    }

    fun refresh() {
        if (_state.value.header is ProfileHeaderState.Content) {
            loadHeader(keepContent = true)
            if (_state.value.view == ProfileView.Comments) commentsLoader.refresh() else activeLoader?.refresh()
        } else {
            loadHeader(keepContent = false)
        }
    }

    fun retry() {
        if (_state.value.header !is ProfileHeaderState.Content) {
            loadHeader(keepContent = false)
        } else if (_state.value.view == ProfileView.Comments) {
            commentsLoader.retry()
        } else {
            activeLoader?.retry()
        }
    }



    fun selectView(view: ProfileView) {
        if (_state.value.view == view) return
        savedState[KEY_VIEW] = view.name
        _state.update { it.copy(view = view) }
        showContentOf(view)
    }

    fun selectOrder(order: ProfileOrder) {
        if (_state.value.order == order) return
        savedState[KEY_ORDER] = order.name
        _state.update { it.copy(order = order) }
        showContentOf(_state.value.view)
    }

    private fun showContentOf(view: ProfileView) {
        if (!listStarted) return
        val wanted = postsOf to _state.value.order
        if (loadedFor[view] == wanted) return
        loadedFor[view] = wanted
        if (view == ProfileView.Comments) {
            if (startedViews.add(view)) commentsLoader.start() else commentsLoader.loadFirstPage(refreshing = false)
        } else {
            val loader = loaders.getValue(view)
            if (startedViews.add(view)) loader.start() else loader.loadFirstPage(refreshing = false)
        }
    }

    fun loadNext() {
        if (_state.value.view == ProfileView.Comments) commentsLoader.loadNext() else activeLoader?.loadNext()
    }

    fun relabel() {
        loaders.values.forEach { it.relabel() }
        commentsLoader.relabel()
    }

    fun toggleLike(slug: String, wantsLiked: Boolean, onRequireLogin: () -> Unit) = activeLoader?.toggleLike(slug, wantsLiked, onRequireLogin) ?: Unit

    fun toggleFavorite(slug: String, wantsFavorited: Boolean, onRequireLogin: () -> Unit) = activeLoader?.toggleFavorite(slug, wantsFavorited, onRequireLogin) ?: Unit

    fun toggleFollowPost(slug: String, wantsFollowed: Boolean, onRequireLogin: () -> Unit) = activeLoader?.toggleFollow(slug, wantsFollowed, onRequireLogin) ?: Unit

    fun reveal(slug: String) = activeLoader?.reveal(slug) ?: Unit

    fun toggleCommentLike(commentId: String, wantsLiked: Boolean, onRequireLogin: () -> Unit) {
        val row = commentsLoader.find(commentId) ?: return
        var countBefore = 0
        interactions.toggleCommentLike(
            slug = row.postSlug,
            commentId = commentId,
            wantsLiked = wantsLiked,
            apply = apply@{
                val comment = commentsLoader.find(commentId)?.comment ?: return@apply false
                if (!comment.likesEnabled || comment.liked == wantsLiked) return@apply false
                countBefore = comment.likeCount
                commentsLoader.update(commentId) { it.withLike(wantsLiked, (countBefore + if (wantsLiked) 1 else -1).coerceAtLeast(0)) }
            },
            rollback = { commentsLoader.update(commentId) { if (it.liked == wantsLiked) it.withLike(!wantsLiked, countBefore) else it } },
            onRequireLogin = onRequireLogin,
        )
    }



    fun toggleFollow(wantsFollowed: Boolean, onRequireLogin: () -> Unit) {
        if (_state.value.isOwn) return
        relations?.toggleFollow(wantsFollowed, onRequireLogin)
    }

    fun toggleBlock(wantsBlocked: Boolean, onRequireLogin: () -> Unit) {
        if (_state.value.isOwn) return
        relations?.toggleBlock(wantsBlocked, onRequireLogin)
    }

    private fun relationsOf(username: String): RelationActions {

        val blockedGeneration = blocked.generation
        return RelationActions(
            subject = RelationSubject.User,
            name = username,
            runner = runner,
            messages = messages,
            writes = userWrites(users, username),
            change = { transform ->
                _state.update { it.copy(relation = transform(it.relation)) }

                blocked.setIfCurrent(blockedGeneration, username, _state.value.relation.blocked)
            },
        )
    }



    fun openNoteEditor(onRequireLogin: () -> Unit) {
        if (_state.value.isOwn) return
        val header = _state.value.header as? ProfileHeaderState.Content ?: return
        if (sessionManager.state.value !is SessionState.LoggedIn) {
            onRequireLogin()
            return
        }
        val note = header.profile.note
        _state.update { it.copy(noteEditor = NoteEditorUi(draft = note.orEmpty().take(NOTE_DRAFT_MAX_CHARS), hasNote = note != null)) }
    }

    fun setNoteDraft(text: String) {
        _state.update { state -> state.noteEditor?.takeIf { !it.busy }?.let { state.copy(noteEditor = it.copy(draft = text.take(NOTE_DRAFT_MAX_CHARS), refusal = null)) } ?: state }
    }

    fun closeNoteEditor() {
        _state.update { if (it.noteEditor?.busy == true) it else it.copy(noteEditor = null) }
    }

    fun saveNote(onRequireLogin: () -> Unit) {
        val editor = _state.value.noteEditor ?: return

        if (editor.busy || editor.draft.isBlank() || editor.draft.trim().length > USER_NOTE_MAX_LENGTH) return
        val header = _state.value.header as? ProfileHeaderState.Content ?: return
        val username = header.profile.username
        _state.update { it.copy(noteEditor = editor.copy(busy = true, refusal = null)) }
        val epoch = noteEpoch
        viewModelScope.launch {
            val result = users.saveNote(username, editor.draft, hasNote = editor.hasNote)

            if (epoch != noteEpoch) return@launch
            when (val outcome = result.toCreateOutcome()) {
                WriteOutcome.Done -> showNote(username, editor.draft.trim())
                WriteOutcome.LoginNeeded -> {
                    _state.update { state -> state.copy(noteEditor = state.noteEditor?.copy(busy = false)) }
                    onRequireLogin()
                }
                is WriteOutcome.Failed -> noteFailed((result as? ApiResult.Err)?.toRefusal() ?: ActionRefusal(outcome.reason))
            }
        }
    }

    fun deleteNote(onRequireLogin: () -> Unit) {
        val editor = _state.value.noteEditor ?: return
        if (editor.busy || !editor.hasNote) return
        val header = _state.value.header as? ProfileHeaderState.Content ?: return
        val username = header.profile.username
        _state.update { it.copy(noteEditor = editor.copy(busy = true, refusal = null)) }
        val epoch = noteEpoch
        viewModelScope.launch {
            val result = users.deleteNote(username)
            if (epoch != noteEpoch) return@launch
            when (val outcome = result.toOutcome(wantsOn = false)) {
                WriteOutcome.Done -> showNote(username, null)
                WriteOutcome.LoginNeeded -> {
                    _state.update { state -> state.copy(noteEditor = state.noteEditor?.copy(busy = false)) }
                    onRequireLogin()
                }
                is WriteOutcome.Failed -> noteFailed((result as? ApiResult.Err)?.toRefusal() ?: ActionRefusal(outcome.reason))
            }
        }
    }

    private fun noteFailed(refusal: ActionRefusal) {
        _state.update { state -> state.copy(noteEditor = state.noteEditor?.copy(busy = false, refusal = refusal)) }
    }

    private fun showNote(username: String, note: String?) {
        _state.update { state ->
            val header = state.header as? ProfileHeaderState.Content
            if (header == null || !header.profile.username.equals(username, ignoreCase = true)) {
                state.copy(noteEditor = null)
            } else {
                state.copy(header = ProfileHeaderState.Content(header.profile.copy(note = note)), noteEditor = null)
            }
        }
    }

    private companion object {
        const val KEY_REVEALED = "profile_revealed"
        const val KEY_VIEW = "profile_view"
        const val KEY_ORDER = "profile_order"

        const val NOTE_DRAFT_MAX_CHARS = USER_NOTE_MAX_LENGTH * 2
    }
}

private fun CommentUi.withLike(liked: Boolean, count: Int): CommentUi = copy(liked = liked, likeCount = count)
