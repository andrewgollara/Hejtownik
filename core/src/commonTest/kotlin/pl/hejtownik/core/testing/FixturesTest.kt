package pl.hejtownik.core.testing

import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class FixturesTest {

    @Test
    fun recordedFixtureIsReadableAsUtf8Json() {
        val text = readFixture("posts_page1_limit3.json")
        assertTrue(text.trimStart().startsWith("{"), text.take(40))
        assertTrue("_embedded" in text)
    }

    @Test
    fun missingFixtureFailsWithAHelpfulMessage() {
        val error = assertFailsWith<IllegalStateException> { readFixture("does-not-exist.json") }
        assertTrue("does-not-exist.json" in error.message.orEmpty(), error.message)
    }
}
