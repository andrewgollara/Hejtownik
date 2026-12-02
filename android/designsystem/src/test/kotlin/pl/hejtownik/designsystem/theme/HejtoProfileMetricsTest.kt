package pl.hejtownik.designsystem.theme

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HejtoProfileMetricsTest {

    @Test
    fun theBannerIsTheStateBannerHeightSoALoadingPictureDoesNotMoveThePage() {
        assertEquals(HejtoStateMetrics.bannerHeight, HejtoProfileMetrics.bannerHeight)
    }

    @Test
    fun theRingIsAtLeastAsThickAsTheFeedCardsAndTheAvatarAtLeastSixtyFourDp() {
        assertTrue(HejtoProfileMetrics.ringStroke >= HejtoCardMetrics.rankRing)
        assertTrue(HejtoProfileMetrics.avatar >= 64.dp)
    }
}
