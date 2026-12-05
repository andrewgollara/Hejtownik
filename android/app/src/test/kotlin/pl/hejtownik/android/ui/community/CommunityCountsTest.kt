package pl.hejtownik.android.ui.community

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class CommunityCountsTest {

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    private fun members(n: Int) = app.getString(communityMembersRes(n), n.toString())
    private fun posts(n: Int) = app.getString(communityPostsRes(n), n.toString())

    @Test
    fun membersTakeOneOrTheGenitivePlural() {
        assertEquals("0 członków", members(0))
        assertEquals("1 członek", members(1))
        assertEquals("2 członków", members(2))
        assertEquals("5 członków", members(5))
        assertEquals("12 członków", members(12))
        assertEquals("22 członków", members(22))
    }

    @Test
    fun postsTakeOneFewOrMany() {
        assertEquals("0 wpisów", posts(0))
        assertEquals("1 wpis", posts(1))
        assertEquals("2 wpisy", posts(2))
        assertEquals("5 wpisów", posts(5))
        assertEquals("12 wpisów", posts(12))
        assertEquals("22 wpisy", posts(22))
    }

    @Test
    fun aThousandAndMoreIsWrittenWithTysAndTakesTheManyForm() {
        assertEquals("1 tys. wpisów", app.getString(communityPostsRes(1001), "1 tys."))
        assertEquals("2 tys. członków", app.getString(communityMembersRes(2002), "2 tys."))
    }
}
