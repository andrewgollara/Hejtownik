package pl.hejtownik.core.stats

import io.ktor.http.decodeURLPart
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import pl.hejtownik.core.repo.cleanUsernameOrNull

internal object HejtoStatsParser {
    const val MAX_TEXT = 200
    const val MAX_ITEMS = 100
    private const val MAX_ROWS = 500
    private const val MAX_PER_ITEM = 32
    private const val MAX_FIGURES = 12
    private const val MAX_BLOCKS = 50
    private const val MAX_JSON_CHARS = 200_000
    private const val MAX_JSON_ENTRIES = 120
    private const val MAX_MENU_TAGS = 60
    private const val MAX_URL_CHARS = 300
    private const val AVATAR_PREFIX = "https://cdn.hejto.pl/"
    private const val POST_PREFIX = "https://www.hejto.pl/wpis/"

    private val json = Json



    fun ranking(html: String, tag: String, stop: () -> Boolean = { false }): RankingPage? {
        val root = MiniHtml.parse(html, stop)
        val table = root.find { it.tag == "table" && it.attr("aria-label")?.startsWith("Podsumowanie tagu", ignoreCase = true) == true } ?: return null
        val label = table.attr("aria-label").orEmpty()
        val labelTag = label.substringAfter('#', "").takeWhile { !it.isWhitespace() }.lowercase()
        if (labelTag.isEmpty() || ChallengeCatalogue.fold(labelTag) != ChallengeCatalogue.fold(tag)) return null
        val period = clean(label.substringAfter(" - ", "")).ifEmpty { null }
        val headers = (table.descendants().filter { it.tag == "tr" }.take(8).firstOrNull { row -> row.elementChildren(1) { it.tag == "th" }.isNotEmpty() })
            ?.elementChildren(MAX_FIGURES + 2) { it.tag == "th" }?.map { clean(it.text()) }.orEmpty()
        val rows = table.descendants().filter { it.tag == "tr" }.mapNotNull { rankingRow(it) }.take(MAX_ROWS).toList()
        return RankingPage(
            tag = labelTag,
            periodLabel = period,
            headers = headers,
            rows = rows,
            weekStats = weekStats(root),
            monthStats = monthStats(root),
            menuTags = menuTags(root),
            updatedAt = updatedAt(root),
        )
    }

    private fun rankingRow(tr: HtmlElement): RankingRow? {
        val cells = tr.elementChildren(MAX_FIGURES + 2) { it.tag == "td" }
        if (cells.size < 2) return null
        val user = userLink(cells[1]) ?: return null
        val rankText = cells[0].text { it.hasClass("trophy") }
        val rank = StatNumbers.first(rankText)?.takeIf { it >= 1 && it <= 100_000 && it == it.toInt().toDouble() }?.toInt()
        val trophy = cells[0].find { it.hasClass("trophy") }?.text()?.let { clean(it) }?.take(8)?.ifEmpty { null }
        return RankingRow(
            rank = rank,
            trophy = trophy,
            user = user,
            avatarUrl = cells[1].descendants().filter { it.tag == "img" }.take(8).firstNotNullOfOrNull { avatar(it.attr("src")) },
            cells = cells.drop(2).take(MAX_FIGURES).map { cellOf(it) },
        )
    }

    private fun userLink(scope: HtmlElement): String? {
        val href = scope.descendants().filter { it.tag == "a" }.take(16).firstNotNullOfOrNull { relativeTail(it.attr("href"), "stats/user/") } ?: return null
        return validUser(href)
    }

    private fun validUser(raw: String): String? {
        val decoded = try {
            raw.substringBefore('?').substringBefore('#').trimEnd('/').decodeURLPart()
        } catch (e: Exception) {
            return null
        }
        return cleanUsernameOrNull(decoded)?.takeIf { it == decoded }
    }

    private fun relativeTail(href: String?, marker: String): String? {
        val value = href?.trim() ?: return null
        val path = when {
            value.startsWith("https://hejtostats.pl/") -> value.removePrefix("https://hejtostats.pl/")
            value.startsWith("//") || value.contains("://") -> return null
            else -> value.removePrefix("/")
        }
        return path.takeIf { it.startsWith(marker) }?.removePrefix(marker)?.takeIf { it.isNotEmpty() }
    }

