package pl.hejtownik.android.ui.settings

import pl.hejtownik.android.settings.AccountPanel
import pl.hejtownik.android.settings.AppVersion
import pl.hejtownik.android.settings.SettingsUiState
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.settings.BannerSource
import pl.hejtownik.android.settings.InterfaceSizeChoice
import pl.hejtownik.android.settings.ThemeChoice
import pl.hejtownik.core.model.AccountSettings
import pl.hejtownik.designsystem.theme.AvatarShape
import pl.hejtownik.designsystem.theme.CardDensity
import pl.hejtownik.designsystem.theme.CornerStyle
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SettingsGroupsTest {

    private val version = AppVersion(name = "0.1.0", code = 1)

    private fun ids(state: SettingsUiState) = settingsGroups(SettingsGroupScope(state, version, SettingsActions())).map { it.id }

    private val member = SettingsUiState(accountName = "kasia", account = AccountPanel.Ready(AccountSettings()))

    @Test
    fun aGuestSeesTheLocalGroupsAndOneInvitationToLogIn() {
        assertEquals(
            listOf(SettingsGroupIds.Appearance, SettingsGroupIds.Behaviour, SettingsGroupIds.Privacy, SettingsGroupIds.HejtoAccount, SettingsGroupIds.CommandCenter, SettingsGroupIds.About),
            ids(SettingsUiState()),
        )
    }

    @Test
    fun aMemberSeesContentNotificationsMessagesAndTheAccountBetweenTheLocalGroupsAndTheAbout() {
        assertEquals(
            listOf(
                SettingsGroupIds.Appearance, SettingsGroupIds.Behaviour, SettingsGroupIds.Privacy, SettingsGroupIds.Content, SettingsGroupIds.Notifications,
                SettingsGroupIds.Messages, SettingsGroupIds.Tinder, SettingsGroupIds.HejtoStats, SettingsGroupIds.CommandCenter, SettingsGroupIds.Account, SettingsGroupIds.About,
            ),
            ids(member),
        )
    }

    @Test
    fun everyoneHasTheCommandCenterGroupForItsDemoAndOnlyStaffGetTheProfile() {
        for (state in listOf(SettingsUiState(), member, member.copy(moderator = true))) {
            assertTrue(SettingsGroupIds.CommandCenter in ids(state), "the demo is reachable without a role, even for a guest")
        }
    }

    @Test
    fun aGuestSeesNoMessagesGroupAtAll() {
        assertFalse(SettingsGroupIds.Messages in ids(SettingsUiState()), "a guest has no private messages")
        assertFalse(SettingsGroupIds.Messages in ids(SettingsUiState(account = AccountPanel.Loading)), "no session name, no group")
    }

    @Test
    fun theMessagesGroupFollowsTheSessionNotTheAccountsSettings() {
        val loading = member.copy(account = AccountPanel.Loading)
        val failed = member.copy(account = AccountPanel.Failed(FeedError.Network))
        for (state in listOf(loading, failed)) {
            val groups = ids(state)
            assertTrue(SettingsGroupIds.Messages in groups, "a member has the group while the account's settings load or fail")
            assertEquals(groups.indexOf(SettingsGroupIds.Tinder) - 1, groups.indexOf(SettingsGroupIds.Messages), "it sits right above the deck's group")
            assertEquals(groups.indexOf(SettingsGroupIds.Tinder) + 1, groups.indexOf(SettingsGroupIds.HejtoStats), "HejtoStats sits right under the deck's group")
        }
    }

    @Test
    fun whileTheAccountLoadsOrFailsTheAccountGroupStandsInForContentAndNotifications() {
        val loading = member.copy(account = AccountPanel.Loading)
        val failed = member.copy(account = AccountPanel.Failed(FeedError.Network))
        for (state in listOf(loading, failed)) {
            assertEquals(
                listOf(
                    SettingsGroupIds.Appearance, SettingsGroupIds.Behaviour, SettingsGroupIds.Privacy, SettingsGroupIds.HejtoAccount, SettingsGroupIds.Messages,
                    SettingsGroupIds.Tinder, SettingsGroupIds.HejtoStats, SettingsGroupIds.CommandCenter, SettingsGroupIds.Account, SettingsGroupIds.About,
                ),
                ids(state),
            )
        }
    }

    @Test
    fun everyGroupHasItsOwnIdAndItsOwnTitle() {
        for (state in listOf(SettingsUiState(), member)) {
            val groups = settingsGroups(SettingsGroupScope(state, version, SettingsActions()))
            assertEquals(groups.size, groups.map { it.id }.toSet().size, "two groups share an id")
            assertEquals(groups.size, groups.map { it.titleRes }.toSet().size, "two groups share a title")
        }
    }

    @Test
    fun onlyTheAppearanceGroupPinsAPreviewAtItsTop() {
        val groups = settingsGroups(SettingsGroupScope(member, version, SettingsActions()))
        for (group in groups) {
            if (group.id == SettingsGroupIds.Appearance) assertNotNull(group.pinnedPreview) else assertNull(group.pinnedPreview, group.id)
        }
    }

    @Test
    fun theLookCannotGrowAGroupOfMoreThanThreeSegments() {

        val sizes = mapOf(
            "theme" to ThemeChoice.entries.size,
            "interface size" to InterfaceSizeChoice.entries.size,
            "card density" to CardDensity.entries.size,
            "corner style" to CornerStyle.entries.size,
            "avatar shape" to AvatarShape.entries.size,
            "banner source" to BannerSource.entries.size,
        )
        for ((name, count) in sizes) assertTrue(count in 2..SegmentedMaxOptions, "$name has $count options")
    }

    @Test
    fun noGroupOfRadioRowsIsLeftOnTheScreenOnlyDialogsUseThem() {
        val dir = File(checkNotNull(System.getProperty("user.dir")), "src/main/kotlin/pl/hejtownik/android/ui/settings")
        val users = dir.walkTopDown().filter { it.extension == "kt" && "HejtoRadioGroup" in it.readText() }.map { it.name }.toList()
        assertEquals(emptyList(), users, "choices of two or three options are segmented, longer lists open a dialog (HejtoChoiceDialog)")
        assertFalse(dir.walkTopDown().none { it.extension == "kt" })
    }
}
