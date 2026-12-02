package pl.hejtownik.android.feed

import pl.hejtownik.android.community.CommunityPick

fun activeFilterCount(tags: List<String>, type: FeedTypeFilter, community: CommunityPick? = null): Int =
    tags.size + (if (type == FeedTypeFilter.All) 0 else 1) + (if (community == null) 0 else 1)

val feedViewMenuGroups: List<List<FeedView>> = FeedView.entries.partition { !it.needsLogin }.toList()
