package pl.hejtownik.android.ui.settings

import pl.hejtownik.android.R
import pl.hejtownik.android.settings.FontSizeChoice
import pl.hejtownik.android.settings.HomeChoice
import pl.hejtownik.android.settings.InterfaceSizeChoice
import pl.hejtownik.android.settings.ThemeChoice
import pl.hejtownik.android.ui.toThemeMode
import pl.hejtownik.core.model.AccountFlag
import pl.hejtownik.core.model.AccountFlagGroup
import pl.hejtownik.core.model.AccountSettings
import pl.hejtownik.core.model.DefaultPostType
import pl.hejtownik.core.model.DefaultSort
import pl.hejtownik.android.settings.BannerSource
import pl.hejtownik.designsystem.theme.AvatarShape
import pl.hejtownik.designsystem.theme.CardDensity
import pl.hejtownik.designsystem.theme.CornerStyle
import pl.hejtownik.designsystem.theme.HejtoPalette
import pl.hejtownik.designsystem.theme.ThemeMode
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SettingsTextsTest {

    private val MaxCaptionLength = 34

    private val MaxNoteLength = 300

    private val strings: String = File(checkNotNull(System.getProperty("user.dir")), "src/main/res/values/strings.xml").readText()

    @Test
    fun everySettingOfTheAccountIsOnTheScreenExactlyOnce() {
        val shown = ContentFlags + AccountNotificationFlags + EmailFlags
        assertEquals(AccountFlag.entries.toSet() - FlagsNotOnScreen, shown.toSet(), "a setting is missing from the screen, or one is drawn that is not a flag")
        assertEquals(AccountFlag.entries.size - FlagsNotOnScreen.size, shown.size, "a setting is drawn twice")
        assertEquals(setOf(AccountFlag.CensorSwearWords, AccountFlag.AutomaticallyRunGifs), FlagsNotOnScreen, "a switch the app cannot honour is not drawn")
    }

    @Test
    fun theWeeklyDigestSwitchIsOffForTapsWhileTheNewsletterIsOffAndNothingElseIs() {
        val noNewsletter = AccountSettings(subscribeNewsletter = false)
        assertTrue(!AccountFlag.SubscribeWeeklyWrapped.isAvailable(noNewsletter))
        assertTrue(AccountFlag.SubscribeWeeklyWrapped.isAvailable(noNewsletter.copy(subscribeNewsletter = true)))
        assertTrue((AccountFlag.entries - AccountFlag.SubscribeWeeklyWrapped).all { it.isAvailable(noNewsletter) })
        assertEquals(AccountFlag.ShowNotificationsBox, AccountNotificationFlags.first(), "the box leads the notifications")
        assertTrue(AccountFlag.SubscribeWeeklyWrapped in EmailFlags, "the digest is under the e-mail group")
    }

    @Test
    fun theGroupsOfTheScreenAreTheGroupsOfTheModel() {
        assertTrue(ContentFlags.all { it.group == AccountFlagGroup.Content })
        assertTrue((AccountNotificationFlags + EmailFlags).all { it.group == AccountFlagGroup.Notifications })
    }

    @Test
    fun everySettingHasItsOwnNameAndNoTwoShareOne() {
        val labels = AccountFlag.entries.map { it.labelRes }
        assertEquals(labels.size, labels.toSet().size)
        val hints = AccountFlag.entries.mapNotNull { it.hintRes }
        assertEquals(hints.size, hints.toSet().size)
        val notes = AccountFlag.entries.mapNotNull { it.noteRes }
        assertEquals(notes.size, notes.toSet().size)
        for (flag in ContentFlags) assertTrue(flag.hintRes != null || flag.noteRes != null, "${flag.name}: a content setting gets a caption or a note")
    }

    @Test
    fun everyChoiceHasANameAndOnlyThePlaceholdersHaveNone() {
        assertEquals(12, SortChoices.size)
        assertEquals(3, PostTypeChoices.size)
        val sortNames = SortChoices.map { checkNotNull(it.labelRes) }
        assertEquals(sortNames.size, sortNames.toSet().size)
        assertNull(DefaultSort.Unknown.labelRes, "an unknown sort is shown as \"Inne\", never as a choice")
        assertNull(DefaultPostType.Unknown.labelRes)
        assertTrue(DefaultSort.Unknown !in SortChoices && DefaultPostType.Unknown !in PostTypeChoices)
        val themeNames = ThemeChoice.entries.map { it.labelRes }
        assertEquals(themeNames.size, themeNames.toSet().size)
        for (names in listOf(HomeChoice.entries.map { it.labelRes }, FontSizeChoice.entries.map { it.labelRes }, InterfaceSizeChoice.entries.map { it.labelRes })) {
            assertEquals(names.size, names.toSet().size, "two choices share a name")
        }
    }

    @Test
    fun everyChoiceOfTheLookHasItsOwnName() {
        for (names in listOf(
            HejtoPalette.entries.map { it.labelRes },
            CardDensity.entries.map { it.labelRes },
            CornerStyle.entries.map { it.labelRes },
            AvatarShape.entries.map { it.labelRes },
            BannerSource.entries.map { it.labelRes },
        )) {
            assertEquals(names.size, names.toSet().size, "two choices share a name")
        }
    }

    @Test
    fun theThemeChoiceMapsToTheDesignSystemsThemeMode() {
        assertEquals(ThemeMode.System, ThemeChoice.System.toThemeMode())
        assertEquals(ThemeMode.Light, ThemeChoice.Light.toThemeMode())
        assertEquals(ThemeMode.Dark, ThemeChoice.Dark.toThemeMode())
    }

    @Test
    fun theCountdownOfTheHiddenGuideHasAllThreePolishFormsAndTakesTheNumberAsText() {
        fun text(name: String) = Regex("""<string name="$name">([^<]*)</string>""").find(strings)?.groupValues?.get(1)
        val forms = listOf("one", "few", "many").map { text("settings_hidden_countdown_$it") }
        for (form in forms) {
            assertNotNull(form)
            assertTrue("%1\$s" in form && "%d" !in form, "the number is text (%1\$s), never %d: $form")
        }

        assertEquals("Jeszcze %1\$s kliknięcie…", forms[0])
        assertEquals("Jeszcze %1\$s kliknięcia…", forms[1])
        assertEquals("Jeszcze %1\$s kliknięć…", forms[2])
    }

    @Test
    fun theLineUnderARowFitsOneLineOfAPhoneAndTheRestIsInItsNote() {
        val texts = Regex("""<string name="(settings_[a-z0-9_]+|about_[a-z0-9_]+)">([^<]*)</string>""").findAll(strings).associate { it.groupValues[1] to it.groupValues[2] }
        val hints = texts.filterKeys { it.endsWith("_hint") }
        assertTrue(hints.size > 15, "the hints were not read: ${hints.size}")
        for ((name, text) in hints) assertTrue(text.length <= MaxCaptionLength, "$name is ${text.length} characters: a caption is one line under a row, the rest goes into a note: $text")
        val notes = texts.filterKeys { it.endsWith("_note") }
        assertTrue(notes.size > 40, "the notes were not read: ${notes.size}")
        for ((name, text) in notes) assertTrue(text.length <= MaxNoteLength, "$name is ${text.length} characters: a note is a few sentences: $text")
        for ((name, text) in texts.filterKeys { it.endsWith("_intro") || it == "settings_guest_body" }) {
            assertTrue(text.length <= 140, "$name is ${text.length} characters: $text")
        }
    }

    @Test
    fun theSettingsStringsAreAllPolishAndTheKeysAreUsed() {
        val names = Regex("""<string name="(settings_[a-z0-9_]+|licences_[a-z0-9_]+|lore_[a-z0-9_]+)">""").findAll(strings).map { it.groupValues[1] }.toList()
        assertTrue(names.size > 60, "the settings strings were not read: ${names.size}")
        assertEquals(names.size, names.toSet().size, "a string is defined twice")

        val sources = File(checkNotNull(System.getProperty("user.dir")), "src/main/kotlin").walkTopDown().filter { it.extension == "kt" }.joinToString("\n") { it.readText() }
        for (name in names) assertTrue("R.string.$name" in sources, "$name is never used")
        assertTrue(R.string.settings_title != 0)
    }
}
