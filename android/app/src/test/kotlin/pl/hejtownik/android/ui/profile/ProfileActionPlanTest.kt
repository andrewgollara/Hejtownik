package pl.hejtownik.android.ui.profile

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProfileActionPlanTest {

    private val everything = ProfileUserActions(onReport = {}, onEditNote = {}, onWriteMessage = {})

    @Test
    fun theOwnProfileOffersNothingAtAll() {
        val plan = profileActionPlan(isOwn = true, actions = everything, blocked = false)
        assertFalse(plan.follow)
        assertFalse(plan.message)
        assertEquals(emptyList(), plan.menu)
    }

    @Test
    fun anotherUserGetsFollowAMessageButtonAndTheOverflowInTheFixedOrder() {
        val plan = profileActionPlan(isOwn = false, actions = everything, blocked = false)
        assertTrue(plan.follow)
        assertTrue(plan.message)
        assertEquals(listOf(ProfileMenuEntry.Note, ProfileMenuEntry.Report, ProfileMenuEntry.Block), plan.menu, "block is last: the risky action is the furthest")
    }

    @Test
    fun withoutAMessageCallbackThereIsNoMessageButton() {
        val plan = profileActionPlan(isOwn = false, actions = ProfileUserActions(onReport = {}, onEditNote = {}), blocked = false)
        assertFalse(plan.message, "never a dead button")
    }

    @Test
    fun blockingNeedsNoCallbackOfTheActionsSoItIsAlwaysInTheOverflowOfSomebodyElse() {
        val plan = profileActionPlan(isOwn = false, actions = ProfileUserActions.None, blocked = false)
        assertEquals(listOf(ProfileMenuEntry.Block), plan.menu)
        assertTrue(plan.follow)
    }

    @Test
    fun aBlockedUserCannotBeFollowedButCanStillBeReportedNotedAndUnblockedFromTheMenu() {
        val plan = profileActionPlan(isOwn = false, actions = everything, blocked = true)
        assertFalse(plan.follow, "following somebody you blocked makes no sense; the notice card offers Odblokuj")
        assertEquals(listOf(ProfileMenuEntry.Note, ProfileMenuEntry.Report, ProfileMenuEntry.Block), plan.menu)
    }
}
