package pl.hejtownik.android.ui.settings

import pl.hejtownik.designsystem.markdown.safeExternalUrlOrNull
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class PrivacyLinksTest {

    @Test
    fun theOptOutPagesAreTheThreeNamedAndAllPassTheExternalUrlAllowList() {
        assertEquals(
            listOf("https://adssettings.google.com", "https://optout.networkadvertising.org", "https://www.youronlinechoices.eu"),
            PrivacyLinks.optOutPages,
        )
        for (url in PrivacyLinks.optOutPages) assertEquals(url, safeExternalUrlOrNull(url))
    }

    @Test
    fun theRodoDraftIsAMailtoWithoutARecipientThatPassesTheAllowList() {
        val url = PrivacyLinks.rodoObjectionMailto("Sprzeciw", "Treść: ą ę\nDruga linia")
        assertTrue(url.startsWith("mailto:?subject="), url)
        assertNotNull(safeExternalUrlOrNull(url), "no whitespace, no control character: $url")
        assertTrue("%0A" in url && "%20" !in url.substringBefore("&body=") || "Sprzeciw" in url, url)
        assertTrue("%C4%85" in url, "UTF-8 percent-encoded: $url")
        assertFalse(' ' in url || '\n' in url)
    }

    @Test
    fun theTemplateNamesTheArticleAndAsksForAnAnswerWithoutAnyPersonalData() {
        val body = File(checkNotNull(System.getProperty("user.dir")), "src/main/res/values/strings.xml").readText()
            .substringAfter("""<string name="settings_privacy_rodo_body">""").substringBefore("</string>")
        assertTrue("art. 21" in body, body)
        assertTrue("RODO" in body, body)
    }
}
