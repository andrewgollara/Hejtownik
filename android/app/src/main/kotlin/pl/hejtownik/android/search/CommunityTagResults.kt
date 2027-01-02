package pl.hejtownik.android.search

import androidx.compose.runtime.Immutable
import pl.hejtownik.android.profile.AVATAR_MIN_WIDTH
import pl.hejtownik.android.profile.hejtoImageOrNull
import pl.hejtownik.core.model.Community
import pl.hejtownik.core.model.Tag

@Immutable
data class CommunityResultUi(
    val slug: String,
    val name: String,
    val avatarUrl: String?,
    val members: Int,
    val category: String?,
)

@Immutable
data class TagResultUi(
    val name: String,
    val posts: Int,
)

fun Community.toSearchResult(): CommunityResultUi = CommunityResultUi(
    slug = slug,
    name = name.ifBlank { slug },
    avatarUrl = avatar?.bestFor(AVATAR_MIN_WIDTH)?.hejtoImageOrNull(),
    members = numMembers.coerceAtLeast(0),
    category = category?.name?.trim()?.takeIf { it.isNotEmpty() },
)

fun Tag.toSearchResult(): TagResultUi = TagResultUi(name = name.trimStart('#'), posts = numPosts.coerceAtLeast(0))
