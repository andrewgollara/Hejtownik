package pl.hejtownik.android.tinder

import androidx.compose.runtime.Immutable
import pl.hejtownik.android.feed.FeedError

@Immutable
data class TinderCard(
    val username: String,
    val name: String,
    val rank: String?,
    val avatarUrl: String?,
    val snippet: String,
) {
    override fun toString(): String = "TinderCard"
}

@Immutable
data class TinderMatch(val username: String, val avatarUrl: String?) {
    override fun toString(): String = "TinderMatch"
}

sealed interface TinderLoad {
    data object Loading : TinderLoad

    data object NotSignedIn : TinderLoad

    data object NeedsMessages : TinderLoad

    data class Failed(val error: FeedError) : TinderLoad

    data object Ready : TinderLoad
}

@Immutable
data class TinderUiState(
    val load: TinderLoad = TinderLoad.Loading,
    val deck: List<TinderCard> = emptyList(),
    val matches: List<TinderMatch> = emptyList(),
    val canUndo: Boolean = false,
    val hasPasses: Boolean = false,
    val justMatched: TinderCard? = null,
) {
    val current: TinderCard? get() = deck.firstOrNull()
    val endOfDeck: Boolean get() = load == TinderLoad.Ready && deck.isEmpty()

    override fun toString(): String = "TinderUiState(load=${load::class.simpleName}, deck=${deck.size}, matches=${matches.size})"
}
