package pl.hejtownik.designsystem.theme

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object HejtoCardMetrics {

    val avatar: Dp = 40.dp

    val commentAvatar: Dp = 32.dp

    val replyAvatar: Dp = 24.dp

    val rankRing: Dp = 2.dp
    val rankRingGap: Dp = 2.dp

    val commentFieldHeight: Dp = 56.dp
    val fieldBorder: Dp = 1.dp

    val loadingBlockHeight: Dp = 96.dp

    val icon: Dp = 24.dp

    val hotIcon: Dp = 20.dp
    val hotBadge: Dp = 32.dp

    val linkIcon: Dp = 20.dp

    val resultThumbnail: Dp = 72.dp

    const val PictureAspectRatio: Float = 16f / 9f

    const val MinPictureRatio: Float = 0.6f
    const val MaxPictureRatio: Float = 2.4f

    fun pictureRatio(measured: Float?): Float =
        if (measured == null || !measured.isFinite() || measured <= 0f) PictureAspectRatio else measured.coerceIn(MinPictureRatio, MaxPictureRatio)

    const val DetailPictureAspectRatio: Float = 4f / 3f

    const val TitleMaxLines: Int = 3
    const val ExcerptMaxLines: Int = 4

    const val ExcerptFadeLineShare: Float = 0.6f

    const val BurstShapes: Int = 6
    const val BurstMillis: Int = 450

    val skeletonName: Dp = 16.dp
    val skeletonMeta: Dp = 12.dp
    val skeletonTitle: Dp = 20.dp
    val skeletonHeadline: Dp = 28.dp
    val skeletonPill: Dp = 72.dp
    val skeletonPillWide: Dp = 84.dp
    val skeletonPillHeight: Dp = 40.dp
}
