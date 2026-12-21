package pl.hejtownik.android.tinder

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.feed.ContentPreferencesSource
import pl.hejtownik.android.useractions.BlockedUsersStore
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.link.isHejtoHttpsUrl
import pl.hejtownik.core.repo.ContentFlags
import pl.hejtownik.core.repo.LatestPost
import pl.hejtownik.core.repo.OpenParams
import pl.hejtownik.core.repo.SessionOutcome
import pl.hejtownik.core.repo.SessionState as WordsState
import pl.hejtownik.core.repo.SessionStep
import pl.hejtownik.core.repo.StopReason
import pl.hejtownik.core.repo.WordMatchLimits
import pl.hejtownik.core.repo.WordMatchRepository
import pl.hejtownik.core.repo.WordMatchSession
import pl.hejtownik.core.words.DisplayText

class TinderViewModel(
    private val session: WordMatchSession,
    private val repository: WordMatchRepository,
    private val sessionManager: SessionManager,
    private val viewer: ViewerStore,
    private val blocked: BlockedUsersStore,
    private val store: TinderStore,
    private val enabled: StateFlow<Boolean>,
    private val contentPreferences: ContentPreferencesSource = ContentPreferencesSource.None,
    private val now: () -> Long = { System.currentTimeMillis() },
) : ViewModel() {

    private var account: String? = (sessionManager.state.value as? SessionState.LoggedIn)?.username

    private val _state = MutableStateFlow(TinderUiState(load = if (account == null) TinderLoad.NotSignedIn else TinderLoad.Building(SessionStep.ReadingOwn, 0)))
    val state: StateFlow<TinderUiState> = _state.asStateFlow()

    private var openJob: Job? = null
    private var extendJob: Job? = null
    private var opened = false
    private var stalled = false

    private var front: String? = null

    init {
        viewModelScope.launch { store.state.collect { publish() } }
        viewModelScope.launch { blocked.names.collect { onBlocked(it) } }
        viewModelScope.launch {
            enabled.collect { on ->
                if (!on) reset(if (account == null) TinderLoad.NotSignedIn else TinderLoad.Building(SessionStep.ReadingOwn, 0))
            }
        }
        viewModelScope.launch {
            sessionManager.state.map { (it as? SessionState.LoggedIn)?.username }.distinctUntilChanged().drop(1).collect { user ->
                if (!user.equals(account, ignoreCase = true)) {
                    account = user
                    reset(if (user == null) TinderLoad.NotSignedIn else TinderLoad.Building(SessionStep.ReadingOwn, 0))
                }
            }
        }
    }

    fun start() {
        if (account == null || !enabled.value) return
        if (!opened && openJob?.isActive != true) open() else publish()
    }

    fun stop() {
        openJob?.cancel()
        extendJob?.cancel()
        _state.update { it.copy(reading = false) }
    }

    fun retry() {
        if (account == null || !enabled.value) return
        opened = false
        open()
    }

    private fun open() {
        openJob?.cancel()
        extendJob?.cancel()
        stalled = false
        _state.update { it.copy(load = TinderLoad.Building(SessionStep.ReadingOwn, 0), reading = true, notice = null) }
        val asked = account
        openJob = viewModelScope.launch {
            try {
                store.commit { it.withoutExpiredMatches(now()) }
                val params = OpenParams(
                    viewer = viewerName(),
                    excludedStems = store.state.value.excludedWords.toSet(),
                    blocked = blocked.names.value,
                    flags = flags(),
                )
                val outcome = session.open(params) { step, people -> _state.update { it.copy(load = TinderLoad.Building(step, people)) } }
                if (!asked.equals(account, ignoreCase = true)) return@launch
                opened = true
                apply(outcome)
            } catch (e: CancellationException) {
                _state.update { it.copy(reading = false) }
                throw e
            }
        }
    }

    private suspend fun flags(): ContentFlags {
        val prefs = contentPreferences.preferences.first { it.settled }
        return ContentFlags(prefs.showNsfw, prefs.showControversial, prefs.showWarContent)
    }

    private suspend fun viewerName(): String =
        viewer.username.value ?: withTimeoutOrNull(NAME_WAIT_MILLIS) { viewer.username.filterNotNull().first() } ?: account.orEmpty()

    private suspend fun apply(outcome: SessionOutcome) {
        val deck = deckNow()
        val problem = when {
            outcome.state == WordsState.RanksNotRecognised -> TinderProblem.RanksNotRecognised
            deck.isEmpty() && outcome.error is ApiError.Network -> TinderProblem.Offline
            deck.isEmpty() && outcome.state == WordsState.NoViewer -> TinderProblem.Server
            deck.isEmpty() && outcome.error != null -> TinderProblem.Server
            else -> null
        }
        val cooldown = repository.cooldownUntilMillis()

        val why = if (outcome.stop?.reason == StopReason.Cooldown) outcome.stop?.startedBy else null
        val reason = when (val r = outcome.stop?.reason) {
            StopReason.Cooldown, null -> why ?: if (cooldown != null) repository.cooldownReason() else null
            else -> r
        }
        val refusal = repository.cooldownCause()
        val notice = when {
            reason == StopReason.DailyCap -> TinderNotice(TinderNoticeKind.DailyCap, outcome.stop?.untilMillis)
            reason == StopReason.Refused -> TinderNotice(TinderNoticeKind.Refused, outcome.stop?.untilMillis ?: cooldown, refusal)
            reason == StopReason.RefusedSeveral -> TinderNotice(TinderNoticeKind.RefusedSeveral, outcome.stop?.untilMillis ?: cooldown, refusal)
            reason == StopReason.RateLimited -> TinderNotice(TinderNoticeKind.RateLimited, outcome.stop?.untilMillis ?: cooldown, refusal)
            reason == StopReason.Rejected -> TinderNotice(TinderNoticeKind.Rejected, refusal = refusal)
            outcome.stop?.reason == StopReason.Cooldown || cooldown != null -> TinderNotice(TinderNoticeKind.Cooldown, cooldown ?: outcome.stop?.untilMillis)
            outcome.error is ApiError.Network -> TinderNotice(TinderNoticeKind.Offline)
            outcome.state == WordsState.NoWords -> TinderNotice(TinderNoticeKind.NoWords)
            session.coldStart -> TinderNotice(TinderNoticeKind.ColdStart)
            else -> null
        }
        _state.update { it.copy(load = if (problem != null) TinderLoad.Failed(problem) else TinderLoad.Ready, notice = notice, reading = false) }
        publish()
    }

    private fun lookAhead() {
        val s = _state.value
        if (s.load != TinderLoad.Ready || s.reading || stalled || session.poolExhausted || !opened) return
        if (s.deck.size > WordMatchLimits.LOOKAHEAD_MARGIN) return
        extendJob?.cancel()
        extendJob = viewModelScope.launch {
            _state.update { it.copy(reading = true) }
            val before = session.readCount
            try {
                val outcome = session.refineMore(WordMatchLimits.LOOKAHEAD)
                if (session.readCount == before) stalled = true
                apply(outcome)
            } catch (e: CancellationException) {
                _state.update { it.copy(reading = false) }
                throw e
            }
        }
    }

    fun searchFurther() {
        if (_state.value.reading || account == null || !enabled.value) return
        extendJob?.cancel()
        stalled = false
        extendJob = viewModelScope.launch {
            _state.update { it.copy(reading = true) }
            try {
                apply(session.searchFurther { step, people -> _state.update { it.copy(load = if (it.load is TinderLoad.Building) TinderLoad.Building(step, people) else it.load) } })
            } catch (e: CancellationException) {
                _state.update { it.copy(reading = false) }
                throw e
            }
        }
    }

    fun match() {
        val card = _state.value.current ?: return
        front = null
        val record = MatchRecord(card.username, card.avatarUrl, card.rank, card.chips, now())
        store.update { it.forAccount(account).withSwipe(card.username, SwipeDecision.Match).withMatch(record) }
        publish()
        openSheet(record)
    }

    fun pass() {
        val card = _state.value.current ?: return
        front = null
        store.update { it.forAccount(account).withSwipe(card.username, SwipeDecision.Pass) }
        publish()
    }

    fun undo() {
        val last = undoable() ?: return
        store.update { it.withoutLastSwipe() }
        front = last.username
        publish()
        _state.update { it.copy(sheet = null) }
    }

    fun dismissSheet() = _state.update { it.copy(sheet = null) }

    fun openMatch(username: String) {
        store.state.value.matches.firstOrNull { it.username.equals(username, ignoreCase = true) }?.let(::openSheet)
    }

    fun retryPosts() {
        val open = _state.value.sheet ?: return
        store.state.value.matches.firstOrNull { it.username == open.match.username }?.let(::openSheet)
    }

    fun showRejectedAgain() {
        store.update { it.withoutPasses() }
        stalled = false
        publish()
    }

    fun forgetMatch(username: String) {
        store.update { it.withoutSwipe(username) }
        publish()
    }

    fun forgetEverything() {
        front = null
        store.update { it.copy(swipes = emptyList(), matches = emptyList()) }
        publish()
        _state.update { it.copy(sheet = null) }
    }

    private fun openSheet(record: MatchRecord) {
        val match = TinderMatch(record.username, record.avatarUrl, record.rank, record.chips)
        val held = session.latest(record.username).map(::postOf)
        _state.update { it.copy(sheet = TinderMatchSheet(match, if (held.isNotEmpty()) TinderPosts.Loaded(held) else TinderPosts.Loading)) }
        if (held.isNotEmpty()) return
        viewModelScope.launch {
            val read = repository.latestPosts(record.username, flags())
            val posts = when {
                read.error != null || read.stop != null -> TinderPosts.Offline
                read.value.isEmpty() -> TinderPosts.Empty
                else -> TinderPosts.Loaded(read.value.map(::postOf))
            }
            _state.update { s -> if (s.sheet?.match?.username == record.username) s.copy(sheet = s.sheet.copy(posts = posts)) else s }
        }
    }

    private fun postOf(post: LatestPost) =
        TinderPost(post.slug, DisplayText.sanitize(post.title, DisplayText.TITLE_MAX), post.createdAtMillis, post.tags.map { DisplayText.sanitize(it, DisplayText.CHIP_MAX) }.filter { it.isNotEmpty() })

    private fun onBlocked(names: Set<String>) {
        val kept = store.state.value
        val gone = names.filter { n -> session.info(n) != null || kept.isDecided(n) || kept.matches.any { it.username.equals(n, ignoreCase = true) } }
        if (gone.isEmpty()) return
        viewModelScope.launch {
            gone.forEach { session.forget(it) }
            store.update { s -> gone.fold(s) { acc, n -> acc.withoutPerson(n) } }
            _state.update { s -> if (s.sheet != null && gone.any { it.equals(s.sheet.match.username, ignoreCase = true) }) s.copy(sheet = null) else s }
            publish()
        }
    }

    private fun reset(load: TinderLoad) {
        openJob?.cancel()
        extendJob?.cancel()
        opened = false
        stalled = false
        front = null
        _state.value = TinderUiState(load = load)
    }

    private fun undoable(): Swipe? = store.state.value.lastSwipe?.takeIf { last -> session.info(last.username) != null }

    private fun deckNow(): List<TinderCard> {
        if (!enabled.value) return emptyList()
        val served = store.state.value.swipes.map { it.username }
        return session.deck(served, front).mapNotNull { match ->
            if (blocked.isBlocked(match.id)) return@mapNotNull null
            val info = session.info(match.id) ?: return@mapNotNull null
            TinderCard(
                username = info.username,
                rank = DisplayText.sanitize(info.rank, DisplayText.RANK_MAX).takeIf { it.isNotEmpty() },
                avatarUrl = info.avatarUrl?.takeIf { isHejtoHttpsUrl(it) },
                level = match.level,
                chips = match.chips,
            )
        }
    }

    private fun publish() {
        val kept = store.state.value
        val ready = _state.value.load == TinderLoad.Ready
        val deck = if (ready) deckNow() else emptyList()
        val matches = kept.matches.asReversed().map { TinderMatch(it.username, it.avatarUrl, it.rank, it.chips) }
        _state.update {
            it.copy(
                deck = deck,
                matches = matches,
                canUndo = ready && undoable() != null,
                hasPasses = kept.passes.isNotEmpty(),
                canSearchFurther = ready && deck.isEmpty() && !it.reading,
            )
        }
        if (ready) lookAhead()
    }

    private companion object {
        const val NAME_WAIT_MILLIS = 10_000L
    }
}
