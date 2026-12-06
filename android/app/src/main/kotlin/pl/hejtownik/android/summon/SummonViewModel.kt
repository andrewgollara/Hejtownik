package pl.hejtownik.android.summon

import androidx.compose.runtime.Immutable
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
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.repo.DEFAULT_MENTION_LIMIT
import pl.hejtownik.core.repo.EngagedGroup
import pl.hejtownik.core.repo.EngagedPartial
import pl.hejtownik.core.repo.EngagedPeopleRepository
import pl.hejtownik.core.repo.mentionStrings

data class SummonRequest(val slug: String, val authorName: String, val viewerName: String?)

enum class SummonPhase { Choosing, Running, Done, Failed }

@Immutable
data class SummonUiState(
    val phase: SummonPhase = SummonPhase.Choosing,
    val groups: Set<EngagedGroup> = EngagedGroup.entries.toSet(),
    val requests: Int = 0,
    val count: Int = 0,
    val strings: List<String> = emptyList(),
    val partial: EngagedPartial? = null,
    val error: FeedError? = null,
)

class SummonViewModel(
    private val request: SummonRequest,
    private val engaged: EngagedPeopleRepository,
    private val mentionLimit: Int = DEFAULT_MENTION_LIMIT,
) : ViewModel() {

    private val _state = MutableStateFlow(SummonUiState())
    val state: StateFlow<SummonUiState> = _state.asStateFlow()
    private var job: Job? = null

    fun toggle(group: EngagedGroup) {
        _state.update { if (it.phase == SummonPhase.Running) it else it.copy(groups = if (group in it.groups) it.groups - group else it.groups + group) }
    }

    fun start() {
        val groups = _state.value.groups
        if (groups.isEmpty() || job?.isActive == true) return
        _state.update { it.copy(phase = SummonPhase.Running, requests = 0, error = null, partial = null, strings = emptyList(), count = 0) }
        job = viewModelScope.launch {
            val result = engaged.collect(
                slug = request.slug,
                exclude = listOfNotNull(request.authorName, request.viewerName),
                groups = groups,
                onProgress = { n -> _state.update { it.copy(requests = n) } },
            )
            when (result) {
                is ApiResult.Ok -> _state.update {
                    it.copy(
                        phase = SummonPhase.Done,
                        count = result.value.names.size,
                        strings = mentionStrings(result.value.names, mentionLimit),
                        partial = result.value.partial,
                    )
                }
                is ApiResult.Err -> _state.update { it.copy(phase = SummonPhase.Failed, error = result.error.toFeedError()) }
            }
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
        _state.update { it.copy(phase = SummonPhase.Choosing, requests = 0, count = 0, strings = emptyList(), partial = null, error = null) }
    }

    fun back() = cancel()
}
