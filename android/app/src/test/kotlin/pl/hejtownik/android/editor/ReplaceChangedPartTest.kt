package pl.hejtownik.android.editor

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.text.input.TextFieldState
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalFoundationApi::class)
class ReplaceChangedPartTest {
    private fun change(from: String, to: String): Triple<String, Int, Pair<Int, Int>?> {
        val state = TextFieldState(from)
        var count = 0
        var range: Pair<Int, Int>? = null
        state.edit {
            replaceChangedPart(to)
            count = changes.changeCount
            if (count == 1) range = changes.getOriginalRange(0).let { it.min to it.max }
        }
        return Triple(state.text.toString(), count, range)
    }

    @Test
    fun anInsertionInTheMiddleTouchesOnlyThere() {
        val (text, count, range) = change("- a\nb", "- a\n- b")
        assertEquals("- a\n- b", text)
        assertEquals(1, count)
        assertEquals(4 to 4, range)
    }

    @Test
    fun equalTextChangesNothing() {
        assertEquals(0, change("abc", "abc").second)
    }

    @Test
    fun aReplacementKeepsBothEnds() {
        val (text, count, range) = change("zobacz ten wpis teraz", "zobacz [ten wpis](https://x.example/) teraz")
        assertEquals("zobacz [ten wpis](https://x.example/) teraz", text)
        assertEquals(1, count)
        assertEquals(true, range!!.first >= 7 && range.second <= 15)
    }
}
