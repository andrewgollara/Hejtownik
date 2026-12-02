package pl.hejtownik.android.ui.profile

import pl.hejtownik.android.profile.ActivityUi
import pl.hejtownik.android.profile.MemberSince
import pl.hejtownik.android.profile.ProfileHeaderUi
import pl.hejtownik.android.profile.ProfileStatsUi
import pl.hejtownik.android.profile.RankProgressUi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProfileBlocksTest {

    private fun profile(
        verified: Boolean = false,
        city: String? = null,
        since: MemberSince? = null,
        description: String? = null,
        note: String? = null,
        stats: ProfileStatsUi? = null,
        userbar: String? = null,
        progress: RankProgressUi? = null,
    ) = ProfileHeaderUi(
        username = "kasia_k", avatarUrl = null, rank = null, rankColorHex = null, verified = verified, sponsor = false, exSponsor = false,
        memberSince = since, description = description, city = city, postCount = 0, commentCount = 0, stats = stats,
        userbarUrl = userbar, rankProgress = progress, note = note,
    )

    private val activity = ProfileStatsUi(day = ActivityUi(1, 2, 3), week = null, month = null)

    @Test
    fun aBareProfileOfSomebodyElseHasTheActionsTheCountersAndTheAchievementsOnly() {
        val blocks = profileBlocks(profile(), isOwn = false, blocked = false, hasOwnTools = false)
        assertEquals(listOf(ProfileBlock.Actions, ProfileBlock.Counters, ProfileBlock.Achievements), blocks)
    }

    @Test
    fun aFullProfileOfSomebodyElseIsInTheDesignedOrder() {
        val blocks = profileBlocks(
            profile(verified = true, city = "Gdańsk", description = "Cześć", note = "zna się na kotach", stats = activity),
            isOwn = false, blocked = true, hasOwnTools = false,
        )
        assertEquals(
            listOf(
                ProfileBlock.Badges, ProfileBlock.Meta, ProfileBlock.Description, ProfileBlock.Actions, ProfileBlock.BlockedNotice,
                ProfileBlock.Note, ProfileBlock.Counters, ProfileBlock.Activity, ProfileBlock.Achievements,
            ),
            blocks,
        )
    }

    @Test
    fun theMemberSinceDateAloneIsEnoughForTheMetaLine() {
        assertTrue(ProfileBlock.Meta in profileBlocks(profile(since = MemberSince(2024, 10)), isOwn = false, blocked = false, hasOwnTools = false))
    }

    @Test
    fun theOwnProfileHasNoActionsNoNoteAndNoBlockedNoticeButItsOwnTools() {
        val blocks = profileBlocks(
            profile(note = "nie powinno być widać", userbar = "https://cdn.hejto.pl/u.png", progress = RankProgressUi("Mistrz", null, 42), stats = activity),
            isOwn = true, blocked = true, hasOwnTools = true,
        )
        assertEquals(
            listOf(
                ProfileBlock.Counters, ProfileBlock.Activity, ProfileBlock.Userbar, ProfileBlock.RankProgress, ProfileBlock.OwnTools,
                ProfileBlock.Achievements,
            ),
            blocks,
        )
    }

    @Test
    fun theOwnToolsAreOnlyThereWhenTheCallerGivesThem() {
        assertFalse(ProfileBlock.OwnTools in profileBlocks(profile(), isOwn = true, blocked = false, hasOwnTools = false))
    }

    @Test
    fun theBlockedNoticeIsOnlyForABlockedUserWhoIsNotMe() {
        assertFalse(ProfileBlock.BlockedNotice in profileBlocks(profile(), isOwn = false, blocked = false, hasOwnTools = false))
        assertTrue(ProfileBlock.BlockedNotice in profileBlocks(profile(), isOwn = false, blocked = true, hasOwnTools = false))
    }
}
