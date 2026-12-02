package pl.hejtownik.android.feed

import pl.hejtownik.core.repo.FeedSort
import pl.hejtownik.core.repo.Period

enum class FeedView(
    val sort: FeedSort,
    val periods: List<Period> = emptyList(),
    val needsLogin: Boolean = false,
) {
    Homepage(FeedSort.Newest),
    Hot(FeedSort.Hot, listOf(Period.Hours3, Period.Hours6, Period.Hours12, Period.Hours24)),
    Top(FeedSort.MostLiked, listOf(Period.Hours24, Period.Week, Period.Month)),
    Commented(FeedSort.MostCommented, listOf(Period.Hours24, Period.Week, Period.Month, Period.All)),
    New(FeedSort.Newest),
    Followed(FeedSort.Newest, needsLogin = true),
    Saved(FeedSort.Newest, needsLogin = true),
    Random(FeedSort.Random),
    ;

    val ranked: Boolean get() = this == Hot || this == Top

    fun periodFor(chosen: Period): Period? = when {
        periods.isEmpty() -> null
        chosen in periods -> chosen
        else -> DefaultPeriod
    }

    companion object {

        val Default: FeedView = Homepage

        val DefaultPeriod: Period = Period.Hours24

        fun fromSavedName(saved: Any?): FeedView? = (saved as? String)?.let { name -> entries.firstOrNull { it.name == name } }
    }
}
