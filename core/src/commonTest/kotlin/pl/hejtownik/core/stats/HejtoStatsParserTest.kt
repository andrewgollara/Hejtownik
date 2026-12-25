package pl.hejtownik.core.stats

import pl.hejtownik.core.testing.readFixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HejtoStatsParserTest {

    private fun ranking(name: String = "hejtostats_ranking_month.html", tag: String = "rowerowyrownik") =
        HejtoStatsParser.ranking(readFixture(name), tag)



    @Test
    fun rankingPageHeaderAndRows() {
        val page = assertNotNull(ranking())
        assertEquals("rowerowyrownik", page.tag)
        assertEquals("2026-12", page.periodLabel)
        assertEquals("2026-12-24, 22:15", page.updatedAt)
        assertEquals(listOf("Lp.", "Użytkownik", "Całkowity dystans", "Liczba aktywności", "Średni dystans", "Najdłuższa aktywność"), page.headers)
        assertEquals(listOf("rider_one", "Rider.Two", "rider_three", "rider_four"), page.rows.map { it.user })
        assertEquals(listOf(1, 2, 3, 4), page.rows.map { it.rank })
        assertEquals(listOf("🥇", "🥈", "🥉", null), page.rows.map { it.trophy })
    }

    @Test
    fun rankingRowCellsCarryNumberUnitAndPreviousValue() {
        val row = ranking()!!.rows[0]
        assertEquals("https://cdn.hejto.pl/uploads/users/images/avatars/250x250/00000000000000000000000000000001.png", row.avatarUrl)
        val total = assertNotNull(row.total)
        assertEquals("655 km", total.text)
        assertEquals(655.0, total.number)
        assertEquals("km", total.unit)
        assertEquals(757.0, total.previousNumber)
        assertEquals("757 km w analogicznym okresie miesiąc wcześniej", total.previousText)
        assertEquals(StatTrend.Down, total.trend)
        assertEquals("trending_down", total.icon)
        val count = assertNotNull(row.count)
        assertEquals(20.0, count.number)
        assertNull(count.unit)
        assertEquals(18.0, count.previousNumber)
        assertEquals(StatTrend.Up, count.trend)
        assertEquals(33.0, row.average!!.number)
        assertEquals(108.0, row.longest!!.number)
        assertNull(row.average!!.previousText)
        assertEquals(StatTrend.Unknown, row.average!!.trend)
    }

    @Test
    fun noDataPreviousValueAndAFlatIcon() {
        val row = ranking()!!.rows[1]
        assertEquals(1528.0, row.total!!.number)
        assertEquals("1 528 km", row.total!!.text)
        assertNull(row.total!!.previousText)
        assertNull(row.total!!.previousNumber)
        assertEquals(StatTrend.Up, row.total!!.trend)
        assertEquals(StatTrend.Flat, row.count!!.trend)
        assertEquals("stat_0", row.count!!.icon)
    }

    @Test
    fun anUnknownExtraColumnIsKeptAndDoesNotBreakTheKnownOnes() {
        val row = ranking()!!.rows[2]
        assertEquals(5, row.cells.size)
        assertEquals(12107.0, row.total!!.number)
        assertEquals(9.0, row.longest!!.number)
        assertEquals("a column this parser has never heard of", row.cells[4].text)
        assertNull(row.cells[4].number)
        assertNull(row.avatarUrl)
    }

    @Test
    fun aRowWithMissingColumnsStillParses() {
        val row = ranking()!!.rows[3]
        assertEquals("rider_four", row.user)
        assertEquals(1.0, row.total!!.number)
        assertNull(row.count)
        assertNull(row.average)
        assertNull(row.longest)
    }

    @Test
    fun inlineDataJsonBlocksAreParsedWithMixedTypes() {
        val page = ranking()!!
        assertEquals(3, page.weekStats.size)
        val w1 = page.weekStats[0]
        assertEquals(202601, w1.week)
        assertEquals(2026, w1.year)
        assertEquals(1, w1.weekNumber)
        assertEquals(352.0, w1.total)
        assertEquals(12, w1.activities)
        val w53 = page.weekStats[2]
        assertEquals(202653, w53.week)
        assertEquals(53, w53.weekNumber)
        assertEquals(0.0, w53.total)
        assertEquals(0, w53.activities)
        assertEquals(2, page.monthStats.size)
        assertEquals(MonthStat(month = 1, name = "styczeń", total = 4253.3, activities = 280), page.monthStats[0])
    }

    @Test
    fun menuTagsListEveryTagTheSiteOffersIncludingNewOnes() {
        assertEquals(listOf("rowerowyrownik", "bębensmalcu"), ranking()!!.menuTags)
    }

    @Test
    fun brokenDataJsonIsIgnoredNotFatal() {
        val html = readFixture("hejtostats_ranking_month.html")
            .replace("[{\"week\":202601", "{{{ not json ")
            .replace("\"month\":2,", "\"month\":\"two\",")
        val page = assertNotNull(HejtoStatsParser.ranking(html, "rowerowyrownik"))
        assertEquals(emptyList(), page.weekStats)
        assertEquals(listOf(1), page.monthStats.map { it.month })
        assertEquals(4, page.rows.size)
    }

    @Test
    fun theHomePageForAnUnknownPathIsNotFoundByContent() {

        assertNull(ranking("hejtostats_notfound_home.html", tag = "sztafeta"))
        assertNull(ranking("hejtostats_notfound_home.html", tag = "nowywyzwaniaznikad"))
        assertNotNull(ranking("hejtostats_notfound_home.html", tag = "rowerowyrownik"))
    }

    @Test
    fun aPageWithoutTheSummaryTableIsNotARanking() {
        assertNull(HejtoStatsParser.ranking("<html><body><h1>hi</h1><table><tr><td>x</td></tr></table></body></html>", "rowerowyrownik"))
        assertNull(HejtoStatsParser.ranking("", "rowerowyrownik"))
    }

    @Test
    fun anUnknownTagRankingIsParsedLikeAnyOther() {
        val html = """<table aria-label="Podsumowanie tagu #nowywyzwaniaznikad - 2026-12"><thead><tr><th>Lp.</th><th>Użytkownik</th><th>Razem</th></tr></thead>
            <tbody><tr><td>1.</td><td><a href="stats/user/x_y">x_y</a></td><td><span>3 szt.</span></td></tr></tbody></table>"""
        val page = assertNotNull(HejtoStatsParser.ranking(html, "nowywyzwaniaznikad"))
        assertEquals("x_y", page.rows.single().user)
        assertEquals("szt.", page.rows.single().total!!.unit)
    }

    @Test
    fun anEmptyTableIsAnEmptyPageNotAnError() {
        val html = """<table aria-label="Podsumowanie tagu #rowerowyrownik - 2026-1"><thead><tr><th>Lp.</th></tr></thead><tbody></tbody></table>"""
        val page = assertNotNull(HejtoStatsParser.ranking(html, "rowerowyrownik"))
        assertEquals(emptyList(), page.rows)
        assertEquals("2026-1", page.periodLabel)
    }

    @Test
    fun bebensmalcuCellsKeepAllTheirNumbers() {
        val html = """<table aria-label="Podsumowanie tagu #bębensmalcu - 2026-12"><thead><tr><th>Lp.</th><th>Użytkownik</th><th>Smalec</th><th>Bęben</th><th>Pomiary</th></tr></thead>
            <tbody><tr><td>1.</td><td><a href="stats/user/x">x</a></td><td><span>83,8 kg -&gt; 83,2 kg (-0,6 kg)</span></td><td><span>95,0 cm -&gt; 94,5 cm (-0,5 cm)</span></td><td>3</td></tr></tbody></table>"""
        val page = assertNotNull(HejtoStatsParser.ranking(html, "bębensmalcu"))
        val row = page.rows.single()
        assertEquals(listOf(83.8, 83.2, -0.6), row.cells[0].numbers)
        assertEquals(83.8, row.cells[0].number)
        assertEquals(listOf(95.0, 94.5, -0.5), row.cells[1].numbers)
        assertEquals(3.0, row.cells[2].number)
    }

    @Test
    fun hostileMarkupInACellIsPlainText() {
        val html = """<table aria-label="Podsumowanie tagu #rowerowyrownik - 2026-12"><tbody><tr><td>1.</td>
            <td><a href="stats/user/x">x</a></td><td><span><script>alert(1)</script><img src=x onerror=alert(1)>7 km</span></td></tr></tbody></table>"""
        val row = assertNotNull(HejtoStatsParser.ranking(html, "rowerowyrownik")).rows.single()
        assertEquals("7 km", row.total!!.text)
    }

    @Test
    fun userNamesWithUnsafeCharactersAreRefused() {
        val html = """<table aria-label="Podsumowanie tagu #rowerowyrownik - 2026-12"><tbody>
            <tr><td>1.</td><td><a href="stats/user/ok_user">ok_user</a></td><td>1</td></tr>
            <tr><td>2.</td><td><a href="stats/user/a%2Fb">a/b</a></td><td>1</td></tr>
            <tr><td>3.</td><td><a href="https://evil.example/x">evil</a></td><td>1</td></tr>
            </tbody></table>"""
        val page = assertNotNull(HejtoStatsParser.ranking(html, "rowerowyrownik"))
        assertEquals(listOf("ok_user"), page.rows.map { it.user })
    }

    @Test
    fun avatarOnAnotherHostIsDropped() {
        val html = """<table aria-label="Podsumowanie tagu #rowerowyrownik - 2026-12"><tbody>
            <tr><td>1.</td><td><a href="stats/user/ok_user"><img src="https://evil.example/a.png">ok_user</a></td><td>1</td></tr>
            <tr><td>2.</td><td><a href="stats/user/b_user"><img src="http://cdn.hejto.pl/a.png">b_user</a></td><td>1</td></tr>
            </tbody></table>"""
        val page = assertNotNull(HejtoStatsParser.ranking(html, "rowerowyrownik"))
        assertEquals(listOf(null, null), page.rows.map { it.avatarUrl })
    }

    @Test
    fun oversizedCellTextIsCut() {
        val html = """<table aria-label="Podsumowanie tagu #rowerowyrownik - 2026-12"><tbody>
            <tr><td>1.</td><td><a href="stats/user/ok_user">x</a></td><td>${"7".repeat(5000)}</td></tr></tbody></table>"""
        val cell = assertNotNull(HejtoStatsParser.ranking(html, "rowerowyrownik")).rows.single().total!!
        assertTrue(cell.text.length <= HejtoStatsParser.MAX_TEXT)
    }

    @Test
    fun controlAndBidiCharactersAreStrippedFromFreeText() {
        val html = """<table aria-label="Podsumowanie tagu #rowerowyrownik - 2026-12"><tbody>
            <tr><td>1.<span class="trophy">${"\u001B"}🥇</span></td><td><a href="stats/user/ok_user">x</a></td><td><span>5${"\u202E"} km${"\u0085"}</span></td></tr></tbody></table>"""
        val row = assertNotNull(HejtoStatsParser.ranking(html, "rowerowyrownik")).rows.single()
        assertEquals("5 km", row.total!!.text.replace("\u202E", ""))
        assertTrue(row.total!!.text.none { it == '\u202E' || it == '\u0085' })
        assertTrue(row.trophy!!.none { it.code < 0x20 })
        val named = readFixture("hejtostats_latest_achievements.html").replace("Dokumentalista", "Doku\u202Ementalista\u0007")
        assertEquals("Dokumentalista", HejtoStatsParser.latestAchievements(named)!![0].name)
    }

    @Test
    fun aHugeNestedSpanInAnAchievementIsCutNotWalkedWholesale() {
        val deep = "<span>".repeat(200) + "x".repeat(500_000) + "</span>".repeat(200)
        val html = """<table aria-label="Ostatnie osiągnięcia"><tbody><tr><td><div class="achievement-item"><div class="achievement-info">
            <a href="stats/achievements/u_1">u_1</a><p class="achievement-desc"><span class="tag">#t</span><span><b>N</b></span></p>$deep</div></div></td></tr></tbody></table>"""
        assertEquals(1, HejtoStatsParser.latestAchievements(html)!!.size)
    }

    @Test
    fun nestedAndEndlessAchievementItemsCostABoundedAmount() {
        val item = """<div class="achievement-item"><div class="achievement-info"><a href="stats/achievements/u_1">u_1</a><p class="achievement-desc"><span class="tag">#t</span><span><b>N</b></span></p>"""
        val nested = item.repeat(200) + "</div></div>".repeat(200)
        val html = """<table aria-label="Ostatnie osiągnięcia"><tbody><tr><td>$nested</td></tr></tbody></table>"""
        assertEquals(1, HejtoStatsParser.latestAchievements(html)!!.size)
        val spans = """<table aria-label="Ostatnie osiągnięcia"><tbody><tr><td><div class="achievement-item"><div class="achievement-info"><a href="stats/achievements/u_1">u_1</a><p class="achievement-desc"><span class="tag">#t</span><span><b>N</b></span></p>${"<span>1 + 2 = 3</span>".repeat(50_000)}</div></div></td></tr></tbody></table>"""
        assertEquals(1, HejtoStatsParser.latestAchievements(spans)!!.size)
    }

    @Test
    fun aRankingOfHundredsOfThousandsOfUselessRowsIsEmptyNotSlow() {
        val html = """<table aria-label="Podsumowanie tagu #rowerowyrownik - 2026-12"><tbody>${"<tr><td>x</td></tr>".repeat(100_000)}</tbody></table>"""
        assertEquals(emptyList(), HejtoStatsParser.ranking(html, "rowerowyrownik")!!.rows)
    }



    @Test
    fun userPageBlocksPerTag() {
        val page = assertNotNull(HejtoStatsParser.user(readFixture("hejtostats_user.html"), "rider_one"))
        assertEquals("rider_one", page.user)
        assertEquals("Lider", page.badge)
        assertEquals("https://cdn.hejto.pl/uploads/users/images/avatars/250x250/00000000000000000000000000000001.png", page.avatarUrl)
        assertEquals(listOf("rowerowyrownik", "ksiezycowyspacer", "pletwalztwarogu", "nowywyzwaniaznikad"), page.tags.map { it.tag })
        val bike = page.tags[0]
        assertEquals(listOf("Całkowity dystans", "Liczba aktywności", "Średni dystans", "Najdłuższa aktywność"), bike.figures.map { it.label })
        assertEquals(10831.0, bike.total!!.number)
        assertEquals("km", bike.total!!.unit)
        assertEquals(298.0, bike.count!!.number)
        assertEquals(36.0, bike.average!!.number)
        assertEquals(164.0, bike.longest!!.number)
        assertEquals(330.44, page.tags[1].total!!.number)
        assertEquals(12.2, page.tags[1].longest!!.number)
    }

    @Test
    fun userPageUnknownLabelsAndColumnsAreKept() {
        val page = assertNotNull(HejtoStatsParser.user(readFixture("hejtostats_user.html"), "rider_one"))
        val cheese = page.tags[2]
        assertEquals("Waga ogółem", cheese.figures[0].label)
        assertEquals(1770.0, cheese.total!!.number)
        assertEquals(5, cheese.figures.size)
        assertEquals("cos nowego", cheese.figures[4].cell.text)
        val unknown = page.tags[3]
        assertEquals(1, unknown.figures.size)
        assertEquals("szt.", unknown.total!!.unit)
        assertNull(unknown.count)
    }

    @Test
    fun userNameComparisonIgnoresCase() {
        assertNotNull(HejtoStatsParser.user(readFixture("hejtostats_user.html"), "RIDER_ONE"))
    }

    @Test
    fun theHomePageForAnUnknownUserIsNotFoundByContent() {
        assertNull(HejtoStatsParser.user(readFixture("hejtostats_notfound_home.html"), "nobody"))
        assertNull(HejtoStatsParser.user(readFixture("hejtostats_user.html"), "somebody_else"))
    }

    @Test
    fun aUserWithoutAnyChallengeIsAnEmptyPage() {
        val html = """<div class="tabs"><ul><li><a href="stats/user/lurker">S</a></li><li><a href="stats/posts/lurker">W</a></li></ul></div>"""
        val page = assertNotNull(HejtoStatsParser.user(html, "lurker"))
        assertEquals(emptyList(), page.tags)
        assertNull(page.badge)
    }



    @Test
    fun latestAchievementsItems() {
        val items = assertNotNull(HejtoStatsParser.latestAchievements(readFixture("hejtostats_latest_achievements.html")))
        assertEquals(3, items.size)
        val a = items[0]
        assertEquals("user_a", a.user)
        assertEquals("general", a.tag)
        assertEquals("Dokumentalista", a.name)
        assertEquals(1, a.level)
        assertEquals("10 zdjęć", a.requirement)
        assertEquals("general-foto", a.imageName)
        assertEquals("43-494-40-10-00-43-504-40-wesolych-wszystkim-sztafeta", a.postSlug)
        assertEquals("https://cdn.hejto.pl/uploads/users/images/avatars/250x250/00000000000000000000000000000011.png", a.avatarUrl)
        assertEquals("2026-12-23T18:30:03", a.at)
        val e = assertNotNull(a.equation)
        assertEquals(43494.4, e.start)
        assertEquals(listOf(10.0), e.terms)
        assertEquals(43504.4, e.end)
    }

    @Test
    fun latestAchievementsTolerateMissingPartsAndForeignLinks() {
        val items = HejtoStatsParser.latestAchievements(readFixture("hejtostats_latest_achievements.html"))!!
        val b = items[1]
        assertEquals("User.B", b.user)
        assertEquals(8, b.level)
        assertEquals("90 km", b.requirement)
        assertNull(b.avatarUrl)
        assertEquals(listOf(6.82, 15.62), b.equation!!.terms)
        val c = items[2]
        assertEquals("nowywyzwaniaznikad", c.tag)
        assertEquals("Cos nowego", c.name)
        assertNull(c.level)
        assertNull(c.requirement)
        assertNull(c.postSlug, "a link to another host is never kept")
        assertNull(c.at)
        assertNull(c.equation)
    }

    @Test
    fun latestAchievementsOnTheHomePageAreNotFound() {
        assertNull(HejtoStatsParser.latestAchievements(readFixture("hejtostats_notfound_home.html")))
    }

    @Test
    fun latestAchievementsAreCapped() {
        val one = """<tr><td><div class="achievement-item"><div class="achievement-info"><a href="stats/achievements/u_1">u_1</a><p class="achievement-desc"><span class="tag">#t</span><span><b>N</b> (poziom 1): <em>1 km</em></span></p></div></div></td></tr>"""
        val html = """<table aria-label="Ostatnie osiągnięcia"><tbody>${one.repeat(500)}</tbody></table>"""
        assertEquals(HejtoStatsParser.MAX_ITEMS, HejtoStatsParser.latestAchievements(html)!!.size)
    }



    @Test
    fun antiDopingCheck() {
        val check = assertNotNull(HejtoStatsParser.check(readFixture("hejtostats_check.html"), "rowerowyrownik"))
        assertEquals("rowerowyrownik", check.tag)
        assertEquals(443114.0, check.counted.number)
        assertEquals(420856.0, check.lastPost.number)
        assertEquals(-22258.0, check.difference.number)
        assertEquals("stat_minus_2", check.difference.icon)
        assertEquals(false, check.balanced)
        assertEquals("Zliczony łączny dystans", check.countedLabel)
    }

    @Test
    fun antiDopingCheckWithoutTheTagOnThePageIsNotFound() {
        val html = readFixture("hejtostats_check.html").replace("<b>#rowerowyrownik</b>", "<b>Kontrola</b>")
        assertNull(HejtoStatsParser.check(html, "rowerowyrownik"))
    }

    @Test
    fun antiDopingCheckBalancedAndNotFound() {
        val html = readFixture("hejtostats_check.html").replace("-22 258 km", "0").replace("stat_minus_2", "stat_0")
        assertEquals(true, HejtoStatsParser.check(html, "rowerowyrownik")!!.balanced)
        assertNull(HejtoStatsParser.check(readFixture("hejtostats_notfound_home.html"), "rowerowyrownik"))
        assertNull(HejtoStatsParser.check(readFixture("hejtostats_check.html"), "sztafeta"))
    }



    @Test
    fun userPosts() {
        val posts = assertNotNull(HejtoStatsParser.posts(readFixture("hejtostats_posts.html"), "rider_one"))
        assertEquals(2, posts.size)
        assertEquals("2026-12-21T18:04:09", posts[0].at)
        assertEquals("rowerowyrownik", posts[0].tag)
        assertEquals(19.0, posts[0].delta!!.number)
        assertEquals(420414.0, posts[0].equation!!.end)
        assertEquals("420-395-19-420-414-rowerowyrownik", posts[0].postSlug)
        assertEquals(-5.6, posts[1].delta!!.number)
        assertEquals(listOf(-2.46, -3.14), posts[1].equation!!.terms)
    }

    @Test
    fun postsOfTheHomePageAreNotFound() {
        assertNull(HejtoStatsParser.posts(readFixture("hejtostats_notfound_home.html"), "rider_one"))
        assertNull(HejtoStatsParser.posts(readFixture("hejtostats_posts.html"), "other_user"))
    }
}
