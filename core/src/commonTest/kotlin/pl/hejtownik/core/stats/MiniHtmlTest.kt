package pl.hejtownik.core.stats

import kotlin.test.Test
import kotlinx.coroutines.CancellationException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MiniHtmlTest {

    @Test
    fun buildsATreeAndFindsElementsByTagAndClass() {
        val root = MiniHtml.parse("<div class='a b'><p id=x>Hi <b>there</b></p><p>Second</p></div>")
        val div = assertNotNull(root.find { it.tag == "div" })
        assertTrue(div.hasClass("a") && div.hasClass("b") && !div.hasClass("c"))
        assertEquals(2, root.findAll("p").size)
        assertEquals("x", root.findAll("p").first().attr("id"))
        assertEquals("Hi there", root.findAll("p").first().text())
    }

    @Test
    fun voidElementsAndSelfClosingTagsNeverSwallowTheirSiblings() {
        val root = MiniHtml.parse("<div><img src=a.png><br><canvas data-x=1 /><span>after</span></div><p>next</p>")
        val div = assertNotNull(root.find { it.tag == "div" })
        assertEquals(listOf("img", "br", "canvas", "span"), div.elementChildren().map { it.tag })
        assertEquals("next", root.findAll("p").single().text())
    }

    @Test
    fun decodesEntitiesInTextAndAttributesAndTurnsNbspIntoASpace() {
        val root = MiniHtml.parse("<a title=\"a &amp; b &quot;q&quot;\">1&nbsp;528 &mdash; &#8212; &#x41; &unknown; &lt;</a>")
        val a = root.findAll("a").single()
        assertEquals("a & b \"q\"", a.attr("title"))
        assertEquals("1 528 \u2014 \u2014 A &unknown; <", a.text())
    }

    @Test
    fun scriptAndStyleContentIsRawTextNotMarkup() {
        val root = MiniHtml.parse("<script data-json=\"x\">[{\"a\":\"<b>\"}]</script><p>ok</p><style>p > b {}</style>")
        val script = root.findAll("script").single()
        assertEquals("[{\"a\":\"<b>\"}]", script.rawText())
        assertEquals(0, root.findAll("b").size)
        assertEquals("ok", root.findAll("p").single().text())
    }

    @Test
    fun scriptAndStyleTextIsNotPartOfAnElementsVisibleText() {
        val root = MiniHtml.parse("<div>a<script>var x = 1;</script>b</div>")
        assertEquals("ab", root.findAll("div").single().text())
    }

    @Test
    fun commentsAndDoctypeAreSkippedAndAnUnterminatedCommentEndsTheInput() {
        val root = MiniHtml.parse("<!DOCTYPE html><!-- <p>no</p> --><p>yes</p><!-- never closed <p>no</p>")
        assertEquals(listOf("yes"), root.findAll("p").map { it.text() })
    }

    @Test
    fun aStrayEndTagIsIgnoredAndAnEndTagClosesWhatIsStillOpenInsideIt() {
        val root = MiniHtml.parse("</span><div><b>bold<i>it</div><p>after</p>")
        val div = assertNotNull(root.find { it.tag == "div" })
        assertEquals("boldit", div.text())

        assertNull(div.find { it.tag == "p" })
        assertEquals(1, root.findAll("p").size)
    }

    @Test
    fun tableCellsAndRowsCloseTheirOmittedPredecessors() {
        val root = MiniHtml.parse("<table><tr><td>1<td>2<tr><td>3<td>4</table>")
        val rows = root.findAll("tr")
        assertEquals(2, rows.size)
        assertEquals(listOf("1", "2"), rows[0].findAll("td").map { it.text() })
        assertEquals(listOf("3", "4"), rows[1].findAll("td").map { it.text() })
    }

    @Test
    fun whitespaceIsCollapsedAndBrBecomesASpace() {
        val root = MiniHtml.parse("<p>\n\t a   b<br>c \n</p>")
        assertEquals("a b c", root.findAll("p").single().text())
    }

    @Test
    fun iconElementsAreLeftOutOfVisibleTextButReadableByTheirOwnText() {
        val root = MiniHtml.parse("<p><b class=\"material-symbols-rounded has-text-danger\">trending_down</b> 12 km</p>")
        val p = root.findAll("p").single()
        assertEquals("12 km", p.text())
        assertEquals("trending_down", p.findAll("b").single().rawText())
    }

    @Test
    fun attributesTolerateUnquotedValuesDuplicatesAndGarbage() {
        val root = MiniHtml.parse("<a href=stats/user/x class=one class=two disabled data-n='5' =junk \"stray\">t</a>")
        val a = root.findAll("a").single()
        assertEquals("stats/user/x", a.attr("href"))
        assertEquals("one", a.attr("class"))
        assertEquals("", a.attr("disabled"))
        assertEquals("5", a.attr("data-n"))
        assertEquals("t", a.text())
    }

    @Test
    fun aLessThanThatStartsNoTagIsText() {
        val root = MiniHtml.parse("<p>1 < 2 and 3 <4</p>")
        assertEquals("1 < 2 and 3 <4", root.findAll("p").single().text())
    }

    @Test
    fun hugeNestingDoesNotOverflowTheStackAndStopsAtTheDepthCap() {
        val html = "<div>".repeat(100_000) + "deep" + "</div>".repeat(100_000)
        val root = MiniHtml.parse(html)
        assertTrue(root.findAll("div").size <= MiniHtml.MAX_ELEMENTS)
        assertTrue(root.depthOfDeepest() <= MiniHtml.MAX_DEPTH + 1)
        root.text()
    }

    @Test
    fun inputOverTheCapIsCutNotRefused() {
        val html = "<p>start</p>" + "x".repeat(MiniHtml.MAX_INPUT_CHARS) + "<p>never seen</p>"
        val root = MiniHtml.parse(html)
        assertEquals(listOf("start"), root.findAll("p").map { it.text() })
    }

    @Test
    fun anUnterminatedTagAtTheEndOfInputDoesNotThrow() {
        MiniHtml.parse("<p>a</p><div class=\"never")
        MiniHtml.parse("<")
        MiniHtml.parse("<script>no end")
        MiniHtml.parse("")
    }

    @Test
    fun aPageOfNothingButAmpersandsIsLinearNotQuadratic() {
        val root = MiniHtml.parse("<p>" + "&".repeat(MiniHtml.MAX_INPUT_CHARS - 10) + "</p>")
        assertEquals(1, root.findAll("p").size)

        MiniHtml.parse("<a title=\"" + "&".repeat(2_000) + "\">" + "&;".repeat(100_000) + "</a>")
        assertEquals("&", MiniHtml.decodeEntities("&amp;"))
        assertEquals("&nope", MiniHtml.decodeEntities("&nope"))
    }

    @Test
    fun visibleTextStopsAfterABoundedWalk() {
        val root = MiniHtml.parse("<div>" + "x".repeat(1_000_000) + "</div>")
        assertTrue(root.findAll("div").single().text().length <= 8_192 + 1)
    }

    @Test
    fun aWalkOverMillionsOfEmptyChildrenCostsABoundedNumberOfSteps() {
        val root = MiniHtml.parse("<div>" + "<i></i>".repeat(90_000) + "</div>")
        val div = root.findAll("div").single()
        val before = root.budget.steps
        assertEquals("", div.text())
        assertEquals("", div.rawText())
        assertTrue(root.budget.steps - before <= 2 * 4_100, "steps: ${root.budget.steps - before}")

        div.ownText()
        val firstSteps = root.budget.steps
        assertNotNull(div.find { it.tag == "i" })
        assertTrue(root.budget.steps - firstSteps <= 3)
    }

    @Test
    fun theWorkOfOnePageIsBudgetedAcrossAllItsWalks() {
        val root = MiniHtml.parse("<ul>" + "<li>x</li>".repeat(10_000) + "</ul>")
        assertFailsWith<ParseBudgetExceeded> { repeat(1_000) { root.descendants().count() } }
    }

    @Test
    fun readingStopsWhenTheCallerSaysSo() {
        assertFailsWith<CancellationException> { MiniHtml.parse("<p>x</p>".repeat(5_000), stop = { true }) }
        val root = MiniHtml.parse("<p>x</p>".repeat(5_000))
        assertTrue(root.findAll("p").size == 5_000)
        var stopNow = false
        val walked = MiniHtml.parse("<ul>" + "<li>x</li>".repeat(5_000) + "</ul>", stop = { stopNow })
        stopNow = true
        assertFailsWith<CancellationException> { repeat(100) { walked.descendants().count() } }
    }

    @Test
    fun outermostDoesNotDescendIntoMatches() {
        val html = "<div class=a>".repeat(200) + "x" + "</div>".repeat(200) + "<div class=a>y</div>"
        val root = MiniHtml.parse(html)
        assertEquals(2, root.outermost { it.hasClass("a") }.count())
    }

    @Test
    fun tagNamesAreCaseInsensitive() {
        val root = MiniHtml.parse("<TABLE><TR><TD>x</TD></TR></TABLE>")
        assertEquals("x", root.findAll("td").single().text())
    }
}
