package pl.hejtownik.android.watch

import android.app.Application
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.ui.watch.withoutPersonalizedLearning
import java.lang.reflect.Proxy
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertSame

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class WatchKeyboardTest {
    private val connection = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(InputConnection::class.java)) { _, _, _ -> null } as InputConnection

    private fun request(set: (EditorInfo) -> Unit = {}) = object : PlatformTextInputMethodRequest {
        override fun createInputConnection(outAttrs: EditorInfo): InputConnection {
            set(outAttrs)
            return connection
        }
    }

    @Test
    fun theKeyboardIsStartedWithTheNoPersonalizedLearningFlag() {
        val info = EditorInfo()
        withoutPersonalizedLearning(request()).createInputConnection(info)
        assertNotEquals(0, info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
    }

    @Test
    fun theOptionsTheFieldSetAreKeptAndTheOriginalConnectionIsUsed() {
        val info = EditorInfo()
        val wrapped = withoutPersonalizedLearning(request { it.imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI })
        assertSame(connection, wrapped.createInputConnection(info))
        assertEquals(EditorInfo.IME_ACTION_DONE, info.imeOptions and EditorInfo.IME_MASK_ACTION)
        assertNotEquals(0, info.imeOptions and EditorInfo.IME_FLAG_NO_EXTRACT_UI)
        assertNotEquals(0, info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
    }

    @Test
    fun theFlagIsSetEvenWhenTheFieldWroteItsOptionsAfterwards() {
        val info = EditorInfo()
        withoutPersonalizedLearning(request { it.imeOptions = 0 }).createInputConnection(info)
        assertNotEquals(0, info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
    }
}
