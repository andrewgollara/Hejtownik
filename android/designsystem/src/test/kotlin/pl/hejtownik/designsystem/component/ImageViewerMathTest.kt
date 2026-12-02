package pl.hejtownik.designsystem.component

import kotlin.test.Test
import kotlin.test.assertEquals

class ImageViewerMathTest {

    @Test
    fun aPictureAtItsFittedSizeCannotBeDragged() {
        assertEquals(0f, maxPanOffset(viewSize = 1080f, scale = 1f))
        assertEquals(0f, clampPan(300f, viewSize = 1080f, scale = 1f))
    }

    @Test
    fun aZoomedPictureCanBeDraggedUntilItsEdgeMeetsTheScreenEdge() {

        assertEquals(540f, maxPanOffset(viewSize = 1080f, scale = 2f))
        assertEquals(540f, clampPan(900f, viewSize = 1080f, scale = 2f))
        assertEquals(-540f, clampPan(-900f, viewSize = 1080f, scale = 2f))
        assertEquals(120f, clampPan(120f, viewSize = 1080f, scale = 2f))
    }

    @Test
    fun zoomingOutShrinksTheRoomToDragAndPullsTheOffsetBackInside() {
        assertEquals(270f, clampPan(540f, viewSize = 1080f, scale = 1.5f))
        assertEquals(0f, clampPan(540f, viewSize = 1080f, scale = 1f))
    }

    @Test
    fun anUnknownViewSizeAllowsNoDragRatherThanAnArbitraryOne() {
        assertEquals(0f, clampPan(50f, viewSize = 0f, scale = 3f))
    }

    @Test
    fun theZoomLimitIsFiveTimesTheFittedSize() {
        assertEquals(5f, MaxZoom)
    }
}
