package pl.hejtownik.android.ui.settings

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PrivacyGroupTest {
    private val appDir = File(checkNotNull(System.getProperty("user.dir")))
    private val strings = File(appDir, "src/main/res/values/strings.xml").readText()
    private fun text(name: String) = checkNotNull(Regex("""<string name="$name">([^<]*)</string>""").find(strings)?.groupValues?.get(1)) { "$name missing" }

    @Test
    fun theSignalsAreExplainedAsSomethingASiteMayIgnore() {
        val note = text("settings_privacy_signals_note")
        assertTrue("Sec-GPC" in note && "DNT" in note, note)
        assertTrue("zignorować" in note, "a signal sites may ignore: $note")
    }

    @Test
    fun theThreeEmbedChoicesAreNamedAsAsked() {
        assertEquals("Pytaj przed odtworzeniem", text("settings_privacy_embeds_ask"))
        assertEquals("Zawsze odtwarzaj", text("settings_privacy_embeds_always"))
        assertEquals("Nigdy", text("settings_privacy_embeds_never"))
        assertEquals("Osadzenia z zewnątrz", text("settings_privacy_embeds"))
    }

    @Test
    fun theInfoCardSaysWhatTheAppDoesAndDoesNotDo() {
        val card = text("settings_privacy_card_not")
        assertTrue("reklam" in card && "analityczn" in card, card)
        assertFalse(text("settings_privacy_card_does").isBlank())
    }

    @Test
    fun theGroupIsCollapsibleAndSearchableLikeTheOthers() {
        val source = File(appDir, "src/main/kotlin/pl/hejtownik/android/ui/settings/PrivacyGroup.kt").readText()
        assertTrue("id = SettingsGroupIds.Privacy" in source)
        assertTrue("collapsible = true" in source)
        assertTrue("R.string.settings_section_tracking" in source)
        assertEquals("Prywatność i śledzenie", text("settings_section_tracking"))
    }
}
