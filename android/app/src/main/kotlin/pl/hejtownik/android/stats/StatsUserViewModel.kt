package pl.hejtownik.android.stats

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.android.nav.cleanUsernameOrNull
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.stats.HejtoStatsRepository
import pl.hejtownik.core.stats.LatestAchievement
import pl.hejtownik.core.stats.StatsResult
import pl.hejtownik.core.stats.UserStatsPage

@Immutable
data class UserStatsUiState(
    val name: String,
    val paired: Boolean = false,
    val own: Boolean = false,
    val stats: StatsLoad<UserStatsPage> = StatsLoad.Idle,
    val achievements: StatsLoad<List<LatestAchievement>> = StatsLoad.Idle,
    val refreshing: Boolean = false,
)

class StatsUserViewModel(
    name: String,
    paired: StateFlow<Boolean>,
    sessionManager: SessionManager,
    private val repository: HejtoStatsRepository,
) : ViewModel() {

    private val clean: String? = cleanUsernameOrNull(name)
    private val account: String? = (sessionManager.state.value as? SessionState.LoggedIn)?.username

    private val _state = MutableStateFlow(
        UserStatsUiState(
            name = clean ?: name,
            paired = paired.value,
            own = clean != null && account != null && clean.equals(account, ignoreCase = true),
            stats = if (clean == null) StatsLoad.Failed(StatsProblem.NotFound) else StatsLoad.Idle,
        ),
    )
    val state: StateFlow<UserStatsUiState> = _state.asStateFlow()

    private var job: Job? = null

    init {
        viewModelScope.launch {
            paired.collect { isPaired ->
                _state.update { it.copy(paired = isPaired) }
                if (isPaired) {
                    load(refreshing = false)
                } else {
                    job?.cancel()
                    _state.update { it.copy(stats = if (clean == null) it.stats else StatsLoad.Idle, achievements = StatsLoad.Idle, refreshing = false) }
                }
            }
        }
    }

    fun refresh() {
        val now = _state.value
        if (now.paired) load(refreshing = now.stats is StatsLoad.Ready || now.achievements is StatsLoad.Ready)
    }

    private fun load(refreshing: Boolean) {
        val who = clean ?: return
        job?.cancel()
        _state.update {
            it.copy(
                stats = if (refreshing && it.stats is StatsLoad.Ready) it.stats else StatsLoad.Loading,
                achievements = if (refreshing && it.achievements is StatsLoad.Ready) it.achievements else StatsLoad.Loading,
                refreshing = refreshing,
            )
        }
        job = viewModelScope.launch {
            val page = repository.user(who)
            _state.update { it.copy(stats = page.toLoad(shouldExist = false, keep = it.stats)) }
            val latest = repository.latestAchievements()
            _state.update {
                it.copy(
                    achievements = when (latest) {
                        is StatsResult.Ok -> StatsLoad.Ready(
                            latest.value.filter { entry -> entry.user.equals(who, ignoreCase = true) },
                            latest.fetchedAtMillis,
                            latest.stale,
                        )
                        is StatsResult.Err -> keepOrFail(it.achievements, latest.error.toProblem(shouldExist = true))
                    },
                    refreshing = false,
                )
            }
        }
    }

    private fun <T> StatsResult<T>.toLoad(shouldExist: Boolean, keep: StatsLoad<T>): StatsLoad<T> = when (this) {
        is StatsResult.Ok -> StatsLoad.Ready(value, fetchedAtMillis, stale)
        is StatsResult.Err -> keepOrFail(keep, error.toProblem(shouldExist))
    }

    private fun <T> keepOrFail(current: StatsLoad<T>, problem: StatsProblem): StatsLoad<T> = if (current is StatsLoad.Ready<T>) current else StatsLoad.Failed(problem)
}
