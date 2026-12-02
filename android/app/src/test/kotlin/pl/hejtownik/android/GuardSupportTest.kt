package pl.hejtownik.android

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GuardSupportTest {

    @Test
    fun lineAndBlockCommentsAreRemoved() {
        val code = stripKotlinComments("val a = 1 // Intent(\n/* ACTION_SEND */ val b = 2 /* nested /* inner */ still comment */ val c = 3")
        assertFalse("Intent" in code || "ACTION_SEND" in code || "inner" in code || "still" in code, code)
        assertTrue("val a = 1" in code && "val b = 2" in code && "val c = 3" in code, code)
    }

    @Test
    fun aSlashSlashInsideAStringDoesNotHideWhatFollowsIt() {
        val hidden = "val u = \"https://x\"; val v = Intent.ACTION_SEND"
        assertTrue("ACTION_SEND" in stripKotlinComments(hidden), "the old // replace cut the line after the slashes of the URL")
        assertTrue("ACTION_DIAL" in stripKotlinComments("val s = \"//\"; val d = ACTION_DIAL"))
    }

    @Test
    fun aRawStringAndACharacterAreKeptWhole() {
        val code = stripKotlinComments("val r = \"\"\"a // b /* c */ d\"\"\"; val q = '\"'; val x = ACTION_CALL // gone")
        assertTrue("a // b /* c */ d" in code, code)
        assertTrue("ACTION_CALL" in code && "gone" !in code, code)
    }

    @Test
    fun anEscapedQuoteDoesNotEndTheString() {
        val code = stripKotlinComments("val s = \"say \\\"hi\\\" // still a string\"; val t = ACTION_SEND")
        assertTrue("still a string" in code && "ACTION_SEND" in code, code)
    }

    @Test
    fun theLineBreaksSurviveSoLineNumbersAndLineBasedRegexesStillWork() {
        assertEquals(3, stripKotlinComments("a\n/* x\ny */\nb").count { it == '\n' })
    }
}
