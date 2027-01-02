package pl.hejtownik.android.ui.feed

import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import pl.hejtownik.android.R
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.feed.PostListState
import pl.hejtownik.android.media.playbackId
import pl.hejtownik.android.nav.ContentNavigation
import pl.hejtownik.android.nav.ReactionTarget
import pl.hejtownik.android.summon.SummonRequest
import pl.hejtownik.android.ui.common.LoadNextNearTheEnd
import pl.hejtownik.android.ui.media.PlayableMedia
import pl.hejtownik.android.ui.media.rememberMediaPlayback
import pl.hejtownik.android.ui.openHejtoLink
import pl.hejtownik.android.ui.postHeroModifiers
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.LocalHejtoLook
import pl.hejtownik.designsystem.component.HejtoNavBarDefaults
import pl.hejtownik.designsystem.component.HejtoPostCard
import pl.hejtownik.designsystem.component.HejtoPostCardSkeleton
import pl.hejtownik.designsystem.component.HejtoPullToRefresh
import pl.hejtownik.designsystem.component.keepsScrollAnchor
import pl.hejtownik.designsystem.markdown.hejtoPostUrl
import pl.hejtownik.designsystem.motion.LocalReducedMotion
import pl.hejtownik.designsystem.markdown.shareText
import pl.hejtownik.android.ui.route.LeaveKind
import pl.hejtownik.android.ui.route.LocalExternalLeave

private const val SkeletonCount = 4

private val SideMargin = HejtoSpacing.screenMargin

class PostListActions(
    val onLikeToggle: (slug: String, wantsLiked: Boolean) -> Unit,
    val onFavoriteToggle: (slug: String, wantsFavorited: Boolean) -> Unit,
    val onFollowToggle: (slug: String, wantsFollowed: Boolean) -> Unit,
    val onReveal: (slug: String) -> Unit,
    val onRefresh: () -> Unit,
    val onRetry: () -> Unit,
    val onLoadNext: () -> Unit,
    val onResume: () -> Unit,
    val onContinueAfterMute: () -> Unit = {},
    val onHide: ((slug: String) -> Unit)? = null,
)

