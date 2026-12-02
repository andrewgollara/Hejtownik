package pl.hejtownik.android.community

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.feed.toFeedError
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.interact.SnackbarMessage
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.interact.WriteKind
import pl.hejtownik.android.interact.WriteOutcome
import pl.hejtownik.android.interact.toOutcome
import pl.hejtownik.android.profile.AVATAR_MIN_WIDTH
import pl.hejtownik.android.profile.hejtoImageOrNull
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.model.Community
import pl.hejtownik.core.model.CommunityMember
import pl.hejtownik.core.repo.CommunityRepository

data class CommunityHeaderUi(
    val name: String,
    val slug: String,
    val description: String?,
    val category: String?,
    val members: Int,
    val posts: Int,
    val memberAtLoad: Boolean,
)

sealed interface CommunityHeaderState {
    data object Loading : CommunityHeaderState
    data class Content(val community: CommunityHeaderUi) : CommunityHeaderState

    data object NotFound : CommunityHeaderState
    data class Error(val kind: FeedError) : CommunityHeaderState
}

enum class MemberRole { Owner, Admin, Moderator, Member }

data class MemberRowUi(val username: String, val avatarUrl: String?, val role: MemberRole)

data class MembersUiState(
    val rows: List<MemberRowUi> = emptyList(),
    val loading: Boolean = true,
    val error: FeedError? = null,
    val hasMore: Boolean = false,
    val loadingMore: Boolean = false,
    val moreFailed: Boolean = false,
)

data class CommunityPageUiState(
    val header: CommunityHeaderState = CommunityHeaderState.Loading,

    val joined: Boolean = false,

    val busy: Boolean = false,

    val confirmingLeave: Boolean = false,
    val members: MembersUiState = MembersUiState(),
) {

    val memberCount: Int?
        get() {
            val community = (header as? CommunityHeaderState.Content)?.community ?: return null
            val shift = (if (joined) 1 else 0) - (if (community.memberAtLoad) 1 else 0)
            return (community.members + shift).coerceAtLeast(0)
        }
}

class CommunityPageViewModel(
    private val slug: String,
    private val communities: CommunityRepository,
    private val sessionManager: SessionManager,
    private val messages: SnackbarController,
) : ViewModel() {

    private val _state = MutableStateFlow(CommunityPageUiState())
    val state: StateFlow<CommunityPageUiState> = _state.asStateFlow()

    private var nextPage = 1

    init {
        load()
    }

    private fun isLoggedIn() = sessionManager.state.value is SessionState.LoggedIn

    fun retry() {
        if (_state.value.header !is CommunityHeaderState.Content) load() else if (_state.value.members.error != null) loadMembers(first = true)
    }

    private fun load() {
        _state.update { CommunityPageUiState() }
        viewModelScope.launch {
            when (val result = communities.community(slug)) {
                is ApiResult.Err -> _state.update {
                    it.copy(header = if (result.error == ApiError.NotFound) CommunityHeaderState.NotFound else CommunityHeaderState.Error(result.error.toFeedError()))
                }
                is ApiResult.Ok -> {
                    val community = result.value
                    _state.update { it.copy(header = CommunityHeaderState.Content(community.toHeader()), joined = community.isMember) }
                    loadMembers(first = true)
                }
            }
        }
    }

    fun loadMore() {
        val members = _state.value.members
        if (!members.hasMore || members.loadingMore || members.loading) return
        loadMembers(first = false)
    }

    private fun loadMembers(first: Boolean) {
        if (first) nextPage = 1
        _state.update { it.copy(members = if (first) MembersUiState(loading = true) else it.members.copy(loadingMore = true, moreFailed = false)) }
        val page = nextPage
        viewModelScope.launch {
            when (val result = communities.members(slug, page = page, pageSize = PAGE_SIZE)) {
                is ApiResult.Err -> _state.update {
                    it.copy(
                        members = if (first) MembersUiState(loading = false, error = result.error.toFeedError()) else it.members.copy(loadingMore = false, moreFailed = true),
                    )
                }
                is ApiResult.Ok -> {
                    nextPage = page + 1
                    val added = result.value.items.mapNotNull { it.toRow() }
                    _state.update { state ->
                        val known = if (first) emptySet() else state.members.rows.map { it.username.lowercase() }.toSet()
                        val rows = (if (first) emptyList() else state.members.rows) + added.filter { it.username.lowercase() !in known }
                        state.copy(members = MembersUiState(rows = rows, loading = false, hasMore = result.value.hasNext && result.value.items.isNotEmpty()))
                    }
                }
            }
        }
    }

    fun join(onRequireLogin: () -> Unit) {
        val current = _state.value
        if (current.header !is CommunityHeaderState.Content || current.busy || current.joined) return
        if (!isLoggedIn()) return onRequireLogin()
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            finish(communities.join(slug), wantsMember = true, onRequireLogin)
        }
    }

    fun askLeave(onRequireLogin: () -> Unit) {
        val current = _state.value
        if (current.header !is CommunityHeaderState.Content || current.busy || !current.joined) return
        if (!isLoggedIn()) return onRequireLogin()
        _state.update { it.copy(confirmingLeave = true) }
    }

    fun cancelLeave() {
        _state.update { if (it.busy) it else it.copy(confirmingLeave = false) }
    }

    fun confirmLeave(onRequireLogin: () -> Unit) {
        val current = _state.value
        if (!current.confirmingLeave || current.busy || !current.joined) return
        if (!isLoggedIn()) {
            _state.update { it.copy(confirmingLeave = false) }
            return onRequireLogin()
        }
        _state.update { it.copy(busy = true, confirmingLeave = false) }
        viewModelScope.launch {
            finish(communities.leave(slug), wantsMember = false, onRequireLogin)
        }
    }

    private fun finish(result: ApiResult<Unit>, wantsMember: Boolean, onRequireLogin: () -> Unit) {
        when (val outcome = result.toOutcome(wantsOn = wantsMember)) {
            WriteOutcome.Done -> {
                _state.update { it.copy(busy = false, joined = wantsMember) }

                loadMembers(first = true)
            }
            WriteOutcome.LoginNeeded -> {
                _state.update { it.copy(busy = false) }
                onRequireLogin()
            }
            is WriteOutcome.Failed -> {
                _state.update { it.copy(busy = false) }
                messages.show(SnackbarMessage(SnackbarText.WriteFailed(if (wantsMember) WriteKind.JoinCommunity else WriteKind.LeaveCommunity, outcome.reason, slug)))
            }
        }
    }

    private fun Community.toHeader() = CommunityHeaderUi(
        name = name,
        slug = this.slug,
        description = description?.trim()?.takeIf { it.isNotEmpty() },
        category = category?.name,
        members = numMembers.coerceAtLeast(0),
        posts = numPosts.coerceAtLeast(0),
        memberAtLoad = isMember,
    )

    private fun CommunityMember.toRow(): MemberRowUi? {
        val user = user ?: return null
        val role = when (role?.lowercase()) {
            "owner" -> MemberRole.Owner
            "admin", "administrator" -> MemberRole.Admin
            "moderator" -> MemberRole.Moderator
            else -> MemberRole.Member
        }
        return MemberRowUi(user.username, user.avatar?.bestFor(AVATAR_MIN_WIDTH)?.hejtoImageOrNull(), role)
    }

    private companion object {
        const val PAGE_SIZE = 25
    }
}
