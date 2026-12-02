package pl.hejtownik.android.standing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.feed.toFeedError
import pl.hejtownik.android.profile.cleanedOrNull
import pl.hejtownik.android.profile.clipText
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.model.UserWarning
import pl.hejtownik.core.repo.UserRepository
import java.time.ZoneId

data class WarningUi(val author: String?, val day: String?, val reason: String?) {

    override fun toString(): String = "WarningUi(author=$author, day=$day)"
}

sealed interface WarningSheetState {
    data object Hidden : WarningSheetState
    data object Loading : WarningSheetState
    data class Loaded(val warning: WarningUi) : WarningSheetState
    data class Failed(val kind: FeedError) : WarningSheetState
}

internal fun UserWarning.toUi(zone: ZoneId): WarningUi = WarningUi(
    author = author?.username.cleanedOrNull(),
    day = createdAt?.let { formatDay(it, zone) },
    reason = reason.cleanedOrNull()?.let { clipText(it, RECORD_TEXT_MAX_CHARS) },
)

class WarningSheetViewModel(
    private val users: UserRepository,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
) : ViewModel() {
    private val _state = MutableStateFlow<WarningSheetState>(WarningSheetState.Hidden)
    val state: StateFlow<WarningSheetState> = _state.asStateFlow()
    private var job: Job? = null

    fun open(uuid: String) {
        job?.cancel()
        _state.value = WarningSheetState.Loading
        job = viewModelScope.launch {
            _state.value = when (val result = users.warning(uuid)) {
                is ApiResult.Ok -> WarningSheetState.Loaded(result.value.toUi(zone()))
                is ApiResult.Err -> WarningSheetState.Failed(result.error.toFeedError())
            }
        }
    }

    fun retry(uuid: String) = open(uuid)

    fun dismiss() {
        job?.cancel()
        _state.value = WarningSheetState.Hidden
    }
}
