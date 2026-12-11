package pl.hejtownik.android.nav

import androidx.compose.runtime.Stable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.IntSize
import androidx.navigation3.runtime.NavKey

enum class NavMotion {

    FadeThrough,

    Hero,

    OriginScale,
}

object NavMotions {

    const val KEY = "pl.hejtownik.android.nav.key"

    fun metadata(key: NavKey): Map<String, Any> = mapOf(KEY to key)

    fun forPush(from: NavKey?, to: NavKey): NavMotion = when {
        to is MainDestination || from == null -> NavMotion.FadeThrough
        to is PostDetail && !to.fromNotification && to.commentUuid == null && from.showsPostCards() -> NavMotion.Hero
        else -> NavMotion.OriginScale
    }

    fun forPop(leaving: NavKey, revealed: NavKey?): NavMotion = when {
        leaving is MainDestination || revealed == null -> NavMotion.FadeThrough
        leaving is PostDetail && !leaving.fromNotification && leaving.commentUuid == null && revealed.showsPostCards() -> NavMotion.Hero
        else -> NavMotion.OriginScale
    }

    private fun NavKey.showsPostCards(): Boolean =
        this == MainDestination.Feed || this == MainDestination.Profile || this is UserProfile || this is TagPage || this is CommunityPage || this == TagLists || this == SavedPosts || this == SearchPage || this == VideoFeedPage
}

@Stable
class TapOrigins {
    private var lastPress: TransformOrigin = TransformOrigin.Center
    private var lastPressAt: Long = Long.MIN_VALUE
    private val byKey = HashMap<NavKey, TransformOrigin>()

    fun onPress(position: Offset, size: IntSize, uptimeMillis: Long) {
        if (size.width <= 0 || size.height <= 0) return
        lastPress = TransformOrigin(
            pivotFractionX = (position.x / size.width).coerceIn(0f, 1f),
            pivotFractionY = (position.y / size.height).coerceIn(0f, 1f),
        )
        lastPressAt = uptimeMillis
    }

    fun record(key: NavKey, uptimeMillis: Long) {
        byKey[key] = if (lastPressAt != Long.MIN_VALUE && uptimeMillis - lastPressAt in 0..FreshMillis) lastPress else TransformOrigin.Center
    }

    fun originOf(key: NavKey?): TransformOrigin = key?.let(byKey::get) ?: TransformOrigin.Center

    fun retainOnly(keys: Collection<NavKey>) {
        byKey.keys.retainAll(keys.toSet())
    }

    companion object {

        const val FreshMillis = 1500L
    }
}
