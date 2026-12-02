package pl.hejtownik.android.ui

import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.material3.MaterialTheme
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import pl.hejtownik.designsystem.motion.LocalReducedMotion

val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

private enum class HeroPart { Container, Title, Image, Avatar }

private data class HeroKey(val slug: String, val part: HeroPart)

@Immutable
class PostHeroModifiers(val container: Modifier, val title: Modifier, val image: Modifier, val avatar: Modifier) {
    companion object {

        val None = PostHeroModifiers(Modifier, Modifier, Modifier, Modifier)
    }
}

@Composable
fun postHeroModifiers(slug: String): PostHeroModifiers {
    val scope = LocalSharedTransitionScope.current ?: return PostHeroModifiers.None
    if (LocalReducedMotion.current) return PostHeroModifiers.None
    val visibility = LocalNavAnimatedContentScope.current
    val shape = MaterialTheme.shapes.large
    return with(scope) {
        PostHeroModifiers(
            container = Modifier.sharedBounds(
                sharedContentState = rememberSharedContentState(HeroKey(slug, HeroPart.Container)),
                animatedVisibilityScope = visibility,
                enter = fadeIn(),
                exit = fadeOut(),
                clipInOverlayDuringTransition = OverlayClip(shape),
            ),
            title = Modifier.sharedBounds(
                sharedContentState = rememberSharedContentState(HeroKey(slug, HeroPart.Title)),
                animatedVisibilityScope = visibility,
                enter = fadeIn(),
                exit = fadeOut(),
            ),
            image = Modifier.sharedBounds(
                sharedContentState = rememberSharedContentState(HeroKey(slug, HeroPart.Image)),
                animatedVisibilityScope = visibility,
                enter = fadeIn(),
                exit = fadeOut(),
                clipInOverlayDuringTransition = OverlayClip(MaterialTheme.shapes.medium),
            ),
            avatar = Modifier.sharedBounds(
                sharedContentState = rememberSharedContentState(HeroKey(slug, HeroPart.Avatar)),
                animatedVisibilityScope = visibility,
                enter = fadeIn(),
                exit = fadeOut(),
            ),
        )
    }
}
