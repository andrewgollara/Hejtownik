package pl.hejtownik.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Poll(
    val uuid: String,
    val title: String = "",
    @Serializable(with = SkippingListSerializer::class) val options: List<PollOption> = emptyList(),
    @Serializable(with = LenientCount::class) @SerialName("num_votes") val numVotes: Int? = null,
    @Serializable(with = LenientCount::class) @SerialName("user_vote") val userVote: Int? = null,
    @SerialName("is_closed") val isClosed: Boolean = false,
) {
    val hasOptions: Boolean get() = options.isNotEmpty()

    val hasVoted: Boolean get() = userVote != null

    val totalVotes: Int get() = numVotes ?: options.sumOf { it.numVotes }

    fun withVote(option: Int): Poll {
        if (hasVoted || options.none { it.num == option }) return this
        return copy(
            options = options.map { if (it.num == option) it.copy(numVotes = it.numVotes + 1) else it },
            numVotes = totalVotes + 1,
            userVote = option,
        )
    }
}

@Serializable
data class PollOption(
    val title: String = "",
    val num: Int,
    @SerialName("num_votes") val numVotes: Int = 0,
)

internal object LenientPoll : OptionalBlock<Poll>(Poll.serializer())
