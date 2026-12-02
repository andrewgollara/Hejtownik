package pl.hejtownik.designsystem.theme

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object HejtoProfileMetrics {

    val avatar: Dp = 80.dp

    val ringStroke: Dp = 3.dp
    val ringGap: Dp = 3.dp

    val halo: Dp = 4.dp

    val avatarFrame: Dp = avatar + (halo + ringStroke + ringGap) * 2

    val avatarOverhang: Dp = avatarFrame / 2

    val bannerHeight: Dp = HejtoStateMetrics.bannerHeight
}
