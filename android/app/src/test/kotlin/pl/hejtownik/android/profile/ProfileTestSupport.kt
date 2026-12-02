package pl.hejtownik.android.profile

import kotlinx.coroutines.CompletableDeferred
import pl.hejtownik.android.feed.avatarImage
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.model.Account
import pl.hejtownik.core.model.Achievement
import pl.hejtownik.core.model.ImageRef
import pl.hejtownik.core.model.UserAchievement
import pl.hejtownik.core.model.UserProfile
import pl.hejtownik.core.model.UserStats
import pl.hejtownik.core.repo.UserRepository
import kotlin.time.Instant

internal fun testUserProfile(
    username: String = "kasia",
    description: String? = "Lubię koty.",
    city: String? = "Gdańsk",
    rank: String? = "Lider",
    rankColor: String? = "#B266FF",
    verified: Boolean = false,
    sponsor: Boolean = false,
    exSponsor: Boolean = false,
    lastDayStats: UserStats? = null,
    lastWeekStats: UserStats? = null,
    lastMonthStats: UserStats? = null,
    numPosts: Int = 31,
    numComments: Int = 73,
    isFollowed: Boolean = false,
    isBlocked: Boolean = false,
    note: String? = null,
    createdAt: Instant? = Instant.parse("2024-10-04T10:00:00+02:00"),
    background: ImageRef? = null,
    userbar: ImageRef? = null,
    achievements: List<UserAchievement> = emptyList(),
): UserProfile = UserProfile(
    username = username,
    description = description,
    city = city,
    avatar = avatarImage(id = username),
    background = background,
    userbar = userbar,
    achievements = achievements,
    rank = rank,
    rankColor = rankColor,
    verified = verified,
    sponsor = sponsor,
    exSponsor = exSponsor,
    lastDayStats = lastDayStats,
    lastWeekStats = lastWeekStats,
    lastMonthStats = lastMonthStats,
    numPosts = numPosts,
    numComments = numComments,
    isFollowed = isFollowed,
    isBlocked = isBlocked,
    userNote = note?.let { pl.hejtownik.core.model.UserNote(content = it) },
    createdAt = createdAt,
)

internal fun testImage(kind: String, id: String = "x", host: String = "cdn.hejto.pl", scheme: String = "https") = ImageRef(
    urls = mapOf(
        "400x300" to "$scheme://$host/uploads/$kind/400x300/$id.jpg",
        "1200x900" to "$scheme://$host/uploads/$kind/1200x900/$id.jpg",
    ),
)

internal fun testAchievement(
    slug: String = "zagajacz",
    name: String = "Zagajacz",
    description: String? = "Dodaj 50 komentarzy",
    icon: ImageRef? = ImageRef(
        urls = mapOf(
            "50x50" to "https://cdn.hejto.pl/uploads/icons/50x50/$slug.png",
            "250x250" to "https://cdn.hejto.pl/uploads/icons/250x250/$slug.png",
        ),
    ),
    earnedAt: Instant? = Instant.parse("2025-11-13T22:09:57Z"),
) = UserAchievement(Achievement(slug = slug, name = name, description = description, icon = icon), earnedAt)

internal fun testStats(posts: Int = 1, comments: Int = 2, postLikes: Int = 3, commentLikes: Int = 4) = UserStats(
    numPosts = posts,
    numComments = comments,
    numPostsLikesReceived = postLikes,
    numCommentsLikesReceived = commentLikes,
)

internal class FakeUserRepository : UserRepository {
    val profiles = mutableMapOf<String, ApiResult<UserProfile>>()
    var account: ApiResult<Account> = ApiResult.Err(ApiError.Unauthorized)
    var gate: CompletableDeferred<Unit>? = null

    val calls = mutableListOf<String>()
    var writeResult: ApiResult<Unit> = ApiResult.Ok(Unit)

    override suspend fun user(username: String): ApiResult<UserProfile> {
        calls += "user:$username"
        val answer = profiles[username] ?: ApiResult.Err(ApiError.NotFound)
        gate?.await()
        return answer
    }

    var meGate: CompletableDeferred<Unit>? = null

    override suspend fun me(): ApiResult<Account> {
        calls += "me"
        val answer = account
        meGate?.await()
        return answer
    }

    override suspend fun stats(username: String): ApiResult<List<UserStats>> = error("the profile reads the stats embedded in the profile")

    override suspend fun users(sort: pl.hejtownik.core.repo.UserSort, ascending: Boolean, query: String?, page: Int, pageSize: Int): pl.hejtownik.core.api.ApiResult<pl.hejtownik.core.api.Page<pl.hejtownik.core.model.UserProfile>> =
        pl.hejtownik.core.api.ApiResult.Err(pl.hejtownik.core.api.ApiError.NotFound)

    override suspend fun search(query: String, page: Int, pageSize: Int): ApiResult<pl.hejtownik.core.api.Page<UserProfile>> = error("the profile does not search")

    var noteResult: ApiResult<Unit> = ApiResult.Ok(Unit)
    val savedNotes = mutableListOf<String>()
    var noteGate: CompletableDeferred<Unit>? = null

    override suspend fun saveNote(username: String, content: String, hasNote: Boolean): ApiResult<Unit> {
        calls += "note:$username:$hasNote"
        savedNotes += content
        noteGate?.await()
        return noteResult
    }

    override suspend fun deleteNote(username: String): ApiResult<Unit> {
        calls += "deleteNote:$username"
        noteGate?.await()
        return noteResult
    }

    val blockedPages = mutableMapOf<Int, ApiResult<pl.hejtownik.core.api.Page<pl.hejtownik.core.model.BlockEntry>>>()

    override suspend fun blockedUsers(username: String, page: Int, pageSize: Int): ApiResult<pl.hejtownik.core.api.Page<pl.hejtownik.core.model.BlockEntry>> {
        calls += "blocked:$username:$page"
        return blockedPages[page] ?: ApiResult.Err(ApiError.NotFound)
    }

    val warningPages = mutableMapOf<Int, ApiResult<pl.hejtownik.core.api.Page<pl.hejtownik.core.model.UserWarning>>>()
    val warningByUuid = mutableMapOf<String, ApiResult<pl.hejtownik.core.model.UserWarning>>()
    val banPages = mutableMapOf<Int, ApiResult<pl.hejtownik.core.api.Page<pl.hejtownik.core.model.UserBan>>>()
    var warningGate: CompletableDeferred<Unit>? = null

    override suspend fun warnings(page: Int, pageSize: Int): ApiResult<pl.hejtownik.core.api.Page<pl.hejtownik.core.model.UserWarning>> {
        calls += "warnings:$page"
        return warningPages[page] ?: ApiResult.Err(ApiError.NotFound)
    }

    override suspend fun warning(uuid: String): ApiResult<pl.hejtownik.core.model.UserWarning> {
        calls += "warning:$uuid"
        warningGate?.await()
        return warningByUuid[uuid] ?: ApiResult.Err(ApiError.NotFound)
    }

    override suspend fun bans(username: String, page: Int, pageSize: Int): ApiResult<pl.hejtownik.core.api.Page<pl.hejtownik.core.model.UserBan>> {
        calls += "bans:$username:$page"
        return banPages[page] ?: ApiResult.Err(ApiError.NotFound)
    }

    override suspend fun follow(username: String) = write("follow:$username")
    override suspend fun unfollow(username: String) = write("unfollow:$username")
    override suspend fun block(username: String) = write("block:$username")
    override suspend fun unblock(username: String) = write("unblock:$username")

    private fun write(call: String): ApiResult<Unit> {
        calls += call
        return writeResult
    }
}
