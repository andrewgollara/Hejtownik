package pl.hejtownik.android.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.scene.Scene
import pl.hejtownik.android.nav.NavMotion
import pl.hejtownik.android.nav.NavMotions
import pl.hejtownik.android.nav.TapOrigins
import pl.hejtownik.designsystem.motion.LocalReducedMotion

@Stable
class NavTransitions(
    val push: AnimatedContentTransitionScope<Scene<NavKey>>.() -> ContentTransform,
    val pop: AnimatedContentTransitionScope<Scene<NavKey>>.() -> ContentTransform,
    val predictivePop: AnimatedContentTransitionScope<Scene<NavKey>>.(swipeEdge: Int) -> ContentTransform,
)

private const val EnterMillis = 320
private const val ExitMillis = 240
private const val FadeThroughInMillis = 210
private const val FadeThroughOutMillis = 90
private const val ReducedFadeMillis = 100

private const val OriginScaleStart = 0.82f

private const val PredictiveScaleEnd = 0.9f

@Composable
fun rememberNavTransitions(origins: TapOrigins): NavTransitions {
    val reduced = LocalReducedMotion.current
    return remember(origins, reduced) {
        NavTransitions(
            push = {
                val to = targetState.motionKey()
                when {
                    to == null -> fade()
                    reduced -> reducedPush()
                    else -> when (NavMotions.forPush(initialState.motionKey(), to)) {
                        NavMotion.FadeThrough -> fadeThroughPush()
                        NavMotion.Hero -> heroPush()
                        NavMotion.OriginScale -> originPush(origins, to)
                    }
                }
            },
            pop = {
                val leaving = initialState.motionKey()
                when {
                    leaving == null -> fade()
                    reduced -> reducedPop()
                    else -> when (NavMotions.forPop(leaving, targetState.motionKey())) {
                        NavMotion.FadeThrough -> fadeThroughPop()
                        NavMotion.Hero -> heroPop()
                        NavMotion.OriginScale -> originPop(origins, leaving, predictive = false)
                    }
                }
            },
            predictivePop = {
                val leaving = initialState.motionKey()
                when {
                    leaving == null -> fade()
                    reduced -> reducedPop()
                    else -> when (NavMotions.forPop(leaving, targetState.motionKey())) {
                        NavMotion.FadeThrough -> fadeThroughPop()
                        NavMotion.Hero -> heroPop(predictive = true)
                        NavMotion.OriginScale -> originPop(origins, leaving, predictive = true)
                    }
                }
            },
        )
    }
}

private fun Scene<NavKey>.motionKey(): NavKey? = entries.lastOrNull()?.metadata?.get(NavMotions.KEY) as? NavKey

private fun fade(): ContentTransform = fadeIn(tween(FadeThroughInMillis)) togetherWith fadeOut(tween(FadeThroughOutMillis))

private fun AnimatedContentTransitionScope<*>.reducedPush(): ContentTransform =
    fadeIn(tween(ReducedFadeMillis)) togetherWith ExitTransition.KeepUntilTransitionsFinished

private fun reducedPop(): ContentTransform =
    ContentTransform(EnterTransition.None, fadeOut(tween(ReducedFadeMillis)), targetContentZIndex = BELOW)

private fun fadeThroughPush(): ContentTransform =
    fadeIn(tween(FadeThroughInMillis, delayMillis = FadeThroughOutMillis)) togetherWith fadeOut(tween(FadeThroughOutMillis))

private fun fadeThroughPop(): ContentTransform =
    fadeIn(tween(FadeThroughInMillis, delayMillis = FadeThroughOutMillis)) togetherWith fadeOut(tween(FadeThroughOutMillis))

private fun AnimatedContentTransitionScope<*>.heroPush(): ContentTransform =
    ContentTransform(fadeIn(tween(250)), ExitTransition.KeepUntilTransitionsFinished, targetContentZIndex = ABOVE)

private fun heroPop(predictive: Boolean = false): ContentTransform = ContentTransform(
    EnterTransition.None,
    if (predictive) fadeOut(tween(200)) + scaleOut(targetScale = PredictiveScaleEnd) else fadeOut(tween(200)),
    targetContentZIndex = BELOW,
)

private fun AnimatedContentTransitionScope<*>.originPush(origins: TapOrigins, to: NavKey): ContentTransform {
    val origin = origins.originOf(to)
    return ContentTransform(
        fadeIn(tween(EnterMillis / 2)) + scaleIn(tween(EnterMillis, easing = FastOutSlowInEasing), initialScale = OriginScaleStart, transformOrigin = origin),
        ExitTransition.KeepUntilTransitionsFinished,
        targetContentZIndex = ABOVE,
    )
}

private fun originPop(origins: TapOrigins, leaving: NavKey, predictive: Boolean): ContentTransform {
    val origin = origins.originOf(leaving)
    val scale = if (predictive) PredictiveScaleEnd else OriginScaleStart
    return ContentTransform(
        EnterTransition.None,
        fadeOut(tween(ExitMillis, delayMillis = 40)) + scaleOut(tween(ExitMillis, easing = FastOutSlowInEasing), targetScale = scale, transformOrigin = origin),
        targetContentZIndex = BELOW,
    )
}

private const val ABOVE = 1f
private const val BELOW = -1f

fun Modifier.trackTapOrigins(origins: TapOrigins): Modifier = pointerInput(origins) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        origins.onPress(down.position, size, down.uptimeMillis)
    }
}
