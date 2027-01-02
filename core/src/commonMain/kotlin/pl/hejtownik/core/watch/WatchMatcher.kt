package pl.hejtownik.core.watch

import kotlin.time.Instant

class WatchContent(val kind: ContentKind, val title: String?, val body: String)

class WatchHit(val entryId: String, val severity: WatchSeverity, val intent: WatchIntent, val matched: String)

class WatchScan(val hits: List<WatchHit>, val snippet: Snippet?, val clipped: Boolean, val snippetInTitle: Boolean = false) {
    val severity: WatchSeverity? get() = hits.maxOfOrNull { it.severity }
    val intent: WatchIntent? get() = if (hits.isEmpty()) null else if (hits.any { it.intent == WatchIntent.Act }) WatchIntent.Act else WatchIntent.Watch

    companion object {
        val NONE = WatchScan(emptyList(), null, false)
    }
}

fun WatchScan.toMatch(
    contentKind: ContentKind,
    contentId: String,
    postSlug: String?,
    authorName: String?,
    createdAt: Instant?,
): WatchMatch? {
    val shown = snippet ?: return null
    return WatchMatch(
        contentKind,
        contentId,
        postSlug,
        authorName,
        createdAt,
        hits.take(WatchLimits.MAX_MATCHED_HITS).map { it.entryId },
        severity ?: return null,
        intent ?: return null,
        shown,
        hits.take(WatchLimits.MAX_MATCHED_HITS).map { it.matched },
        snippetInTitle,
    )
}

