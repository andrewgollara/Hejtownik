package pl.hejtownik.android.nav

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.R
import kotlin.test.Test
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class MainDrawerLabelsTest {

    private val context: Application get() = ApplicationProvider.getApplicationContext()

    @Test
    fun theDrawerEntryForTheAboutScreenIsCalledOAplikacji() {
        val about = drawerPinnedSection.entries.single { it.target == DrawerTarget.About }
        assertEquals("O aplikacji", context.getString(about.label))
    }

    @Test
    fun theSettingsRowThatOpensItHasItsOwnLabel() {
        assertEquals("Wersja i informacje", context.getString(R.string.settings_about_row))
    }
}
