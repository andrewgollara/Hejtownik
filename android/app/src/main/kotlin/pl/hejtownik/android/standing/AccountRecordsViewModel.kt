package pl.hejtownik.android.standing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.feed.toFeedError
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.profile.cleanedOrNull
import pl.hejtownik.android.profile.clipText
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.repo.UserRepository
import java.time.ZoneId
import kotlin.time.Clock

enum class RecordsKind { Warnings, Bans }

data class RecordRowUi(
    val id: String,
    val by: String?,
    val reason: String?,
    val note: String?,
    val day: String?,
    val endsAtDay: String?,

    val active: Boolean,
) {
    override fun toString(): String = "RecordRowUi(id=$id, day=$day)"
}

sealed interface RecordsState {
    data object Loading : RecordsState
    data object LoggedOut : RecordsState
    data class Failed(val kind: FeedError) : RecordsState

    data class Content(
        val rows: List<RecordRowUi>,
        val hasMore: Boolean = false,
        val loadingMore: Boolean = false,
        val moreFailed: Boolean = false,
    ) : RecordsState
}

class AccountRecordsViewModel(
    private val kind: RecordsKind,
    private val users: UserRepository,
    private val sessionManager: SessionManager,
    private val viewer: ViewerStore,
    private val clock: Clock = Clock.System,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
) : ViewModel() {
    private val _state = MutableStateFlow<RecordsState>(RecordsState.Loading)
    val state: StateFlow<RecordsState> = _state.asStateFlow()
    private var page = 0
    private var job: Job? = null

    init {
        load()
    }

    fun retry() = load()

    private fun load() {
        job?.cancel()
        if (sessionManager.state.value !is SessionState.LoggedIn) {
            _state.value = RecordsState.LoggedOut
            return
        }
        _state.value = RecordsState.Loading
        job = viewModelScope.launch {
            when (val result = fetch(1)) {
                is ApiResult.Err -> _state.value = RecordsState.Failed(result.error.toFeedError())
                is ApiResult.Ok -> {
                    page = 1
                    _state.value = RecordsState.Content(rows = result.value.rows, hasMore = result.value.hasMore)
                }
            }
        }
    }

    fun loadMore() {
        val current = _state.value as? RecordsState.Content ?: return
        if (!current.hasMore || current.loadingMore) return
        _state.value = current.copy(loadingMore = true, moreFailed = false)
        job = viewModelScope.launch {
            when (val result = fetch(page + 1)) {
                is ApiResult.Err -> _state.update { (it as? RecordsState.Content)?.copy(loadingMore = false, moreFailed = true) ?: it }
                is ApiResult.Ok -> {
                    page += 1
                    _state.update { state ->
                        val content = state as? RecordsState.Content ?: return@update state
                        val known = content.rows.map { it.id }.toSet()
                        content.copy(rows = content.rows + result.value.rows.filter { it.id !in known }, hasMore = result.value.hasMore, loadingMore = false)
                    }
                }
            }
        }
    }

    private class Loaded(val rows: List<RecordRowUi>, val hasMore: Boolean)

    private suspend fun fetch(number: Int): ApiResult<Loaded> {
        val now = clock.now()
        val z = zone()
        return when (kind) {
            RecordsKind.Warnings -> when (val result = users.warnings(number, PAGE_SIZE)) {
                is ApiResult.Err -> result
                is ApiResult.Ok -> ApiResult.Ok(
                    Loaded(
                        rows = result.value.items.mapIndexed { index, warning ->
                            val ui = warning.toUi(z)
                            RecordRowUi(
                                id = warning.uuid ?: "w$number-$index",
                                by = ui.author,
                                reason = ui.reason,
                                note = null,
                                day = ui.day,
                                endsAtDay = null,
                                active = false,
                            )
                        },
                        hasMore = result.value.hasNext && result.value.items.isNotEmpty(),
                    ),
                )
            }
            RecordsKind.Bans -> {
                val name = viewerName() ?: return ApiResult.Err(pl.hejtownik.core.api.ApiError.Unauthorized)
                when (val result = users.bans(name, number, PAGE_SIZE)) {
                    is ApiResult.Err -> result
                    is ApiResult.Ok -> ApiResult.Ok(
                        Loaded(
                            rows = result.value.items.mapIndexed { index, ban ->
                                RecordRowUi(
                                    id = ban.uuid ?: "b$number-$index",
                                    by = null,
                                    reason = ban.reason.cleanedOrNull()?.let { clipText(it, RECORD_TEXT_MAX_CHARS) },
                                    note = ban.note.cleanedOrNull()?.let { clipText(it, RECORD_TEXT_MAX_CHARS) },
                                    day = ban.createdAt?.let { formatDay(it, z) },
                                    endsAtDay = ban.expireAt?.let { formatDay(it, z) },
                                    active = ban.isActiveAt(now),
                                )
                            },
                            hasMore = result.value.hasNext && result.value.items.isNotEmpty(),
                        ),
                    )
                }
            }
        }
    }

    private suspend fun viewerName(): String? {
        viewer.username.value?.let { return it }
        return (users.me() as? ApiResult.Ok)?.value?.username?.also { viewer.set(it) }
    }

    private companion object {
        const val PAGE_SIZE = 20
    }
}
