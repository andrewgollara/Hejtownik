package pl.hejtownik.designsystem.component

import pl.hejtownik.designsystem.R
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PostKindLabelTest {

    private val strings: Map<String, String> = run {
        val file = File(checkNotNull(System.getProperty("user.dir")), "src/main/res/values/strings.xml")
        check(file.isFile) { "expected android/designsystem as the working directory, got ${file.path}" }
        Regex("""<string name="([^"]+)">([^<]*)</string>""").findAll(file.readText()).associate { it.groupValues[1] to it.groupValues[2] }
    }

    @Test
    fun aDiscussionNeedsNoLabelAndEveryOtherKindHasOne() {
        assertNull(PostCardKind.Discussion.labelRes())
        assertEquals(R.string.ds_kind_link, PostCardKind.Link.labelRes())
        assertEquals(R.string.ds_kind_offer, PostCardKind.Offer.labelRes())
        assertEquals(R.string.ds_kind_article, PostCardKind.Article.labelRes())
        for (kind in PostCardKind.entries - PostCardKind.Discussion) assertNotNull(kind.labelRes(), "$kind needs a label")
    }

    @Test
    fun theLabelsAreThePolishWordsOfHejto() {
        assertEquals("Znalezisko", strings["ds_kind_link"])
        assertEquals("Oferta", strings["ds_kind_offer"])
        assertEquals("Artykuł", strings["ds_kind_article"])
    }

    @Test
    fun theSpokenFormNamesTheTypeOfThePostAndTakesTheLabelAsText() {
        val spoken = assertNotNull(strings["ds_kind_description"])
        assertTrue("%1\$s" in spoken && "%d" !in spoken, spoken)
        assertTrue(spoken.startsWith("Typ wpisu"), spoken)
    }
}
