package pl.hejtownik.android.stats

import android.app.Application
import android.content.Intent
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.designsystem.markdown.CUSTOM_TAB_SESSION_EXTRA
import pl.hejtownik.designsystem.markdown.customTabIntent
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class CustomTabIntentTest {

    @Test
    fun itIsAViewOfThatAddressWithTheCustomTabSessionExtraAndNothingElseToTheBrowser() {
        val intent = customTabIntent("https://hejtostats.pl/b%C4%99bensmalcu/add_custom")
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("https://hejtostats.pl/b%C4%99bensmalcu/add_custom", intent.data.toString())
        assertTrue(intent.hasExtra(CUSTOM_TAB_SESSION_EXTRA), "the extra that makes a browser show a tab")
        assertNull(intent.extras?.getBinder(CUSTOM_TAB_SESSION_EXTRA), "no session: a one-off tab")
        assertNull(intent.`package`, "any browser the person chose")
        assertNull(intent.component)
        assertEquals(setOf(Intent.CATEGORY_BROWSABLE), intent.categories)
    }

    @Test
    fun theExtraIsTheOneTheLibraryUses() {
        assertEquals("android.support.customtabs.extra.SESSION", CUSTOM_TAB_SESSION_EXTRA)
    }
}
