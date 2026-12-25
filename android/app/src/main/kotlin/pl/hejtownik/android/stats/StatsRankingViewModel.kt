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
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.stats.AntiDopingCheck
import pl.hejtownik.core.stats.Challenge
import pl.hejtownik.core.stats.ChallengeCatalogue
import pl.hejtownik.core.stats.ChallengeDirection
import pl.hejtownik.core.stats.HejtoStatsRepository
import pl.hejtownik.core.stats.RankingPage
import pl.hejtownik.core.stats.RankingRow
import pl.hejtownik.core.stats.StatsComparison
import pl.hejtownik.core.stats.StatsPeriod
import pl.hejtownik.core.stats.StatsResult
import java.time.LocalDate

enum class RankingView { Ranking, Check }

enum class RankingScope { Month, Year }

@Immutable
data class RankingUiState(
    val tag: String,
    val challenge: Challenge?,
    val paired: Boolean = false,
    val account: String? = null,
    val view: RankingView = RankingView.Ranking,
    val scope: RankingScope = RankingScope.Month,
    val year: Int,
    val month: Int,
    val comparison: StatsComparison = StatsComparison.PreviousPeriod,
    val ranking: StatsLoad<RankingPage> = StatsLoad.Idle,
    val check: StatsLoad<AntiDopingCheck> = StatsLoad.Idle,
    val refreshing: Boolean = false,
    val refreshProblem: StatsProblem? = null,
    val currentYear: Int,
    val currentMonth: Int,
) {
    fun isOwn(row: RankingRow): Boolean = account != null && row.user.equals(account, ignoreCase = true)

    val canCheck: Boolean get() = challenge?.hasCheck ?: true

    val markupUnverified: Boolean get() = challenge?.direction == ChallengeDirection.Measurement

    val canStepMonthBack: Boolean get() = year > MIN_YEAR || month > 1
    val canStepMonthForward: Boolean get() = year < currentYear || (year == currentYear && month < currentMonth)
    val canStepYearBack: Boolean get() = year > MIN_YEAR
    val canStepYearForward: Boolean get() = year < currentYear

    val showsCurrent: Boolean
        get() = when (scope) {
            RankingScope.Month -> year == currentYear && month == currentMonth
            RankingScope.Year -> year == currentYear
        }

    companion object {
        const val MIN_YEAR = 2023
    }
}

