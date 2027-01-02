package pl.hejtownik.android.share

import android.app.Application
import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.text.SpannableString
import android.text.style.URLSpan
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.core.share.SharedPost
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class SharedTextIntentTest {

    private fun send(text: CharSequence? = "Ala ma kota", subject: String? = null, type: String? = "text/plain", action: String = Intent.ACTION_SEND): Intent =
        Intent(action).apply {
            this.type = type
            if (text != null) putExtra(Intent.EXTRA_TEXT, text)
            if (subject != null) putExtra(Intent.EXTRA_SUBJECT, subject)
        }

    @Test
    fun aSharedSentenceIsTheTextOfANewPost() {
        val post = takeSharedPost(send("Ala ma kota"))
        assertIs<SharedPost.Text>(post)
        assertEquals("Ala ma kota", post.text)
    }

    @Test
    fun aSharedAddressWithASubjectIsALinkPost() {
        val post = takeSharedPost(send("https://example.org/a", subject = "Tytuł strony"))
        assertIs<SharedPost.Link>(post)
        assertEquals("https://example.org/a", post.link)
        assertEquals("Tytuł strony", post.title)
    }

    @Test
    fun aStyledTextIsReadAsPlainCharacters() {
        val styled = SpannableString("https://example.org/a").apply { setSpan(URLSpan("javascript:alert(1)"), 0, length, 0) }
        val post = takeSharedPost(send(styled))
        assertIs<SharedPost.Link>(post)
        assertEquals("https://example.org/a", post.link)
    }

    @Test
    fun anythingButASendOfPlainTextIsIgnored() {
        assertNull(takeSharedPost(null))
        assertNull(takeSharedPost(send(action = Intent.ACTION_VIEW)))
        assertNull(takeSharedPost(send(action = "android.intent.action.SEND_MULTIPLE")))
        assertNull(takeSharedPost(send(action = Intent.ACTION_MAIN)))
        assertNull(takeSharedPost(send(type = "image/png")))
        assertNull(takeSharedPost(send(type = "text/html")))
        assertNull(takeSharedPost(send(type = "text/*")))
        assertNull(takeSharedPost(send(type = null)))
    }

    @Test
    fun aSendWithoutTextIsIgnored() {
        assertNull(takeSharedPost(send(text = null, subject = "Tytuł")))
        assertNull(takeSharedPost(send(text = "  ")))
    }

    @Test
    fun anExtraOfAnotherTypeIsIgnoredNotCrashedOn() {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, 42)
        }
        assertNull(takeSharedPost(intent))
    }

    @Test
    fun aStreamIsNeverReadOrFollowed() {
        val stream = Uri.parse("content://other.app/file/1")
        val withText = send("Tylko tekst").apply { putExtra(Intent.EXTRA_STREAM, stream) }
        val post = takeSharedPost(withText)
        assertIs<SharedPost.Text>(post)
        assertEquals("Tylko tekst", post.text)
        val streamOnly = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, stream)
        }
        assertNull(takeSharedPost(streamOnly))
    }

    @Test
    fun aClipWithAnAddressIsNeverReadOrFollowed() {
        val clipOnly = send(text = null).apply { clipData = ClipData.newRawUri("a", Uri.parse("content://other.app/file/1")) }
        assertNull(takeSharedPost(clipOnly))
        val clipAndText = send("Tekst").apply { clipData = ClipData.newPlainText("a", "inny tekst") }
        val post = takeSharedPost(clipAndText)
        assertIs<SharedPost.Text>(post)
        assertEquals("Tekst", post.text)
    }

    @Test
    fun theDataOfTheIntentIsNeverRead() {
        val intent = send("Tekst").apply { setDataAndType(Uri.parse("https://example.org/"), "text/plain") }
        val post = takeSharedPost(intent)
        assertIs<SharedPost.Text>(post)
        assertEquals("Tekst", post.text)
    }

    @Test
    fun anIntentIsConsumedOnce() {
        val intent = send("Ala ma kota")
        assertIs<SharedPost.Text>(takeSharedPost(intent))
        assertNull(takeSharedPost(intent), "a rotation or a second delivery of the same intent shares nothing again")
        assertNull(intent.getCharSequenceExtra(Intent.EXTRA_TEXT), "the text does not stay in the intent")
    }

    @Test
    fun anIntentReplayedFromTheRecentsListSharesNothing() {
        val intent = send("Ala ma kota").apply { addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) }
        assertNull(takeSharedPost(intent))
    }
}
