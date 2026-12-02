package pl.hejtownik.android.feed

import pl.hejtownik.android.R
import pl.hejtownik.android.ui.feed.TypeFilterLabels
import pl.hejtownik.core.model.PostType
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FeedTypeFilterTest {

    private val strings: String
        get() {

            val file = File(checkNotNull(System.getProperty("user.dir")), "src/main/res/values/strings.xml")
            check(file.isFile) { "expected ${file.path}" }
            return file.readText()
        }

    private fun stringValue(name: String): String? =
        Regex("""<string name="$name">([^<]*)</string>""").find(strings)?.groupValues?.get(1)

    @Test
    fun everyChoiceAsksForItsOwnPostTypeAndAllAsksForNone() {
        assertEquals(emptyList(), FeedTypeFilter.All.types)
        assertEquals(listOf(PostType.Discussion), FeedTypeFilter.Discussion.types)
        assertEquals(listOf(PostType.Link), FeedTypeFilter.Link.types, "znaleziska are the type link")
        assertEquals(listOf(PostType.Offer), FeedTypeFilter.Offer.types)
        assertEquals(listOf(PostType.Article), FeedTypeFilter.Article.types)
    }

    @Test
    fun theChoicesAreInTheOrderThePersonSeesThem() {
        assertEquals(
            listOf(FeedTypeFilter.All, FeedTypeFilter.Discussion, FeedTypeFilter.Link, FeedTypeFilter.Offer, FeedTypeFilter.Article),
            FeedTypeFilter.entries,
        )
    }

    @Test
    fun everyChoiceHasALabelThatSaysTheExpectedWord() {
        assertEquals(FeedTypeFilter.entries.toSet(), TypeFilterLabels.keys, "a new choice needs a label")
        val words = mapOf(
            FeedTypeFilter.All to "Wszystko",
            FeedTypeFilter.Discussion to "Dyskusje",
            FeedTypeFilter.Link to "Znaleziska",
            FeedTypeFilter.Offer to "Oferty",
            FeedTypeFilter.Article to "Artykuły",
        )
        for ((filter, word) in words) {
            val resourceName = "feed_type_${filter.name.lowercase()}"
            assertEquals(R.string::class.java.getField(resourceName).getInt(null), TypeFilterLabels.getValue(filter), "$filter uses R.string.$resourceName")
            assertEquals(word, stringValue(resourceName), resourceName)
        }
    }

    @Test
    fun aSavedNameComesBackOnlyWhenItIsStillAChoice() {
        for (filter in FeedTypeFilter.entries) assertEquals(filter, FeedTypeFilter.fromSavedName(filter.name))
        assertNull(FeedTypeFilter.fromSavedName("NoSuchType"))
        assertNull(FeedTypeFilter.fromSavedName(true), "the old boolean news filter is no choice")
        assertNull(FeedTypeFilter.fromSavedName(null))
    }
}
