package pl.hejtownik.android.ui.settings

import pl.hejtownik.android.R
import pl.hejtownik.android.settings.MessageTextMode
import pl.hejtownik.android.settings.PollInterval
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MessagingSettingsTextsTest {

    private val appDir = File(checkNotNull(System.getProperty("user.dir")))
    private val strings: String = File(appDir, "src/main/res/values/strings.xml").readText()

    private fun text(name: String): String =
        checkNotNull(Regex("""<string name="$name">([^<]*)</string>""").find(strings)?.groupValues?.get(1)) { "$name is not defined" }

    @Test
    fun theThreeModesAreAllShownInTheOrderOfTheControlAndEachHasItsOwnNameAndLine() {
        assertEquals(setOf(MessageTextMode.Always, MessageTextMode.HiddenOnLockScreen, MessageTextMode.Never), TextModeChoices.toSet())
        assertEquals(3, TextModeChoices.size)
        assertTrue(TextModeChoices.size <= SegmentedMaxOptions, "three segments fit; a fourth mode needs another control")
        assertEquals(3, TextModeChoices.map { it.labelRes }.toSet().size)
        assertEquals(3, TextModeChoices.map { it.lineRes }.toSet().size)
        assertEquals(3, TextModeChoices.map { it.captionRes }.toSet().size)
        assertEquals(MessageTextMode.entries.toSet(), TextModeChoices.toSet(), "no mode is left off the screen")
    }

    @Test
    fun theSegmentNamesAreShortEnoughToStayOnOneLineAtTheLargestSystemFont() {

        for (mode in TextModeChoices) {
            val name = text(resourceName(mode.labelRes))
            assertTrue(name.length <= 5, "'$name' is too long for a segment")
            assertTrue(" " !in name, "'$name': one word per segment")
        }
    }

    private fun resourceName(id: Int): String =
        R.string::class.java.fields.first { it.getInt(null) == id }.name

    private val group: String = File(appDir, "src/main/kotlin/pl/hejtownik/android/ui/settings/MessagesGroup.kt").readText()

    @Test
    fun theDependentRowsAreOneDisabledNodeForTalkBack() {

        val wrapper = group.substringAfter("private fun Dependent(").substringBefore("\n}\n")
        assertTrue(Regex("""semantics\(mergeDescendants = true\)\s*\{\s*disabled\(\)\s*\}""").containsMatchIn(wrapper), "the disabled flag is on a merged node: $wrapper")
        assertFalse(Regex("""semantics\s*\{[^}]*disabled\(\)""").containsMatchIn(wrapper), "a bare semantics { disabled() } does nothing for the texts inside")
    }

    @Test
    fun theTextModeIsNeverWrappedInADimmedRowAndOnlyTheMessagesSwitchSaysWhyItIsOff() {
        val textMode = group.substringAfter("// --- Treść w powiadomieniu").substringBefore("// --- Dymki")
        assertFalse("Dependent(" in textMode, "the text mode stays open before any consent")
        assertEquals(1, Regex("""MessagingAccess\.NoAccess -> R\.string\.messages_problem_no_access""").findAll(group).count(), "only the messages switch says why a refused account is off (backlog 72)")
        val repliesRow = group.substringAfter("settings_messages_replies)").substringBefore("settings_messages_followed")
        assertFalse("NoAccess" in repliesRow || "unchecked" in repliesRow, "the replies row never talks about the messages verdict: $repliesRow")
        assertTrue("settings_messages_unchecked_hint" in group && "settings_messages_unchecked_note" in group)
        val note = text("settings_messages_unchecked_note")
        assertTrue("Sprawdź teraz" in note, note)
        assertTrue("co najmniej" in text("settings_messages_check_unread_many"))
    }

    @Test
    fun theHiddenModeLineIsConditionalOnThePhoneHidingSensitiveContent() {
        val line = text("settings_messages_text_hidden_line")
        assertTrue("jeśli telefon ukrywa wrażliwe treści" in line, "the lock screen hides the text only where the phone is set to: $line")
        assertFalse(Regex("""(?i)zawsze ukryt|nigdy nie poka|gwarantuj""").containsMatchIn(line), "no unconditional promise: $line")
    }

    @Test
    fun theCaveatNamesTheListenersAndTheHistoryAndSaysOnlyNeverAvoidsThem() {
        val caveat = text("settings_messages_text_caveat")
        assertTrue("Historia powiadomień" in caveat, caveat)
        assertTrue("dostępem do powiadomień" in caveat, caveat)
        assertTrue("poza „Nigdy”" in caveat, "only the 'Nigdy' mode avoids them: $caveat")
    }

    @Test
    fun theLineOfTheAlwaysModeDoesNotPromiseThePrivacyOfTheOthers() {
        assertTrue("także na ekranie blokady" in text("settings_messages_text_always_line"))
        assertTrue("nigdy treści" in text("settings_messages_text_never_line"))
    }

    @Test
    fun everyIntervalHasANameAndTheNoteIsHonestAboutTheDelay() {
        assertEquals(PollInterval.entries.size, PollInterval.entries.map { it.labelRes }.toSet().size)
        assertEquals(listOf(15, 30, 60, 120), PollInterval.entries.map { it.minutes })
        assertTrue("15 minut" in text("settings_messages_interval_row_note"), "the minimum is stated")
        assertTrue("baterii" in text("settings_messages_interval_row_note"), "the battery cost is stated")
        assertTrue("później" in text("settings_messages_interval_note"), "the delay is stated")
        assertTrue(R.string.settings_messages_interval_15 != 0)
    }

    @Test
    fun theConsentIsExplainedBeforeAnySwitchIsTurnedAndThePermissionIsNamed() {
        val note = text("settings_messages_rationale_note")
        assertTrue("z opóźnieniem" in note, note)
        assertTrue("Androidzie 13" in note && "zgodę na powiadomienia" in note, note)
    }

    @Test
    fun theSystemOffWordingIsTheOneTheSpecAsksFor() {
        assertEquals("Wyłączone w ustawieniach systemu", text("settings_messages_system_off"))
        assertEquals("Dymki są wyłączone w systemie", text("bubble_offer_system_off"))
    }

    @Test
    fun theClearActionNamesWhatGoesAndWhatStays() {
        assertEquals("Wyczyść dane wiadomości na tym telefonie", text("settings_messages_clear"))
        val body = text("settings_messages_clear_body")
        for (word in listOf("powiadomienia", "skróty", "szkice", "stan")) assertTrue(word in body, "'$word' missing: $body")
        assertTrue("ustawienia zostają" in body.lowercase(), body)
        assertEquals("Sprawdź teraz", text("settings_messages_check"))
    }

    @Test
    fun theMessagesStringsAreAllPolishAndLfAndHoldNoRawQuoteOrPlaceholderSlip() {
        val names = Regex("""<string name="(settings_messages_[a-z0-9_]+|settings_section_messages)">""").findAll(strings).map { it.groupValues[1] }.toList()
        assertTrue(names.size > 50, "the group's strings were not read: ${names.size}")
        for (name in names) {
            val value = text(name)
            assertFalse(value.contains('"') || value.contains("'"), "$name: a straight quote in a string breaks aapt: $value")
            assertTrue(value.any { it.isLetter() }, "$name is empty of words")
        }
        assertFalse(strings.contains('\r'), "strings.xml is LF (.gitattributes)")
    }

    @Test
    fun theGroupAndItsPickerNeverWriteALiteralText() {
        for (name in listOf("MessagesGroup.kt", "QuietHoursPicker.kt", "MessagingSettingsTexts.kt")) {
            val code = File(appDir, "src/main/kotlin/pl/hejtownik/android/ui/settings/$name").readText()
            assertFalse(Regex("""\bText\(\s*(text\s*=\s*)?"""").containsMatchIn(code), "$name: user-visible text lives in strings.xml")
        }
    }
}
