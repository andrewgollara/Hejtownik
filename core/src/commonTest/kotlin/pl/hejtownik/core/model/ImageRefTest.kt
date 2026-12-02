package pl.hejtownik.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ImageRefTest {

    private val postImage = ImageRef(
        urls = mapOf(
            "1200x900" to "https://cdn.example/1200.png",
            "250x250" to "https://cdn.example/250.png",
            "500x500" to "https://cdn.example/500.png",
        ),
    )

    @Test
    fun smallestAndLargestGoByWidthNotByMapOrder() {
        assertEquals("https://cdn.example/250.png", postImage.smallest())
        assertEquals("https://cdn.example/1200.png", postImage.largest())
    }

    @Test
    fun bestForPicksTheSmallestVariantThatIsWideEnough() {
        assertEquals("https://cdn.example/250.png", postImage.bestFor(1))
        assertEquals("https://cdn.example/250.png", postImage.bestFor(250))
        assertEquals("https://cdn.example/500.png", postImage.bestFor(251))
        assertEquals("https://cdn.example/500.png", postImage.bestFor(500))
        assertEquals("https://cdn.example/1200.png", postImage.bestFor(900))
    }

    @Test
    fun bestForFallsBackToTheLargestWhenNothingIsWideEnough() {
        assertEquals("https://cdn.example/1200.png", postImage.bestFor(4000))
    }

    @Test
    fun anEmptyImageHasNoUrl() {
        val empty = ImageRef()
        assertNull(empty.smallest())
        assertNull(empty.largest())
        assertNull(empty.bestFor(100))
    }

    @Test
    fun keysThatAreNotWidthByHeightAreStillUsableWhenTheyAreAllThereIs() {
        val odd = ImageRef(urls = mapOf("original" to "https://cdn.example/o.png"))
        assertEquals("https://cdn.example/o.png", odd.smallest())
        assertEquals("https://cdn.example/o.png", odd.largest())
        assertEquals("https://cdn.example/o.png", odd.bestFor(10))
    }

    @Test
    fun sizedKeysWinOverOddOnes() {
        val mixed = ImageRef(urls = mapOf("original" to "https://cdn.example/o.png", "100x100" to "https://cdn.example/100.png", "400x300" to "https://cdn.example/400.png"))
        assertEquals("https://cdn.example/100.png", mixed.smallest())
        assertEquals("https://cdn.example/400.png", mixed.largest())
    }

    @Test
    fun widthTiesAreBrokenByHeight() {
        val wide = ImageRef(urls = mapOf("400x300" to "https://cdn.example/a.png", "400x400" to "https://cdn.example/b.png"))
        assertEquals("https://cdn.example/a.png", wide.smallest())
        assertEquals("https://cdn.example/b.png", wide.largest())
    }
}
