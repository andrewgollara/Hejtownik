package pl.hejtownik.android.interact

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.repo.PostRepository

class PostInteractions(
    private val posts: PostRepository,
    private val sessionManager: SessionManager,
    val store: PostStateStore,
    private val messages: SnackbarController,
    scope: CoroutineScope,
) {
    private fun isLoggedIn(): Boolean = sessionManager.state.value is SessionState.LoggedIn

    private fun memberOrLogin(onRequireLogin: () -> Unit): Boolean {
        if (isLoggedIn()) return true
        onRequireLogin()
        return false
    }

    private val runner = InteractionRunner(
        isLoggedIn = ::isLoggedIn,
        scope = scope,
        messages = messages,
    )

    private val _commentPosted = MutableSharedFlow<String>(extraBufferCapacity = 8)

    val commentPosted: SharedFlow<String> = _commentPosted.asSharedFlow()

    private val _postPublished = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    val postPublished: SharedFlow<Unit> = _postPublished.asSharedFlow()

    private val _ownContentChanged = MutableSharedFlow<OwnContentEvent>(extraBufferCapacity = 8)

    val ownContentChanged: SharedFlow<OwnContentEvent> = _ownContentChanged.asSharedFlow()

    init {

        var shownForLoggedIn = sessionManager.state.value is SessionState.LoggedIn
        scope.launch {
            sessionManager.state.map { it is SessionState.LoggedIn }.distinctUntilChanged().collect { loggedIn ->
                if (loggedIn != shownForLoggedIn) {
                    shownForLoggedIn = loggedIn
                    store.clear()
                }
            }
        }
    }

    fun toggleLike(slug: String, wantsLiked: Boolean, onRequireLogin: () -> Unit) {
        if (!memberOrLogin(onRequireLogin)) return
        val flags = store.get(slug) ?: return
        if (!flags.likesEnabled) return
        var countBefore = flags.likeCount
        runner.run(
            Toggle(
                key = "like:$slug",
                what = if (wantsLiked) WriteKind.Like else WriteKind.Unlike,
                target = slug,
                wantsOn = wantsLiked,
                onRequireLogin = onRequireLogin,
                applyOptimistic = {
                    store.beginWrite(slug)
                    store.update(slug) {
                        if (it.liked == wantsLiked) {
                            it
                        } else {
                            countBefore = it.likeCount
                            it.copy(liked = wantsLiked, likeCount = (it.likeCount + if (wantsLiked) 1 else -1).coerceAtLeast(0))
                        }
                    }.also { changed -> if (!changed) store.endWrite(slug) }
                },

                rollback = { store.update(slug) { if (it.liked == wantsLiked) it.copy(liked = !wantsLiked, likeCount = countBefore) else it } },
                write = { if (wantsLiked) posts.like(slug) else posts.unlike(slug) },
                onFinished = { store.endWrite(slug) },
            ),
        )
    }

    fun toggleFavorite(slug: String, wantsFavorited: Boolean, onRequireLogin: () -> Unit) =
        favorite(slug, wantsFavorited, onRequireLogin, announce = true)

    private fun favorite(slug: String, wantsFavorited: Boolean, onRequireLogin: () -> Unit, announce: Boolean) {
        if (!memberOrLogin(onRequireLogin)) return
        val flags = store.get(slug) ?: return
        if (!flags.favoritesEnabled) return
        runner.run(
            switchOf(
                key = "favorite:$slug",
                slug = slug,
                wantsOn = wantsFavorited,
                what = if (wantsFavorited) WriteKind.Favorite else WriteKind.Unfavorite,
                get = { it.favorited },
                set = { flags, on -> flags.copy(favorited = on) },
                send = { if (wantsFavorited) posts.favorite(slug) else posts.unfavorite(slug) },
                onRequireLogin = onRequireLogin,
                announced = if (announce) {
                    {
                        messages.show(
                            SnackbarMessage(
                                SnackbarText.FavoriteChanged(added = wantsFavorited, slug = slug),
                                SnackbarAction(SnackbarActionLabel.Undo) { favorite(slug, !wantsFavorited, onRequireLogin, announce = false) },
                            ),
                        )
                    }
                } else {
                    null
                },
            ),
        )
    }

    fun toggleFollow(slug: String, wantsFollowed: Boolean, onRequireLogin: () -> Unit) =
        follow(slug, wantsFollowed, onRequireLogin, announce = true)

    private fun follow(slug: String, wantsFollowed: Boolean, onRequireLogin: () -> Unit, announce: Boolean) {
        if (!memberOrLogin(onRequireLogin)) return
        if (store.get(slug) == null) return
        runner.run(
            switchOf(
                key = "follow:$slug",
                slug = slug,
                wantsOn = wantsFollowed,
                what = if (wantsFollowed) WriteKind.Follow else WriteKind.Unfollow,
                get = { it.followed },
                set = { flags, on -> flags.copy(followed = on) },
                send = { if (wantsFollowed) posts.follow(slug) else posts.unfollow(slug) },
                onRequireLogin = onRequireLogin,
                announced = if (announce) {
                    {
                        messages.show(
                            SnackbarMessage(
                                SnackbarText.FollowChanged(added = wantsFollowed, slug = slug),
                                SnackbarAction(SnackbarActionLabel.Undo) { follow(slug, !wantsFollowed, onRequireLogin, announce = false) },
                            ),
                        )
                    }
                } else {
                    null
                },
            ),
        )
    }

    private fun switchOf(
        key: String,
        slug: String,
        wantsOn: Boolean,
        what: WriteKind,
        get: (PostFlags) -> Boolean,
        set: (PostFlags, Boolean) -> PostFlags,
        send: suspend () -> ApiResult<Unit>,
        onRequireLogin: () -> Unit,
        announced: (() -> Unit)?,
    ): Toggle = Toggle(
        key = key,
        what = what,
        target = slug,
        wantsOn = wantsOn,
        onRequireLogin = onRequireLogin,
        applyOptimistic = {
            store.beginWrite(slug)
            store.update(slug) { if (get(it) == wantsOn) it else set(it, wantsOn) }.also { changed -> if (!changed) store.endWrite(slug) }
        },

        rollback = { store.update(slug) { if (get(it) == wantsOn) set(it, !wantsOn) else it } },
        write = send,
        onDone = { announced?.invoke() },
        onFinished = { store.endWrite(slug) },
    )

    fun toggleCommentLike(
        slug: String,
        commentId: String,
        wantsLiked: Boolean,
        apply: () -> Boolean,
        rollback: () -> Unit,
        onRequireLogin: () -> Unit,
    ) {
        runner.run(
            Toggle(
                key = "comment-like:$slug:$commentId",
                what = if (wantsLiked) WriteKind.CommentLike else WriteKind.CommentUnlike,
                target = commentId,
                wantsOn = wantsLiked,
                onRequireLogin = onRequireLogin,
                applyOptimistic = apply,
                rollback = rollback,
                write = { if (wantsLiked) posts.likeComment(slug, commentId) else posts.unlikeComment(slug, commentId) },
            ),
        )
    }

    fun announce(message: SnackbarMessage) {
        messages.show(message)
    }

    fun onCommentPosted(slug: String) {
        store.update(slug) { it.copy(commentCount = it.commentCount + 1) }
        _commentPosted.tryEmit(slug)
    }

    fun onOwnContentChanged(slug: String, change: OwnChange) {
        messages.show(SnackbarMessage(SnackbarText.OwnContentChanged(change, slug)))
        _ownContentChanged.tryEmit(OwnContentEvent(slug, change))
    }

    fun onPostPublished() {
        messages.show(SnackbarMessage(SnackbarText.PostPublished))
        _postPublished.tryEmit(Unit)
    }
}

data class OwnContentEvent(val slug: String, val change: OwnChange)