class WatchMatcher private constructor(
    private val levels: Array<LevelIndex?>,
    private val domainIndex: Map<String, List<DomainEntry>>,
    val skipped: List<String>,
) {

    val isEmpty: Boolean get() = levels.all { it == null } && domainIndex.isEmpty()

    fun scan(content: WatchContent, now: Instant): WatchScan = scanCounted(content, now, Ops())

    internal fun scanCounted(content: WatchContent, now: Instant, ops: Ops): WatchScan {
        if (isEmpty) return WatchScan.NONE
        val title = content.title?.takeIf { it.isNotBlank() }
        val joined = if (title != null) title + "\n" + content.body else content.body


        var cut = minOf(joined.length, WatchLimits.MAX_RAW_SCANNED_CHARS)
        if (cut < joined.length && cut > 0 && joined[cut - 1].isHighSurrogate()) cut--
        val source = if (cut < joined.length) joined.substring(0, cut) else joined

        val marks = WatchNormalizer.scanContent(source, ops, if (title != null) title.length + 1 else 0)
        val ft = WatchNormalizer.fold(source, marks.excluded, if (title != null) title.length + 1 else -1, WatchLimits.MAX_SCANNED_CHARS)
        val clipped = cut < joined.length || ft.consumed < source.length
        ops.n += ft.length + ft.consumed
        val found = LinkedHashMap<Compiled, MutableList<LongArray>>()
        val seen = HashSet<Long>()

        fun recordFolded(entry: Compiled, from: Int, to: Int) = store(found, seen, entry, ft.start[from], ft.end[to - 1])

        if (levels.any { it != null }) {
            val positions = WatchNormalizer.positions(ft)
            val gapBarrier = BooleanArray(positions.size)
            for (q in 1 until positions.size) {
                for (k in positions[q - 1].end until positions[q].start) if (ft.chars[k] == WatchNormalizer.BARRIER) gapBarrier[q] = true
            }
            for (level in 0..2) {
                val index = levels[level] ?: continue
                scanLevel(level, index, content.kind, now, ft, positions, gapBarrier, ops, ::recordFolded)
            }
        }
        for (link in marks.links) {
            if (link.start >= ft.consumed) break
            var host = link.host
            while (true) {
                ops.n++
                domainIndex[host]?.forEach { domain ->
                    val entry = domain.compiled.entry
                    if (entry.appliesTo(content.kind) && !entry.isSnoozedAt(now) &&
                        domain.exceptions.none { link.host == it || link.host.endsWith(".$it") }
                    ) {
                        store(found, seen, domain.compiled, link.start, link.end)
                    }
                }
                val dot = host.indexOf('.')
                if (dot < 0) break
                host = host.substring(dot + 1)
            }
        }
        if (found.isEmpty()) return WatchScan(emptyList(), null, clipped)

        val ordered = found.entries.sortedBy { e -> e.value.minOf { it[0] } }
        val hits = ordered.map { (entry, ranges) ->
            val first = ranges.minWith(FIRST_LONGEST)
            val end = minOf(first[1].toInt(), first[0].toInt() + WatchLimits.MAX_MATCHED_CHARS)
            WatchHit(entry.entry.id, entry.entry.severity, entry.entry.intent, WatchNormalizer.withoutBidi(source.substring(first[0].toInt(), end)))
        }
        val all = ordered.flatMap { it.value }
        val inTitle = title != null && all.minOf { it[0] } < title.length
        return WatchScan(hits, snippetOf(source, all), clipped, inTitle)
    }

    private fun store(found: MutableMap<Compiled, MutableList<LongArray>>, seen: MutableSet<Long>, entry: Compiled, from: Int, to: Int) {
        val key = (entry.number.toLong() shl 40) xor (from.toLong() shl 20) xor to.toLong()
        val ranges = found[entry]
        if (ranges != null && ranges.size >= WatchLimits.MAX_RANGES_PER_ENTRY) return
        if (seen.add(key)) (ranges ?: ArrayList<LongArray>(2).also { found[entry] = it }).add(longArrayOf(from.toLong(), to.toLong()))
    }

    private fun snippetOf(source: String, ranges: List<LongArray>): Snippet {
        val max = WatchLimits.MAX_SNIPPET
        val first = ranges.minWith(FIRST_LONGEST)
        val hitStart = first[0].toInt()
        val hitLen = minOf((first[1] - first[0]).toInt(), max)
        val pad = (max - hitLen) / 2
        var to = minOf(source.length, maxOf(0, hitStart - pad) + max)
        var from = maxOf(0, to - max)
        if (from > 0 && source[from].isLowSurrogate()) from++
        if (to < source.length && to > from && source[to - 1].isHighSurrogate()) to--
        val text = WatchNormalizer.displayText(source.subSequence(from, to))
        val marked = ranges.mapNotNull { r ->
            val a = maxOf(r[0].toInt(), from) - from
            val b = minOf(r[1].toInt(), to) - from
            if (b > a) a to b else null
        }.sortedWith(compareBy({ it.first }, { it.second }))
        val merged = ArrayList<IntRange>()
        for ((a, b) in marked) {
            val last = merged.lastOrNull()
            if (last != null && a <= last.last + 1) merged[merged.size - 1] = last.first..maxOf(last.last, b - 1) else merged += a until b
        }
        return Snippet(text, merged)
    }

    private fun scanLevel(
        level: Int,
        index: LevelIndex,
        kind: ContentKind,
        now: Instant,
        ft: FoldedText,
        positions: List<Position>,
        gapBarrier: BooleanArray,
        ops: Ops,
        record: (Compiled, Int, Int) -> Unit,
    ) {
        val strict = level == 2
        val forms = positions.map { p ->
            val base = if (level == 0 || p.leet == null) listOf(p.raw) else listOf(p.raw, p.leet)
            if (strict) base.map { WatchNormalizer.collapse(it) }.distinct() else base
        }
        val cands = ArrayList<Cand>(positions.size + 8)
        for ((i, p) in positions.withIndex()) for (f in forms[i]) cands += Cand(f, p.start, p.end, i)
        if (level >= 1) {
            val extra = WatchNormalizer.symbolRuns(ft) + WatchNormalizer.joined(ft, positions, index.maxJoin, strict)
            for (c in extra) cands += Cand(if (strict) WatchNormalizer.collapse(c.text) else c.text, c.start, c.end, -1)
        }
        ops.n += positions.size + cands.size
        val hitEntries = ArrayList<Compiled>(4)
        for (cand in cands) {
            hitEntries.clear()
            index.lookup(cand.text, hitEntries, ops)
            for (entry in hitEntries) {
                if (!entry.entry.appliesTo(kind) || entry.entry.isSnoozedAt(now)) continue
                if (entry.tokens.size == 1) {
                    entry.tokens[0].region(cand.text) ?: continue
                    if (entry.isExcepted(cand.text, entry.tokens[0], cand.pos, 1, forms, positions, gapBarrier, ops)) continue
                    record(entry, cand.start, cand.end)
                } else if (cand.pos >= 0) {
                    val end = verifyPhrase(entry, cand, positions, gapBarrier, forms, ops) ?: continue
                    record(entry, cand.start, end)
                }
            }
        }
        if (strict) {
            for (mask in WatchNormalizer.maskRuns(ft)) {
                val same = index.masked(mask.text.length)
                ops.n += same.size + 1
                for (entry in same) {
                    if (!entry.entry.appliesTo(kind) || entry.entry.isSnoozedAt(now)) continue
                    if (maskAgrees(mask.text, entry.rawWord)) record(entry, mask.start, mask.end)
                }
            }
        }
    }

    private fun maskAgrees(masked: String, word: String): Boolean {
        for (i in masked.indices) {
            val c = masked[i]
            if (!WatchNormalizer.isMaskChar(c) && c != word[i]) return false
        }
        return true
    }

    private fun verifyPhrase(
        entry: Compiled,
        cand: Cand,
        positions: List<Position>,
        gapBarrier: BooleanArray,
        forms: List<List<String>>,
        ops: Ops,
    ): Int? {
        val n = entry.tokens.size
        val p = cand.pos
        if (p + n > positions.size) return null
        entry.tokens[0].region(cand.text) ?: return null
        if (entry.isExcepted(cand.text, entry.tokens[0], p, n, forms, positions, gapBarrier, ops)) return null
        for (j in 1 until n) {
            val q = p + j
            if (gapBarrier[q]) return null
            var matched = false
            for (form in forms[q]) {
                entry.tokens[j].region(form) ?: continue
                if (entry.isExcepted(form, entry.tokens[j], p, n, forms, positions, gapBarrier, ops)) return null
                matched = true
                break
            }
            if (!matched) return null
        }
        return positions[p + n - 1].end
    }

    internal class TokenSpec(val text: String, val mode: MatchMode) {
        val stem: Int = if (mode == MatchMode.Inflected) maxOf(4, text.length - 2) else text.length

        fun region(form: String): IntArray? = when (mode) {
            MatchMode.Exact -> if (form == text) intArrayOf(0, text.length) else null
            MatchMode.Inflected ->
                if (form.length in stem..stem + 4 && form.regionMatches(0, text, 0, stem)) intArrayOf(0, stem) else null
            MatchMode.Prefix -> if (form.startsWith(text)) intArrayOf(0, text.length) else null
            MatchMode.Contains -> form.indexOf(text).let { if (it >= 0) intArrayOf(it, it + text.length) else null }
        }

        fun regions(form: String, ops: Ops): IntArray? {
            val first = region(form) ?: return null
            if (mode != MatchMode.Contains) return first
            val out = IntArray(2 * MAX_COVERED_OCCURRENCES)
            var count = 0
            var from = first[0]
            while (from >= 0) {
                ops.n++
                if (count == MAX_COVERED_OCCURRENCES) return null
                out[2 * count] = from
                out[2 * count + 1] = from + text.length
                count++
                from = form.indexOf(text, from + 1)
            }
            return out.copyOf(2 * count)
        }
    }

    internal class Compiled(
        val number: Int,
        val entry: WatchEntry,
        val tokens: List<TokenSpec>,
        val rawWord: String,
        private val single: List<String>,
        private val multi: List<List<String>>,
    ) {
        fun isExcepted(
            form: String,
            spec: TokenSpec,
            from: Int,
            count: Int,
            forms: List<List<String>>,
            positions: List<Position>,
            gapBarrier: BooleanArray,
            ops: Ops,
        ): Boolean {
            if (single.isNotEmpty() && coveredBySingle(form, spec, ops)) return true
            if (from < 0) return false
            for (m in multi) {
                ops.n++
                val k = m.size
                for (q in maxOf(0, from - k + 1)..from) {
                    if (q + k > positions.size || q + k < from + count) continue
                    var all = true
                    for (j in 0 until k) {
                        if (m[j] !in forms[q + j] || (j > 0 && gapBarrier[q + j])) {
                            all = false
                            break
                        }
                    }
                    if (all) return true
                }
            }
            return false
        }

        private fun coveredBySingle(form: String, spec: TokenSpec, ops: Ops): Boolean {
            val regions = spec.regions(form, ops) ?: return false
            var r = 0
            while (r < regions.size) {
                var covered = false
                for (x in single) {
                    for (i in maxOf(0, regions[r + 1] - x.length)..regions[r]) {
                        ops.n++
                        if (form.startsWith(x, i)) {
                            covered = true
                            break
                        }
                    }
                    if (covered) break
                }
                if (!covered) return false
                r += 2
            }
            return true
        }
    }

    internal class DomainEntry(val compiled: Compiled, val host: String, val exceptions: List<String>)

    internal class LevelIndex(entries: List<Compiled>) {
        private val exact = HashMap<String, MutableList<Compiled>>()
        private val stems = HashMap<Int, HashMap<String, MutableList<Compiled>>>()
        private val prefixes = HashMap<Int, HashMap<String, MutableList<Compiled>>>()
        private val contains = HashMap<String, MutableList<Compiled>>()
        private val masks = HashMap<Int, MutableList<Compiled>>()
        private val containsIndex: AhoCorasick<Compiled>?
        private val stemLens: IntArray
        private val prefixLens: IntArray
        private val firstChars = BooleanArray(128)

        val maxJoin: Int = (entries.filter { it.tokens.size == 1 }.maxOfOrNull { it.tokens[0].text.length } ?: 0) + 4

        init {
            for (e in entries) {
                val t = e.tokens[0]
                if (t.mode != MatchMode.Contains) {
                    val c = t.text[0]
                    if (c.code < 128) firstChars[c.code] = true else firstChars.fill(true)
                }
                when (t.mode) {
                    MatchMode.Exact -> exact.getOrPut(t.text) { ArrayList(1) }.add(e)
                    MatchMode.Inflected -> stems.getOrPut(t.stem) { HashMap() }.getOrPut(t.text.substring(0, t.stem)) { ArrayList(1) }.add(e)
                    MatchMode.Prefix -> prefixes.getOrPut(t.text.length) { HashMap() }.getOrPut(t.text) { ArrayList(1) }.add(e)
                    MatchMode.Contains -> contains.getOrPut(t.text) { ArrayList(1) }.add(e)
                }
                if (e.entry.obfuscation == Obfuscation.Strict && e.entry.kind == EntryKind.Word && e.rawWord.length >= 4) {
                    masks.getOrPut(e.rawWord.length) { ArrayList(1) }.add(e)
                }
            }
            containsIndex = if (contains.isEmpty()) null else AhoCorasick(contains)
            stemLens = stems.keys.sorted().toIntArray()
            prefixLens = prefixes.keys.sorted().toIntArray()
        }

        fun masked(length: Int): List<Compiled> = masks[length] ?: emptyList()

        fun lookup(form: String, out: MutableList<Compiled>, ops: Ops) {
            val c = form[0].code
            ops.n += 1
            if (c >= 128 || firstChars[c]) {
                ops.n += stemLens.size + prefixLens.size
                exact[form]?.let { out.addAll(it) }
                for (len in stemLens) {
                    if (len > form.length) break
                    if (form.length > len + 4) continue
                    stems.getValue(len)[form.substring(0, len)]?.let { out.addAll(it) }
                }
                for (len in prefixLens) {
                    if (len > form.length) break
                    prefixes.getValue(len)[form.substring(0, len)]?.let { out.addAll(it) }
                }
            }
            if (containsIndex != null) {
                var seen: HashSet<Compiled>? = null
                containsIndex.scan(form, ops) {
                    val set = seen ?: HashSet<Compiled>().also { seen = it }
                    if (set.add(it)) out.add(it)
                }
            }
        }
    }

    companion object {
        internal const val MAX_COVERED_OCCURRENCES = 8

        private val FIRST_LONGEST = compareBy<LongArray>({ it[0] }, { -it[1] })

        val EMPTY: WatchMatcher = compile(emptyList())

        fun compile(entries: List<WatchEntry>): WatchMatcher {
            val perLevel = Array(3) { ArrayList<Compiled>() }
            val domains = ArrayList<DomainEntry>()
            val skipped = ArrayList<String>()
            val ids = HashSet<String>()
            var number = 0
            for ((position, entry) in entries.withIndex()) {
                if (position >= WatchLimits.MAX_ENTRIES || !ids.add(entry.id)) {
                    skipped += entry.id
                    continue
                }
                if (!entry.enabled) continue
                if (entry.problem() != null) {
                    skipped += entry.id
                    continue
                }
                number++
                if (entry.kind == EntryKind.Domain) {
                    val host = WatchNormalizer.domainOf(entry.text)!!
                    val compiled = Compiled(number, entry, emptyList(), host, emptyList(), emptyList())
                    domains += DomainEntry(compiled, host, entry.exceptions.mapNotNull { WatchNormalizer.domainOf(it) })
                    continue
                }
                val level = entry.obfuscation.ordinal
                val strict = level == 2
                val rawTokens = WatchNormalizer.tokens(entry.text)
                val words = if (strict) rawTokens.map { WatchNormalizer.collapse(it) } else rawTokens
                if (entry.kind == EntryKind.Word && words[0].length < WatchLimits.MIN_TEXT) {
                    skipped += entry.id
                    continue
                }
                val specs = words.map { TokenSpec(it, effectiveMode(entry.match, it.length)) }
                val single = ArrayList<String>()
                val multi = ArrayList<List<String>>()
                for (x in entry.exceptions) {
                    val parts = WatchNormalizer.tokens(x).let { p -> if (strict) p.map { WatchNormalizer.collapse(it) } else p }
                    if (parts.size == 1) single += parts[0] else multi += parts
                }
                perLevel[level] += Compiled(number, entry, specs, rawTokens[0], single, multi)
            }
            val levels = Array<LevelIndex?>(3) { if (perLevel[it].isEmpty()) null else LevelIndex(perLevel[it]) }
            val domainIndex = HashMap<String, MutableList<DomainEntry>>()
            for (d in domains) domainIndex.getOrPut(d.host) { ArrayList(1) }.add(d)
            return WatchMatcher(levels, domainIndex, skipped)
        }

        private fun effectiveMode(mode: MatchMode, length: Int): MatchMode = when {
            mode == MatchMode.Inflected && length < 4 -> MatchMode.Exact
            mode == MatchMode.Contains && length < WatchLimits.MIN_CONTAINS_LETTERS -> MatchMode.Exact
            mode == MatchMode.Prefix && length < 3 -> MatchMode.Exact
            else -> mode
        }
    }
}
