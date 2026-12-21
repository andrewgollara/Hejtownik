package pl.hejtownik.android.tinder

import androidx.compose.runtime.Immutable
import pl.hejtownik.core.repo.RefusalCause
import pl.hejtownik.core.repo.SessionStep
import pl.hejtownik.core.words.MatchLevel

@Immutable
data class TinderCard(
    val username: String,
    val rank: String?,
    val avatarUrl: String?,
    val level: MatchLevel?,
    val chips: List<String>,
) {
    override fun toString(): String = "TinderCard"
}

@Immutable
data class TinderMatch(
    val username: String,
    val avatarUrl: String?,
    val rank: String?,
    val chips: List<String>,
) {
    override fun toString(): String = "TinderMatch"
}

@Immutable
data class TinderPost(val slug: String, val title: String, val dateMillis: Long, val tags: List<String>) {
    override fun toString(): String = "TinderPost"
}

sealed interface TinderPosts {
    data object Loading : TinderPosts
    data class Loaded(val posts: List<TinderPost>) : TinderPosts
    data object Empty : TinderPosts
    data object Offline : TinderPosts
}

@Immutable
data class TinderMatchSheet(val match: TinderMatch, val posts: TinderPosts) {
    override fun toString(): String = "TinderMatchSheet"
}

enum class TinderProblem { Offline, Server, RanksNotRecognised }

sealed interface TinderLoad {
    data class Building(val step: SessionStep, val people: Int) : TinderLoad

    data object NotSignedIn : TinderLoad

    data class Failed(val problem: TinderProblem) : TinderLoad

    data object Ready : TinderLoad
}

enum class TinderNoticeKind { ColdStart, NoWords, Offline, RateLimited, Cooldown, DailyCap, Refused, RefusedSeveral, Rejected }

data class TinderNotice(val kind: TinderNoticeKind, val untilMillis: Long? = null, val refusal: RefusalCause? = null)

@Immutable
data class TinderUiState(
    val load: TinderLoad = TinderLoad.Building(SessionStep.ReadingOwn, 0),
    val deck: List<TinderCard> = emptyList(),
    val matches: List<TinderMatch> = emptyList(),
    val canUndo: Boolean = false,
    val hasPasses: Boolean = false,
    val notice: TinderNotice? = null,
    val canSearchFurther: Boolean = false,
    val reading: Boolean = false,
    val sheet: TinderMatchSheet? = null,
) {
    val current: TinderCard? get() = deck.firstOrNull()
    val endOfDeck: Boolean get() = load == TinderLoad.Ready && deck.isEmpty()

    override fun toString(): String = "TinderUiState(load=${load::class.simpleName}, deck=${deck.size}, matches=${matches.size})"
}