@Composable
fun PostListSection(
    list: PostListState,
    navigation: ContentNavigation,
    actions: PostListActions,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    bottomPadding: Dp = HejtoNavBarDefaults.ContentBottomPadding,
    topPadding: Dp = HejtoSpacing.s,
    header: LazyListScope.() -> Unit = {},
    empty: @Composable () -> Unit = { FeedEmptyState(onRefresh = actions.onRefresh) },
    rows: (LazyListScope.() -> Unit)? = null,
    hideOffered: Boolean = true,
) {
    val hideAction = if (hideOffered) actions.onHide else null
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val leave = LocalExternalLeave.current
    val shareChooser = stringResource(R.string.detail_share_chooser)

    val sessions: SessionManager = koinInject()
    val signedIn = sessions.state.collectAsStateWithLifecycle().value is SessionState.LoggedIn

    val playback = rememberMediaPlayback()


    val loading = stringResource(R.string.feed_loading)
    val announceLoading = Modifier.semantics {
        contentDescription = loading
        progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
    }


    LifecycleResumeEffect(Unit) {
        actions.onResume()
        onPauseOrDispose {}
    }

    LoadNextNearTheEnd(listState, listOf(list.items.size, list.appending, list.appendError, list.loadState), actions.onLoadNext)

    HejtoPullToRefresh(
        isRefreshing = list.refreshing,
        onRefresh = actions.onRefresh,
        modifier = modifier.fillMaxSize(),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),

            contentPadding = PaddingValues(top = topPadding, bottom = bottomPadding),

            verticalArrangement = Arrangement.spacedBy(LocalHejtoLook.current.density.cardGap),
        ) {
            header()
            list.refreshError?.let { kind ->

                item(key = "#refresh-error", contentType = "refresh-error") {
                    FeedRefreshErrorBar(kind = kind, onRetry = actions.onRetry, modifier = Modifier.padding(horizontal = SideMargin))
                }
            }
            if (rows != null) {
                rows()
            } else when (val load = list.loadState) {
                FeedLoadState.Initial -> {
                    items(count = SkeletonCount, key = { "#skeleton-$it" }, contentType = { "skeleton" }) { index ->
                        HejtoPostCardSkeleton(
                            modifier = Modifier
                                .then(crossFade())
                                .padding(horizontal = SideMargin)
                                .then(if (index == 0) announceLoading else Modifier),
                        )
                    }
                }
                FeedLoadState.Empty -> item(key = "#empty", contentType = "empty") { empty() }
                is FeedLoadState.Error -> item(key = "#error", contentType = "error") {
                    FeedErrorState(kind = load.kind, onRetry = actions.onRetry)
                }
                FeedLoadState.Content -> {
                    val mutedCount = list.items.count { it.mutedBy != null }
                    if (mutedCount > 0) {
                        item(key = "#muted-count", contentType = "muted-count") {
                            MutedCountLine(mutedCount, Modifier.padding(horizontal = SideMargin))
                        }
                    }


                    items(items = list.items, key = { it.slug }, contentType = { if (it.mutedBy != null) "muted" else "post" }) { item ->
                        val mutedBy = item.mutedBy
                        if (mutedBy != null) {
                            MutedPostRow(
                                match = mutedBy,
                                onReveal = { actions.onReveal(item.slug) },
                                modifier = Modifier.then(crossFade()).padding(horizontal = SideMargin),
                            )
                            return@items
                        }

                        val hero = postHeroModifiers(item.slug)
                        val shareAction: (() -> Unit)? = remember(item.slug, context, leave, shareChooser) {
                            hejtoPostUrl(item.slug)?.let { url ->
                                val share: () -> Unit = { leave.request(LeaveKind.Share) { context.shareText(url, shareChooser) } }
                                share
                            }
                        }
                        HejtoPostCard(
                            post = item.card,
                            onClick = { navigation.openPost(item.slug) },
                            onLikeToggle = { wantsLiked -> actions.onLikeToggle(item.slug, wantsLiked) },
                            onFavoriteToggle = { wants -> actions.onFavoriteToggle(item.slug, wants) },
                            onFollowToggle = { wants -> actions.onFollowToggle(item.slug, wants) },
                            onTagClick = navigation.openTag,
                            onAuthorClick = { navigation.openProfile(item.post.author.username) },
                            onLinkClick = { link -> uriHandler.openHejtoLink(link, navigation) },
                            onRevealMasked = { actions.onReveal(item.slug) },

                            onShare = shareAction,

                            modifier = Modifier.keepsScrollAnchor(listState, item.slug).then(crossFade()).padding(horizontal = SideMargin).then(hero.container),
                            titleModifier = hero.title,
                            imageModifier = hero.image,
                            avatarModifier = hero.avatar,

                            likeHaptics = signedIn,
                            onShowReactions = { navigation.openReactions(ReactionTarget.Post(item.slug)) },
                            onSummon = { navigation.openSummon(SummonRequest(item.slug, item.post.author.username, viewerName = null)) },
                            onHide = hideAction?.let { hide -> { hide(item.slug) } },
                            mediaContent = { media -> PlayableMedia(media = media, playbackId = playbackId(item.slug, media.key), playback = playback) },
                        )
                    }
                    if (list.mutePaused) {
                        item(key = "#muted-paused", contentType = "muted-paused") {
                            MutedPausedRow(onContinue = actions.onContinueAfterMute, modifier = Modifier.padding(horizontal = SideMargin))
                        }
                    }
                    item(key = "#footer", contentType = "footer") {
                        FeedFooter(
                            appending = list.appending,
                            appendError = list.appendError,
                            endReached = list.endReached,
                            onRetry = actions.onRetry,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LazyItemScope.crossFade(): Modifier =
    if (LocalReducedMotion.current) {
        Modifier
    } else {
        Modifier.animateItem(fadeInSpec = tween(FadeInMillis), placementSpec = null, fadeOutSpec = tween(FadeOutMillis))
    }

private const val FadeInMillis = 150
private const val FadeOutMillis = 100