    private fun avatar(src: String?): String? {
        val value = src?.trim() ?: return null
        if (!value.startsWith(AVATAR_PREFIX) || value.length > MAX_URL_CHARS || value.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7F || it == '"' || it == '<' || it == '>' }) return null
        return value
    }

    private fun cellOf(el: HtmlElement): StatCell {
        val text = clean(el.text { it.hasClass("prev") })
        val prev = el.find { it.hasClass("prev") }
        val previousText = prev?.attr("title")?.let { clean(it) }?.takeIf { it.isNotEmpty() && !it.startsWith("brak", ignoreCase = true) }
        val icon = el.find { it.hasClassContaining("material-symbols") }?.rawText()?.let { clean(it) }?.takeIf { it.isNotEmpty() }
        val numbers = StatNumbers.all(text)
        return StatCell(
            text = text,
            number = numbers.firstOrNull(),
            numbers = numbers.take(8),
            unit = StatNumbers.unitAfterFirst(text),
            previousText = previousText,
            previousNumber = previousText?.let { StatNumbers.first(it) },
            trend = trendOf(icon),
            icon = icon,
        )
    }

    private fun trendOf(icon: String?): StatTrend = when {
        icon == null -> StatTrend.Unknown
        icon.startsWith("trending_up") -> StatTrend.Up
        icon.startsWith("trending_down") -> StatTrend.Down
        icon == "stat_0" || icon.startsWith("trending_flat") -> StatTrend.Flat
        else -> StatTrend.Unknown
    }

    private fun updatedAt(root: HtmlElement): String? {
        val holder = root.descendants().firstOrNull { el -> el.children.any { it is String && it.contains("ostatnia aktualizacja", ignoreCase = true) } } ?: return null
        return clean(holder.ownText()).substringAfter(':', "").trim().take(MAX_TEXT).ifEmpty { null }
    }

    private fun menuTags(root: HtmlElement): List<String> =
        root.descendants().filter { it.tag == "a" && it.hasClass("tag-link") }.take(200)
            .mapNotNull { a -> a.find { it.tag == "b" }?.text()?.takeIf { it.startsWith("#") } }
            .mapNotNull { cleanTagOrNull(it) }
            .distinct()
            .take(MAX_MENU_TAGS)
            .toList()

    private fun weekStats(root: HtmlElement): List<WeekStat> = dataBlock(root, "week-stats").mapNotNull { entry ->
        val week = entry.number("week")?.toInt() ?: return@mapNotNull null
        WeekStat(
            week = week,
            year = entry.number("week_year")?.toInt() ?: (week / 100),
            weekNumber = entry.number("week_nr")?.toInt() ?: (week % 100),
            total = entry.number("distance"),
            activities = entry.number("activities")?.toInt(),
        )
    }

    private fun monthStats(root: HtmlElement): List<MonthStat> = dataBlock(root, "month-stats").mapNotNull { entry ->
        val month = entry.number("month")?.toInt()?.takeIf { it in 1..12 } ?: return@mapNotNull null
        MonthStat(
            month = month,
            name = clean(entry["name"]?.let { (it as? JsonPrimitive)?.content }.orEmpty()),
            total = entry.number("distance"),
            activities = entry.number("activities")?.toInt(),
        )
    }

    private fun dataBlock(root: HtmlElement, name: String): List<JsonObject> {
        val script = root.find { it.tag == "script" && it.attr("data-json") == name } ?: return emptyList()
        val raw = script.rawText()
        if (raw.length > MAX_JSON_CHARS) return emptyList()
        val parsed: JsonElement = try {
            json.parseToJsonElement(raw)
        } catch (e: Exception) {
            return emptyList()
        }
        return (parsed as? JsonArray)?.take(MAX_JSON_ENTRIES)?.filterIsInstance<JsonObject>().orEmpty()
    }

    private fun JsonObject.number(key: String): Double? {
        val primitive = this[key] as? JsonPrimitive ?: return null
        val value = primitive.content.trim().toDoubleOrNull() ?: return null
        return value.takeIf { it.isFinite() && kotlin.math.abs(value) < 1e12 }
    }



    fun user(html: String, user: String, stop: () -> Boolean = { false }): UserStatsPage? {
        val root = MiniHtml.parse(html, stop)
        if (!hasTabFor(root, user)) return null
        val header = root.find { it.hasClass("tag-header") }
        val badge = header?.find { it.tag == "span" && it.hasClass("tag") }?.text()?.let { clean(it) }?.ifEmpty { null }
        val avatar = header?.descendants()?.filter { it.tag == "img" }?.take(8)?.firstNotNullOfOrNull { avatar(it.attr("src")) }
        val blocks = ArrayList<Pair<String, List<StatFigure>>>()
        var openTag: String? = null
        for (el in root.descendants()) {
            if (el.tag == "p" && el.hasClass("title") && el.hasClass("is-4")) {
                val tag = cleanTagOrNull(el.text())
                if (tag != null && blocks.size < MAX_BLOCKS) {
                    blocks.add(tag to emptyList())
                    openTag = tag
                }
            } else if (el.tag == "nav" && el.hasClass("columns") && openTag != null) {
                blocks[blocks.lastIndex] = blocks.last().first to figures(el)
                openTag = null
            }
        }
        return UserStatsPage(user = user, badge = badge, avatarUrl = avatar, tags = blocks.map { UserTagStats(it.first, it.second) })
    }

    private fun figures(scope: HtmlElement): List<StatFigure> {
        val out = ArrayList<StatFigure>()
        var label: String? = null
        for (el in scope.descendants()) {
            if (el.tag != "p") continue
            if (el.hasClass("heading")) {
                label = clean(el.text())
            } else if (el.hasClass("title") && out.size < MAX_FIGURES) {
                out.add(StatFigure(label.orEmpty(), cellOf(el)))
                label = null
            }
        }
        return out
    }

    private fun hasTabFor(root: HtmlElement, user: String): Boolean = root.descendants().filter { it.tag == "a" }.take(2_000).any { a ->
        listOf("stats/achievements/", "stats/posts/").any { marker ->
            relativeTail(a.attr("href"), marker)?.let { validUser(it) }.equals(user, ignoreCase = true)
        }
    }



    fun latestAchievements(html: String, stop: () -> Boolean = { false }): List<LatestAchievement>? {
        val root = MiniHtml.parse(html, stop)
        val table = root.find { it.tag == "table" && it.attr("aria-label")?.startsWith("Ostatnie osiągnięcia", ignoreCase = true) == true } ?: return null

        return table.outermost { it.tag == "div" && it.hasClass("achievement-item") }.mapNotNull { achievement(it) }.take(MAX_ITEMS).toList()
    }

    private fun achievement(item: HtmlElement): LatestAchievement? {
        val authorLink = item.find { it.tag == "a" && relativeTail(it.attr("href"), "stats/achievements/") != null } ?: return null
        val user = validUser(relativeTail(authorLink.attr("href"), "stats/achievements/").orEmpty()) ?: return null
        val desc = item.find { it.tag == "p" && it.hasClass("achievement-desc") } ?: return null
        val tag = desc.find { it.tag == "span" && it.hasClass("tag") }?.text()?.let { cleanTagOrNull(it) } ?: return null
        val nameElement = desc.find { it.tag == "b" }
        val name = nameElement?.text()?.let { clean(it) }.orEmpty().ifEmpty { return null }
        val nameSpan = nameElement?.parent?.text().orEmpty()
        val level = nameSpan.substringAfter("poziom", "").let { if (it.isEmpty()) null else StatNumbers.first(it) }?.takeIf { it >= 0 && it < 10_000 }?.toInt()
        val requirement = desc.find { it.tag == "em" }?.text()?.let { clean(it) }?.ifEmpty { null }
        val image = item.find { it.tag == "img" && it.hasClass("achievement-image") }?.attr("src")?.let { imageName(it) }
        val slug = item.descendants().filter { it.tag == "a" }.take(MAX_PER_ITEM).firstNotNullOfOrNull { postSlug(it.attr("href")) }
        val spans = item.descendants().filter { it.tag == "span" }.take(MAX_PER_ITEM).toList()
        val equation = spans.firstNotNullOfOrNull { span -> span.text().takeIf { '=' in it }?.let { StatNumbers.equation(it) } }
        val at = spans.firstNotNullOfOrNull { timestamp(it.text()) }
        return LatestAchievement(
            user = user,
            avatarUrl = authorLink.descendants().filter { it.tag == "img" }.take(8).firstNotNullOfOrNull { avatar(it.attr("src")) },
            tag = tag,
            name = name,
            level = level,
            requirement = requirement,
            imageName = image,
            postSlug = slug,
            equation = equation,
            at = at,
        )
    }

    private fun imageName(src: String): String? {
        val file = src.substringBefore('?').substringAfterLast('/')
        val name = file.removeSuffix(".png").removeSuffix(".jpg").removeSuffix(".webp")
        return name.takeIf { it.isNotEmpty() && it.length <= 60 && it.all { c -> c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '-' || c == '_' } }
    }

    private fun postSlug(href: String?): String? {
        val value = href?.trim() ?: return null
        if (!value.startsWith(POST_PREFIX)) return null
        val slug = value.removePrefix(POST_PREFIX).substringBefore('?').substringBefore('#').trimEnd('/')
        return slug.takeIf { it.isNotEmpty() && it.length <= 200 && it.all { c -> c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '-' || c == '_' } }
    }



    fun check(html: String, tag: String, stop: () -> Boolean = { false }): AntiDopingCheck? {
        val root = MiniHtml.parse(html, stop)
        val level = root.find { it.tag == "nav" && it.hasClass("level") && it.descendants().filter { p -> p.tag == "p" && p.hasClass("heading") }.take(3).count() >= 3 } ?: return null

        val shown = root.find { it.hasClass("tag-header") }?.descendants()?.filter { it.tag == "b" }?.take(16)?.firstNotNullOfOrNull { b -> b.text().takeIf { it.startsWith("#") } } ?: return null
        if (ChallengeCatalogue.fold(shown) != ChallengeCatalogue.fold(tag)) return null
        val tiles = figures(level)
        if (tiles.size < 3) return null
        return AntiDopingCheck(
            tag = cleanTagOrNull(tag) ?: return null,
            countedLabel = tiles[0].label,
            counted = tiles[0].cell,
            lastPostLabel = tiles[1].label,
            lastPost = tiles[1].cell,
            differenceLabel = tiles[2].label,
            difference = tiles[2].cell,
        )
    }



    fun posts(html: String, user: String, stop: () -> Boolean = { false }): List<StatsPostEntry>? {
        val root = MiniHtml.parse(html, stop)
        if (!hasTabFor(root, user)) return null
        val out = ArrayList<StatsPostEntry>()
        for (tr in root.descendants().filter { it.tag == "tr" }.take(MAX_ROWS)) {
            val tds = tr.elementChildren(MAX_FIGURES + 2) { it.tag == "td" }
            if (tds.isEmpty()) continue
            var at: String? = null
            var tag: String? = null
            var delta: StatCell? = null
            var equation: Equation? = null
            for (td in tds) {
                val text = clean(td.text())
                val time = timestamp(text)
                when {
                    time != null && at == null -> at = time
                    text.startsWith("#") && tag == null -> tag = cleanTagOrNull(text)
                    '=' in text && equation == null -> equation = StatNumbers.equation(text)
                    (text.startsWith("+") || text.startsWith("-") || text.startsWith("\u2212")) && delta == null && StatNumbers.first(text.drop(1)) != null ->
                        delta = cellOf(td)
                }
            }
            val slug = tr.descendants().filter { it.tag == "a" }.take(MAX_PER_ITEM).firstNotNullOfOrNull { postSlug(it.attr("href")) }
            if (at == null && tag == null && equation == null) continue
            if (out.size < MAX_ITEMS) out.add(StatsPostEntry(at, tag, delta, equation, slug))
        }
        return out
    }



    private fun clean(raw: String): String = raw.filter { !isUnsafeChar(it) }.trim().take(MAX_TEXT)

    private fun isUnsafeChar(c: Char): Boolean {
        val code = c.code
        return code < 0x20 || code in 0x7F..0x9F || code in 0x200B..0x200F || code in 0x202A..0x202E || code in 0x2060..0x2069 || code == 0xFEFF
    }

    internal fun cleanTagOrNull(raw: String): String? {
        val tag = raw.trim().removePrefix("#").lowercase()
        if (tag.isEmpty() || tag.length > 40) return null
        return tag.takeIf { text -> text.all { it.isLetterOrDigit() || it == '_' } }
    }

    internal fun timestamp(text: String): String? {
        fun digits(from: Int, count: Int): Int? {
            if (from + count > text.length) return null
            var v = 0
            for (k in from until from + count) {
                val c = text[k]
                if (c !in '0'..'9') return null
                v = v * 10 + (c - '0')
            }
            return v
        }
        for (i in 0..(text.length - 16).coerceAtLeast(-1)) {
            val y = digits(i, 4) ?: continue
            if (text.getOrNull(i + 4) != '-' || text.getOrNull(i + 7) != '-') continue
            val mo = digits(i + 5, 2) ?: continue
            val d = digits(i + 8, 2) ?: continue
            var j = i + 10
            while (j < text.length && (text[j] == ',' || text[j] == ' ' || text[j] == 'T' || text[j] == '\u00A0')) j++
            if (j == i + 10) continue
            val h = digits(j, 2) ?: continue
            if (text.getOrNull(j + 2) != ':') continue
            val mi = digits(j + 3, 2) ?: continue
            val s = if (text.getOrNull(j + 5) == ':') digits(j + 6, 2) ?: continue else 0
            if (mo !in 1..12 || d !in 1..31 || h > 23 || mi > 59 || s > 59) continue
            fun two(v: Int) = v.toString().padStart(2, '0')
            return "${y.toString().padStart(4, '0')}-${two(mo)}-${two(d)}T${two(h)}:${two(mi)}:${two(s)}"
        }
        return null
    }
}
