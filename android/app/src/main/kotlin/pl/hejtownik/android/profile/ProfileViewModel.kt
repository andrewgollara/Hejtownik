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
import pl.hejtownik.android.feed.toFeedError
import pl.hejtownik.android.interact.InteractionRunner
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
import pl.hejtownik.core.repo.UserRepository
import java.time.ZoneId
import kotlin.time.Clock

class ProfileViewModel(
    private val target: ProfileTarget,
    private val users: UserRepository,
    posts: PostRepository,
    private val sessionManager: SessionManager,
    private val viewer: ViewerStore,
    interactions: PostInteractions,
    private val runner: InteractionRunner,
    private val messages: SnackbarController,
    strings: FeedStrings,
    private val savedState: SavedStateHandle,
    contentPreferences: ContentPreferencesSource = ContentPreferencesSource.None,
    clock: Clock = Clock.System,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val blocked: BlockedUsersStore = BlockedUsersStore(),
    private val viewerResolver: ViewerResolver? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(ProfileUiState(isOwn = isTheViewers()))
    val state: StateFlow<ProfileUiState> = _state.asStateFlow()

    private var postsOf: String = (target as? ProfileTarget.User)?.username.orEmpty()
    private var listStarted = false
    private var relations: RelationActions? = null
    private var headerJob: Job? = null

    private var noteEpoch = 0
    private var headerGeneration = 0

    private val list = PostListLoader(
        scope = viewModelScope,
        posts = posts,
        sessionManager = sessionManager,
        interactions = interactions,
        strings = strings,
        clock = clock,
        zone = zone,
        holder = _state,
        read = { it.list },
        write = { state, list -> state.copy(list = list) },
        queryFor = { page -> FeedQuery(users = listOf(postsOf), page = page, pageSize = FeedViewModel.PAGE_SIZE) },
        revealed = (savedState.get<Any?>(KEY_REVEALED) as? List<*>)?.filterIsInstance<String>()?.toSet().orEmpty(),
        onRevealedChanged = { savedState[KEY_REVEALED] = ArrayList(it) },
        blurNsfw = { contentPreferences.preferences.value.blurNsfw },
        blurChanges = contentPreferences.preferences.map { it.blurNsfw },
    )

    init {
        loadHeader(keepContent = false)
        reloadWhenTheSessionChanges()
        followWhoTheViewerIs()
        learnWhoTheViewerIs()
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
                    if (!listStarted) {
                        listStarted = true
                        list.start()
                    } else if (anotherUser) {
                        list.loadFirstPage(refreshing = false)
                    }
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
        list.clear()
        _state.update { it.copy(header = ProfileHeaderState.Loading, relation = RelationState(), noteEditor = null) }
    }

    fun refresh() {
        if (_state.value.header is ProfileHeaderState.Content) {
            loadHeader(keepContent = true)
            list.refresh()
        } else {
            loadHeader(keepContent = false)
        }
    }

    fun retry() {
        if (_state.value.header is ProfileHeaderState.Content) list.retry() else loadHeader(keepContent = false)
    }

    fun loadNext() = list.loadNext()

    fun relabel() = list.relabel()

    fun toggleLike(slug: String, wantsLiked: Boolean, onRequireLogin: () -> Unit) = list.toggleLike(slug, wantsLiked, onRequireLogin)

    fun toggleFavorite(slug: String, wantsFavorited: Boolean, onRequireLogin: () -> Unit) = list.toggleFavorite(slug, wantsFavorited, onRequireLogin)

    fun toggleFollowPost(slug: String, wantsFollowed: Boolean, onRequireLogin: () -> Unit) = list.toggleFollow(slug, wantsFollowed, onRequireLogin)

    fun reveal(slug: String) = list.reveal(slug)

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

        const val NOTE_DRAFT_MAX_CHARS = USER_NOTE_MAX_LENGTH * 2
    }
}
