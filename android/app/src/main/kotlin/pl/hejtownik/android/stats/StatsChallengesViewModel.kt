package pl.hejtownik.android.stats

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.stats.Challenge
import pl.hejtownik.core.stats.ChallengeCatalogue
import pl.hejtownik.core.stats.StatCell
import java.time.LocalDate

@Immutable
data class ChallengeCardUi(val challenge: Challenge, val myMonth: StatCell? = null, val monthLabel: String? = null)

@Immutable
data class ChallengesUiState(
    val paired: Boolean = false,
    val account: String? = null,
    val cards: List<ChallengeCardUi> = emptyList(),
)

class StatsChallengesViewModel(
    paired: StateFlow<Boolean>,
    sessionManager: SessionManager,
    figures: MyMonthFigures,
    private val today: () -> LocalDate = { LocalDate.now() },
) : ViewModel() {

    val state: StateFlow<ChallengesUiState> = combine(paired, sessionManager.state, figures.figures) { isPaired, session, _ ->
        val now = today()
        ChallengesUiState(
            paired = isPaired,
            account = (session as? SessionState.LoggedIn)?.username,
            cards = ChallengeCatalogue.challenges.map { challenge ->
                val figure = if (isPaired) figures.of(challenge.tag, now.year, now.monthValue) else null
                ChallengeCardUi(challenge, figure, if (figure != null) "%04d-%02d".format(now.year, now.monthValue) else null)
            },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ChallengesUiState(cards = ChallengeCatalogue.challenges.map { ChallengeCardUi(it) }))
}
