package pl.hejtownik.android.image

import pl.hejtownik.android.settings.AnimatedImages
import pl.hejtownik.android.settings.LocalSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AnimationPolicyTest {

    private val avatar = "https://cdn.hejto.pl/uploads/users/images/avatars/250x250/a6d6651a5cd4c6c4760274687cb40608.gif"
    private val picture = "https://cdn.hejto.pl/uploads/posts/images/1200x900/abc.gif"

    @Test
    fun theDefaultsMoveEverything() {
        val defaults = LocalSettings()
        assertTrue(defaults.animatedAvatars)
        assertEquals(AnimatedImages.Always, defaults.animatedImages)
        assertTrue(shouldAnimate(avatar, AnimationInputs()))
        assertTrue(shouldAnimate(picture, AnimationInputs()))
    }

    @Test
    fun anAvatarFollowsOnlyTheAvatarSwitch() {
        assertFalse(shouldAnimate(avatar, AnimationInputs(animatedAvatars = false)))
        assertTrue(shouldAnimate(avatar, AnimationInputs(animatedAvatars = true, animatedImages = AnimatedImages.Never, unmetered = false)))
    }

    @Test
    fun aPictureFollowsTheThreeWayChoiceAndTheNetwork() {
        assertTrue(shouldAnimate(picture, AnimationInputs(animatedImages = AnimatedImages.Always, unmetered = false)))
        assertTrue(shouldAnimate(picture, AnimationInputs(animatedImages = AnimatedImages.WifiOnly, unmetered = true)))
        assertFalse(shouldAnimate(picture, AnimationInputs(animatedImages = AnimatedImages.WifiOnly, unmetered = false)))
        assertFalse(shouldAnimate(picture, AnimationInputs(animatedImages = AnimatedImages.Never)))
        assertTrue(shouldAnimate(picture, AnimationInputs(animatedAvatars = false)), "the avatar switch does not touch post pictures")
    }

    @Test
    fun noAnimationScaleStopsEverything() {
        assertFalse(shouldAnimate(avatar, AnimationInputs(animationsOn = false)))
        assertFalse(shouldAnimate(picture, AnimationInputs(animationsOn = false)))
    }

    @Test
    fun theChoiceWordsAreOnDiskAndAnUnknownOneMovesEverything() {
        assertEquals(listOf("always", "wifi", "never"), AnimatedImages.entries.map { it.stored })
        for (choice in AnimatedImages.entries) assertEquals(choice, AnimatedImages.fromStored(choice.stored))
        for (bad in listOf(null, "", "WIFI", "no")) assertEquals(AnimatedImages.Always, AnimatedImages.fromStored(bad), "stored=$bad")
    }
}
