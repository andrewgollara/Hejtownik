package pl.hejtownik.android.media

import pl.hejtownik.core.link.EmbedProvider
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MediaPlaybackTest {

    @Test
    fun nothingPlaysUntilSomethingIsStarted() {
        val playback = MediaPlayback()
        assertNull(playback.activeId)
        assertFalse(playback.isActive("a"))
    }

    @Test
    fun startingOneMakesItTheOnlyActiveOne() {
        val playback = MediaPlayback()
        playback.start("a")
        assertTrue(playback.isActive("a"))
        assertFalse(playback.isActive("b"))
    }

    @Test
    fun startingAnotherStopsTheFirst() {
        val playback = MediaPlayback()
        playback.start("a")
        playback.start("b")
        assertFalse(playback.isActive("a"), "one player at a time")
        assertTrue(playback.isActive("b"))
        assertEquals("b", playback.activeId)
    }

    @Test
    fun stoppingTheActiveOneStopsIt() {
        val playback = MediaPlayback()
        playback.start("a")
        playback.stop("a")
        assertNull(playback.activeId)
    }

    @Test
    fun aStopForSomethingThatIsNotActiveChangesNothing() {

        val playback = MediaPlayback()
        playback.start("a")
        playback.start("b")
        playback.stop("a")
        assertEquals("b", playback.activeId)
    }

    @Test
    fun stopAllStopsWhateverPlays() {
        val playback = MediaPlayback()
        playback.start("a")
        playback.stopAll()
        assertNull(playback.activeId)
        playback.stopAll()
        assertNull(playback.activeId, "and is harmless when nothing plays")
    }

    @Test
    fun theIdOfAMediaCombinesThePostAndTheMedia() {
        assertEquals("slug|video:u-1", playbackId("slug", "video:u-1"))

        assertFalse(playbackId("a", "link:https://x.example/1") == playbackId("b", "link:https://x.example/1"))
    }

    @Test
    fun theSavedPositionOfTheActiveOneIsHandedBack() {
        val playback = MediaPlayback()
        playback.start("a")
        playback.savePosition("a", 16_000)
        assertEquals(16_000, playback.resumeOf("a").positionMs)
    }

    @Test
    fun aPositionIsOnlyKeptForTheOneThatPlays() {
        val playback = MediaPlayback()
        playback.start("a")
        playback.savePosition("b", 5_000)
        assertEquals(0, playback.resumeOf("b").positionMs, "a player that was already replaced has nothing to resume")
        assertEquals(0, playback.resumeOf("a").positionMs)
    }

    @Test
    fun stoppingForgetsThePositionSoTheNextPressStartsOver() {
        val playback = MediaPlayback()
        playback.start("a")
        playback.savePosition("a", 9_000)
        playback.stop("a")
        playback.start("a")
        assertEquals(0, playback.resumeOf("a").positionMs)
    }

    @Test
    fun startingAnotherForgetsThePositionOfTheFirst() {
        val playback = MediaPlayback()
        playback.start("a")
        playback.savePosition("a", 9_000)
        playback.start("b")
        playback.start("a")
        assertEquals(0, playback.resumeOf("a").positionMs)
    }

    @Test
    fun stopAllForgetsEveryPosition() {
        val playback = MediaPlayback()
        playback.start("a")
        playback.savePosition("a", 9_000)
        playback.stopAll()
        playback.start("a")
        assertEquals(0, playback.resumeOf("a").positionMs)
    }

    @Test
    fun aNegativeOrUnknownPositionIsZero() {
        val playback = MediaPlayback()
        playback.start("a")
        playback.savePosition("a", -1)
        assertEquals(0, playback.resumeOf("a").positionMs, "ExoPlayer reports a negative position when it does not know")
    }

    @Test
    fun aVideoThePersonPausedStaysPausedAfterARotation() {
        val playback = MediaPlayback()
        playback.start("a")
        playback.savePosition("a", 9_000, playWhenReady = false)
        assertEquals(Resume(9_000, false), playback.resumeOf("a"))
    }

    @Test
    fun aPlayingVideoResumesPlaying() {
        val playback = MediaPlayback()
        playback.start("a")
        playback.savePosition("a", 9_000, playWhenReady = true)
        assertEquals(Resume(9_000, true), playback.resumeOf("a"))
    }

    @Test
    fun aVideoThatWasNeverSavedStartsFromTheBeginningAndPlays() {
        val playback = MediaPlayback()
        playback.start("a")
        assertEquals(Resume(0, true), playback.resumeOf("a"))
    }

    @Test
    fun theWayAPausedVideoWasIsForgottenWithTheVideo() {
        val playback = MediaPlayback()
        playback.start("a")
        playback.savePosition("a", 9_000, playWhenReady = false)
        playback.stop("a")
        playback.start("a")
        assertEquals(Resume(0, true), playback.resumeOf("a"), "a new press plays from the start")
    }

    @Test
    fun nothingIsConfirmedUntilThePersonSaysPlay() {
        val playback = MediaPlayback()
        for (provider in EmbedProvider.entries) assertFalse(playback.isConfirmed(provider), provider.name)
    }

    @Test
    fun confirmingAProviderCoversOnlyThatProvider() {
        val playback = MediaPlayback()
        playback.confirm(EmbedProvider.YouTube)
        assertTrue(playback.isConfirmed(EmbedProvider.YouTube))
        for (provider in EmbedProvider.entries - EmbedProvider.YouTube) assertFalse(playback.isConfirmed(provider), provider.name)
    }

    @Test
    fun aConfirmationOutlivesTheVideoThatMadeItButNotTheScreen() {

        val playback = MediaPlayback()
        playback.confirm(EmbedProvider.Vimeo)
        playback.start("a")
        playback.stop("a")
        playback.stopAll()
        assertTrue(playback.isConfirmed(EmbedProvider.Vimeo), "stopping a video does not take the confirmation back")
        assertFalse(MediaPlayback().isConfirmed(EmbedProvider.Vimeo), "another screen has its own")
    }

    @Test
    fun forgettingTheConfirmationsTakesEveryProviderBack() {
        val playback = MediaPlayback()
        playback.confirm(EmbedProvider.YouTube)
        playback.confirm(EmbedProvider.TikTok)
        playback.forgetConfirmations()
        for (provider in EmbedProvider.entries) assertFalse(playback.isConfirmed(provider), provider.name)
    }

    @Test
    fun aChangeOfThePolicyVoidsEveryConfirmationOfEveryScreen() {
        val first = MediaPlayback()
        val second = MediaPlayback()
        first.confirm(EmbedProvider.YouTube)
        second.confirm(EmbedProvider.Vimeo)
        EmbedConsentEpoch.bump()
        assertFalse(first.isConfirmed(EmbedProvider.YouTube))
        assertFalse(second.isConfirmed(EmbedProvider.Vimeo))
        first.confirm(EmbedProvider.YouTube)
        assertTrue(first.isConfirmed(EmbedProvider.YouTube), "a new \"Odtwórz\" after the change counts again")
    }
}
