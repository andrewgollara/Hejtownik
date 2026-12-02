package pl.hejtownik.android.interact

import pl.hejtownik.android.feed.testPost
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class PostStateStoreTest {

    private val store = PostStateStore()

    @Test
    fun seedingAPostRemembersWhatTheServerSaidAndHandsThePostBackUntouched() {
        val post = testPost("a", isLiked = true, numLikes = 7, isFavorited = true, isFollowed = false, numComments = 4)
        val effective = store.seed(post, since = store.stamp())
        assertSame(post, effective, "nothing local to apply: the very same post")
        assertEquals(PostFlags(liked = true, likeCount = 7, favorited = true, followed = false, commentCount = 4), store.get("a"))
    }

    @Test
    fun theEnabledFlagsOfAPostAreRemembered() {
        store.seed(testPost("a", likesEnabled = false, commentsEnabled = false, favoritesEnabled = false), since = store.stamp())
        val flags = store.get("a")!!
        assertFalse(flags.likesEnabled)
        assertFalse(flags.commentsEnabled)
        assertFalse(flags.favoritesEnabled)
    }

    @Test
    fun aChangeMadeOnOneScreenIsWhatTheOtherScreenSeesWhenItSeedsTheSamePostAgain() {

        val since = store.stamp()
        store.seed(testPost("a", numLikes = 3), since)
        store.update("a") { it.copy(liked = true, likeCount = 4) }
        val effective = store.seed(testPost("a", numLikes = 3), since)
        assertTrue(effective.isLiked)
        assertEquals(4, effective.numLikes)
    }

    @Test
    fun anAnswerAskedForAfterTheWriteIsTheNewTruth() {
        store.seed(testPost("a", numLikes = 3), since = store.stamp())
        store.update("a") { it.copy(liked = true, likeCount = 4) }
        val later = store.stamp()

        val effective = store.seed(testPost("a", isLiked = true, numLikes = 6), later)
        assertEquals(6, effective.numLikes)
        assertEquals(6, store.get("a")!!.likeCount)
    }

    @Test
    fun noAnswerOverwritesAWriteThatIsStillInFlight() {
        store.seed(testPost("a", numLikes = 3), since = store.stamp())
        store.beginWrite("a")
        store.update("a") { it.copy(liked = true, likeCount = 4) }

        val effective = store.seed(testPost("a", numLikes = 3), since = store.stamp())
        assertTrue(effective.isLiked)
        assertTrue(store.get("a")!!.liked)
    }

    @Test
    fun finishingAWriteMakesTheAnswersThatWereAlreadyOnTheirWayStale() {
        store.seed(testPost("a", numLikes = 3), since = store.stamp())
        store.beginWrite("a")
        store.update("a") { it.copy(liked = true, likeCount = 4) }
        val askedDuringTheWrite = store.stamp()
        store.endWrite("a")
        val effective = store.seed(testPost("a", numLikes = 3), askedDuringTheWrite)
        assertTrue(effective.isLiked, "an answer asked for before the write finished may predate it")
        val askedAfter = store.seed(testPost("a", isLiked = true, numLikes = 4), store.stamp())
        assertEquals(4, askedAfter.numLikes)
    }

    @Test
    fun endingAWriteThatWasNeverBegunIsHarmless() {
        store.endWrite("ghost")
        assertNull(store.get("ghost"))
    }

    @Test
    fun updatingAPostThatIsNotKnownDoesNothing() {
        assertFalse(store.update("ghost") { it.copy(liked = true) })
        assertNull(store.get("ghost"))
    }

    @Test
    fun anUpdateThatChangesNothingSaysSo() {
        store.seed(testPost("a"), since = store.stamp())
        assertFalse(store.update("a") { it })
        assertTrue(store.update("a") { it.copy(followed = true) })
    }

    @Test
    fun theStateFlowCarriesTheCurrentFlagsOfEveryKnownPost() {
        store.seed(testPost("a"), since = store.stamp())
        store.seed(testPost("b", isFollowed = true), since = store.stamp())
        store.update("a") { it.copy(favorited = true) }
        val snapshot = store.state.value
        assertEquals(setOf("a", "b"), snapshot.keys)
        assertTrue(snapshot.getValue("a").favorited)
        assertTrue(snapshot.getValue("b").followed)
    }

    @Test
    fun clearForgetsEverythingSoTheNextSessionStartsFromTheServer() {
        store.seed(testPost("a", numLikes = 3), since = store.stamp())
        store.update("a") { it.copy(liked = true, likeCount = 4) }
        store.clear()
        assertNull(store.get("a"))
        assertTrue(store.state.value.isEmpty())
        val effective = store.seed(testPost("a", numLikes = 3), since = 0)
        assertFalse(effective.isLiked, "no memory of the old session's tap, whatever the stamp")
    }

    @Test
    fun aWriteThatEndsAfterTheClearDoesNotResurrectAnything() {
        store.seed(testPost("a"), since = store.stamp())
        store.beginWrite("a")
        store.clear()
        store.endWrite("a")
        assertNull(store.get("a"))
        val effective = store.seed(testPost("a", numLikes = 9), since = 0)
        assertEquals(9, effective.numLikes)
    }

    @Test
    fun seedingManyPostsAnswersEachOneWithItsOwnState() {
        store.seed(testPost("a", numLikes = 3), since = store.stamp())
        store.update("a") { it.copy(liked = true, likeCount = 4) }
        val posts = listOf(testPost("a", numLikes = 3), testPost("b", numLikes = 1))
        val effective = store.seedAll(posts, since = 0)
        assertEquals(listOf(4, 1), effective.map { it.numLikes })
        assertEquals(listOf(true, false), effective.map { it.isLiked })
    }
}