class StatsRankingViewModel(
    tag: String,
    paired: StateFlow<Boolean>,
    sessionManager: SessionManager,
    private val repository: HejtoStatsRepository,
    private val figures: MyMonthFigures,
    private val today: () -> LocalDate = { LocalDate.now() },
) : ViewModel() {

    private val challenge: Challenge? = ChallengeCatalogue.byTag(tag)
    private val cleanTag: String = challenge?.tag ?: tag.trim().removePrefix("#")

    private val _state = MutableStateFlow(
        today().let { now ->
            RankingUiState(
                tag = cleanTag,
                challenge = challenge,
                paired = paired.value,
                account = (sessionManager.state.value as? SessionState.LoggedIn)?.username,
                year = now.year,
                month = now.monthValue,
                currentYear = now.year,
                currentMonth = now.monthValue,
            )
        },
    )
    val state: StateFlow<RankingUiState> = _state.asStateFlow()

    private var rankingJob: Job? = null
    private var checkJob: Job? = null

    init {
        viewModelScope.launch {
            sessionManager.state.collect { session -> _state.update { it.copy(account = (session as? SessionState.LoggedIn)?.username) } }
        }
        viewModelScope.launch {
            paired.collect { isPaired ->
                _state.update { it.copy(paired = isPaired) }
                if (isPaired) {
                    loadRanking(refreshing = false)
                } else {
                    rankingJob?.cancel()
                    checkJob?.cancel()
                    _state.update { it.copy(ranking = StatsLoad.Idle, check = StatsLoad.Idle, refreshing = false, refreshProblem = null) }
                }
            }
        }
    }

    fun selectView(view: RankingView) {
        val now = _state.value
        if (view == RankingView.Check && !now.canCheck) return
        _state.update { it.copy(view = view) }
        if (view == RankingView.Check && now.paired && now.check == StatsLoad.Idle) loadCheck(refreshing = false)
    }

    fun selectScope(scope: RankingScope) {
        if (_state.value.scope == scope) return
        _state.update { it.copy(scope = scope) }
        loadRanking(refreshing = false)
    }

    fun selectComparison(comparison: StatsComparison) {
        if (_state.value.comparison == comparison) return
        _state.update { it.copy(comparison = comparison) }
        if (_state.value.scope == RankingScope.Month) loadRanking(refreshing = false)
    }

    fun stepMonth(delta: Int) {
        val now = _state.value
        val index = now.year * 12 + (now.month - 1) + delta
        val year = index / 12
        val month = index % 12 + 1
        val low = RankingUiState.MIN_YEAR * 12
        val high = now.currentYear * 12 + (now.currentMonth - 1)
        if (index < low || index > high) return
        _state.update { it.copy(year = year, month = month, scope = RankingScope.Month) }
        loadRanking(refreshing = false)
    }

    fun stepYear(delta: Int) {
        val now = _state.value
        val year = now.year + delta
        if (year < RankingUiState.MIN_YEAR || year > now.currentYear) return

        val month = if (year == now.currentYear) minOf(now.month, now.currentMonth) else now.month
        _state.update { it.copy(year = year, month = month) }
        loadRanking(refreshing = false)
    }

    fun refresh() {
        if (!_state.value.paired) return
        when (_state.value.view) {
            RankingView.Ranking -> loadRanking(refreshing = _state.value.ranking is StatsLoad.Ready)
            RankingView.Check -> loadCheck(refreshing = _state.value.check is StatsLoad.Ready)
        }
    }

    private fun periodOf(state: RankingUiState): StatsPeriod = when (state.scope) {
        RankingScope.Month -> if (state.showsCurrent) StatsPeriod.CurrentMonth else StatsPeriod.Month(state.year, state.month)
        RankingScope.Year -> if (state.showsCurrent) StatsPeriod.CurrentYear else StatsPeriod.Year(state.year)
    }

    private fun loadRanking(refreshing: Boolean) {
        val asked = _state.value
        if (!asked.paired) return
        rankingJob?.cancel()
        val period = periodOf(asked)
        val comparison = if (asked.scope == RankingScope.Month) asked.comparison else StatsComparison.PreviousPeriod
        _state.update { it.copy(ranking = if (refreshing) it.ranking else StatsLoad.Loading, refreshing = refreshing, refreshProblem = null) }
        rankingJob = viewModelScope.launch {
            val answer = repository.ranking(cleanTag, period, comparison)
            val shouldExist = asked.markupUnverified || asked.showsCurrent
            when (answer) {
                is StatsResult.Ok -> {
                    _state.update { it.copy(ranking = StatsLoad.Ready(answer.value, answer.fetchedAtMillis, answer.stale), refreshing = false, refreshProblem = null) }
                    if (period == StatsPeriod.CurrentMonth) rememberOwn(answer.value)
                }
                is StatsResult.Err -> {
                    val problem = answer.error.toProblem(shouldExist)
                    _state.update {
                        if (refreshing && it.ranking is StatsLoad.Ready) it.copy(refreshing = false, refreshProblem = problem)
                        else it.copy(ranking = StatsLoad.Failed(problem), refreshing = false)
                    }
                }
            }
        }
    }

    private fun rememberOwn(page: RankingPage) {
        val account = _state.value.account ?: return
        val own = page.rows.firstOrNull { it.user.equals(account, ignoreCase = true) } ?: return
        own.total?.let { figures.remember(cleanTag, page.periodLabel, it) }
    }

    private fun loadCheck(refreshing: Boolean) {
        if (!_state.value.paired || !_state.value.canCheck) return
        checkJob?.cancel()
        _state.update { it.copy(check = if (refreshing) it.check else StatsLoad.Loading, refreshing = refreshing, refreshProblem = null) }
        checkJob = viewModelScope.launch {

            when (val answer = repository.check(cleanTag)) {
                is StatsResult.Ok -> _state.update { it.copy(check = StatsLoad.Ready(answer.value, answer.fetchedAtMillis, answer.stale), refreshing = false, refreshProblem = null) }
                is StatsResult.Err -> {
                    val problem = answer.error.toProblem(shouldExist = true)
                    _state.update {
                        if (refreshing && it.check is StatsLoad.Ready) it.copy(refreshing = false, refreshProblem = problem)
                        else it.copy(check = StatsLoad.Failed(problem), refreshing = false)
                    }
                }
            }
        }
    }
}
