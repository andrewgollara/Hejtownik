package pl.hejtownik.core.watch

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WatchMatcherTableTest {

    private class Case(
        val name: String,
        val entries: List<WatchEntry>,
        val text: String,
        val matched: String?,
        val content: WatchContent? = null,
    )

    private fun c(name: String, entry: WatchEntry, text: String, matched: String?) = Case(name, listOf(entry), text, matched)

    private val std = Obfuscation.Standard
    private val strict = Obfuscation.Strict
    private val off = Obfuscation.Off
    private val phrase = EntryKind.Phrase
    private val exact = MatchMode.Exact
    private val prefix = MatchMode.Prefix
    private val contains = MatchMode.Contains

    private fun mathBold(word: String) = word.map { astral(0x1D41A + (it - 'a')) }.joinToString("")
    private fun circled(word: String) = word.map { (0x24D0 + (it - 'a')).toChar() }.joinToString("")
    private fun fullwidth(word: String) = word.map { (0xFF41 + (it - 'a')).toChar() }.joinToString("")

    private val cases: List<Case> = buildList {

        add(c("fold: entry with diacritics, text without", entry("żółć"), "ale zolc dzis", "zolc"))
        add(c("fold: entry without, text with", entry("zolc"), "co za ŻÓŁĆ", "ŻÓŁĆ"))
        add(c("fold: decomposed letters", entry("żółć"), "a to żółć dzis", "żółć"))
        add(c("fold: upper case text", entry("kotek"), "KOTEK", "KOTEK"))
        add(c("fold: mixed case text", entry("kotek"), "Kotek", "Kotek"))
        add(c("fold: upper case entry", entry("KOTEK"), "kotek", "kotek"))
        add(c("fold: gęślą", entry("gęśl", exact), "gesl", "gesl"))
        add(c("fold: łódź", entry("łódź", exact), "lodz", "lodz"))
        add(c("fold: źdźbło", entry("źdźbło", exact), "zdzblo", "zdzblo"))
        add(c("fold: other accents", entry("kotek"), "kótěk", "kótěk"))
        add(c("fold: fullwidth", entry("kotek"), fullwidth("kotek"), fullwidth("kotek")))
        add(c("fold: math bold", entry("kotek"), mathBold("kotek"), mathBold("kotek")))
        add(c("fold: circled", entry("kotek"), circled("kotek"), circled("kotek")))
        add(c("fold: ligature", entry("film", exact), "ﬁlm", "ﬁlm"))
        add(c("fold: non-breaking space is a space", entry("zly pies", exact, kind = phrase), "zly pies", "zly pies"))

        add(c("zero width space inside", entry("kotek"), "ko​tek", "ko​tek"))
        add(c("zero width joiners inside", entry("kotek"), "k‍o‌tek", "k‍o‌tek"))
        add(c("word joiner before", entry("kotek"), "⁠kotek", "kotek"))
        add(c("byte order mark before", entry("kotek"), "﻿kotek", "kotek"))
        add(c("soft hyphen inside", entry("kotek"), "ko­tek", "ko­tek"))
        add(c("variation selector inside", entry("kotek"), "kot️ek", "kot️ek"))
        add(c("zero width with Off obfuscation still folds", entry("kotek", obfuscation = off), "ko​tek", "ko​tek"))

        add(c("boundary: exact short word", entry("psa", exact), "mam psa", "psa"))
        add(c("boundary: psa inside opsa", entry("psa"), "dostal opsa", null))
        add(c("boundary: psa inside opsa exact", entry("psa", exact), "opsa", null))
        add(c("boundary: psa then dot", entry("psa", exact), "lubie psa.", "psa"))
        add(c("boundary: in brackets", entry("psa", exact), "(psa)", "psa"))
        add(c("boundary: before comma", entry("psa", exact), "psa,kota", "psa"))
        add(c("boundary: hyphenated", entry("psa", exact), "psa-kota", "psa"))
        add(c("boundary: digit glued is another token", entry("psa", exact), "psa2", null))
        add(c("boundary: letter glued before", entry("psa", exact), "xpsa", null))
        add(c("boundary: short entry is exact, not inflected", entry("psa"), "psami", null))
        add(c("boundary: exact mode rejects inflection", entry("rower", exact), "rowery", null))
        add(c("boundary: exact mode accepts itself", entry("rower", exact), "rower", "rower"))
        add(c("boundary: three letter entry falls back to exact", entry("dom"), "domu", null))
        add(c("boundary: three letter entry itself", entry("dom"), "w dom", "dom"))

        add(c("inflected: base", entry("rower"), "nowy rower", "rower"))
        add(c("inflected: instrumental", entry("rower"), "rowerem", "rowerem"))
        add(c("inflected: plural", entry("rower"), "rowery", "rowery"))
        add(c("inflected: genitive plural", entry("rower"), "rowerow", "rowerow"))
        add(c("inflected: longest ending allowed", entry("rower"), "rowerowy", "rowerowy"))
        add(c("inflected: past the ending cap", entry("rower"), "rowerzysta", null))
        add(c("inflected: feminine ending", entry("gruszka"), "gruszki", "gruszki"))
        add(c("inflected: long case ending", entry("gruszka"), "gruszkami", "gruszkami"))
        add(c("inflected: stem must be kept", entry("gruszka"), "gruba", null))
        add(c("inflected: stem two letters off", entry("kuchnia"), "kuchni", "kuchni"))
        add(c("inflected: other word with the same start", entry("kuchnia"), "kuchenny", null))
        add(c("inflected: fleeting vowel is not handled", entry("kotek"), "kotka", null))
        add(c("inflected: diacritic entry", entry("łyżka"), "lyzki", "lyzki"))
        add(c("inflected: longer entry has longer stem", entry("samochod"), "samochodem", "samochodem"))
        add(c("inflected: longer entry other word", entry("samochod"), "samolot", null))
        add(c("inflected: four letter entry keeps all four", entry("pies"), "pieskiem", "pieskiem"))
        add(c("inflected: four letter entry not shorter", entry("pies"), "pis", null))
        add(c("prefix: matches longer", entry("rowe", prefix), "rowerem", "rowerem"))
        add(c("prefix: no cap on length", entry("rower", prefix), "rowerzysta", "rowerzysta"))
        add(c("prefix: not in the middle", entry("rower", prefix), "elektrorower", null))
        add(c("prefix: two letter entry degrades to exact", entry("ab", prefix), "abecadlo", null))
        add(c("prefix: two letter entry exact hit", entry("ab", prefix), "to ab to", "ab"))
        add(c("contains: inside a word", entry("szczupak", contains), "szczupakowi", "szczupakowi"))
        add(c("contains: in the middle", entry("szczupak", contains), "naszczupakach", "naszczupakach"))
        add(c("contains: whole", entry("szczupak", contains), "szczupak", "szczupak"))
        add(c("contains: not across words", entry("szczupak", contains), "szczu pak", null))
        add(c("contains: guard keeps short entry out", entry("kot", contains), "kotlet", null))
        add(c("contains: guard four letters", entry("pies", contains), "piesek", null))
        add(c("contains: five letters allowed", entry("banan", contains), "bananowiec", "bananowiec"))

        add(c("leet: digits for letters", entry("banan"), "b4n4n", "b4n4n"))
        add(c("leet: one digit", entry("banan"), "ban4n", "ban4n"))
        add(c("leet: at sign", entry("banan"), "b@n@n", "b@n@n"))
        add(c("leet: dollar", entry("samochod"), "\$amochod", "\$amochod"))
        add(c("leet: five for s", entry("samochod"), "5amochod", "5amochod"))
        add(c("leet: zero for o", entry("samochod"), "s4m0ch0d", "s4m0ch0d"))
        add(c("leet: three for e", entry("rower"), "r0w3r", "r0w3r"))
        add(c("leet: one for i", entry("pies"), "p1es", "p1es"))
        add(c("leet: seven for t", entry("kotek"), "ko7ek", "ko7ek"))
        add(c("leet: inflected after leet", entry("rower"), "r0werem", "r0werem"))
        add(c("leet: Off does not read digits", entry("banan", obfuscation = off), "b4n4n", null))
        add(c("leet: lone number is a number", entry("ioo", exact), "100", null))
        add(c("leet: number in a sentence", entry("ioo", exact), "mam 100 zl", null))
        add(c("leet: entry with a digit matches literally", entry("5g", exact), "siec 5g", "5g"))
        add(c("leet: phrase token", entry("zly pies", kind = phrase), "to zly p1es", "zly p1es"))
        add(c("leet: symbol in a mention is not a word", entry("banan"), "@b4n4n tak", null))

        add(c("spacing: spaces", entry("banan"), "to b a n a n jest", "b a n a n"))
        add(c("spacing: dots", entry("banan"), "b.a.n.a.n", "b.a.n.a.n"))
        add(c("spacing: dashes", entry("banan"), "b-a-n-a-n", "b-a-n-a-n"))
        add(c("spacing: underscores", entry("banan"), "b_a_n_a_n", "b_a_n_a_n"))
        add(c("spacing: asterisks", entry("banan"), "b*a*n*a*n", "b*a*n*a*n"))
        add(c("spacing: mixed separators", entry("banan"), "b . a - n a n", "b . a - n a n"))
        add(c("spacing: four letters are enough", entry("kota", exact), "k o t a", "k o t a"))
        add(c("spacing: three letters are not a run", entry("kot", exact), "k o t", null))
        add(c("spacing: dot inside a word", entry("banan"), "ba.nan", "ba.nan"))
        add(c("spacing: dash inside a word", entry("banan"), "ban-an", "ban-an"))
        add(c("spacing: run behind a single letter word", entry("banan"), "i b a n a n", "b a n a n"))
        add(c("spacing: run before a single letter word", entry("banan"), "b a n a n i", "b a n a n i"))
        add(c("spacing: inflected after joining", entry("banan"), "b a n a n y", "b a n a n y"))
        add(c("spacing: Off obfuscation", entry("banan", obfuscation = off), "b a n a n", null))
        add(c("spacing: two words stay two", entry("banan"), "ban an", null))
        add(c("spacing: a hyphenated word is also read joined", entry("banan"), "ban-ani", "ban-ani"))
        add(c("spacing: normal sentence with single letters", entry("banan"), "i a w z o u", null))
        add(c("spacing: diacritics inside the run", entry("żółć", exact), "ż ó ł ć", "ż ó ł ć"))

        add(c("mask: asterisks", entry("banan", obfuscation = strict), "b***n", "b***n"))
        add(c("mask: one asterisk", entry("banan", obfuscation = strict), "ba*an", "ba*an"))
        add(c("mask: hash", entry("banan", obfuscation = strict), "b#nan", "b#nan"))
        add(c("mask: underscore", entry("banan", obfuscation = strict), "b_nan", "b_nan"))
        add(c("mask: bullet", entry("banan", obfuscation = strict), "b•nan", "b•nan"))
        add(c("mask: last letter", entry("banan", exact, obfuscation = strict), "bana*", "bana*"))
        add(c("mask: short word", entry("chuj", obfuscation = strict, match = exact), "ch*j", "ch*j"))
        add(c("mask: with diacritics entry", entry("żółć", obfuscation = strict, match = exact), "z**c", "z**c"))
        add(c("mask: not at Standard", entry("banan"), "ba*an", null))
        add(c("mask: one visible letter is too little", entry("banan", obfuscation = strict), "b****", null))
        add(c("mask: length must agree", entry("banan", obfuscation = strict), "b**n", null))
        add(c("mask: a visible letter that disagrees", entry("banan", obfuscation = strict), "b***x", null))
        add(c("mask: hashtag is not a mask", entry("banan", obfuscation = strict), "#banan", "banan"))
        add(c("mask: in a sentence", entry("banan", obfuscation = strict), "ale b***n jest", "b***n"))

        add(c("stretch: three repeats", entry("banan", obfuscation = strict), "baaanan", "baaanan"))
        add(c("stretch: many repeats", entry("banan", obfuscation = strict), "baaaaaanaaaan", "baaaaaanaaaan"))
        add(c("stretch: not at Standard", entry("banan"), "baaanan", null))
        add(c("stretch: entry collapsed too", entry("baaanan", obfuscation = strict), "banan", "banan"))
        add(c("stretch: two repeats stay", entry("kotek", obfuscation = strict), "kkotek", null))
        add(c("stretch: inflection after collapse", entry("banan", obfuscation = strict), "bananaaa", "bananaaa"))
        add(c("stretch: phrase", entry("zly pies", obfuscation = strict, kind = phrase), "zzzly piiiies", "zzzly piiiies"))
        add(c("stretch: digits are not collapsed", entry("a000b", obfuscation = strict, match = exact), "a000b", "a000b"))
        add(c("stretch: leet and stretch together", entry("banan", obfuscation = strict), "b4444n4n", "b4444n4n"))
        add(c("stretch: spaced and stretched", entry("banan", obfuscation = strict), "b a a a n a n", "b a a a n a n"))

        add(c("quote: line with greater-than", entry("banan"), "> banan\nok", null))
        add(c("quote: no space after the sign", entry("banan"), ">banan", null))
        add(c("quote: indented", entry("banan"), "  > banan", null))
        add(c("quote: nested", entry("banan"), ">> banan", null))
        add(c("quote: own line after a quote", entry("banan"), "> cytat\nbanan", "banan"))
        add(c("quote: own line before a quote", entry("banan"), "banan\n> cytat", "banan"))
        add(c("quote: mention of the sign in the middle is text", entry("banan"), "a > banan", "banan"))
        add(c("url: word in an address", entry("banan"), "https://banan.pl/x", null))
        add(c("url: www", entry("banan"), "www.banan.pl", null))
        add(c("url: word next to an address", entry("banan"), "zobacz http://x.pl banan", "banan"))
        add(c("url: upper case scheme", entry("banan"), "HTTPS://BANAN.PL/a", null))
        add(c("url: in brackets", entry("banan"), "(https://banan.pl/a) tak", null))
        add(c("mention: a name", entry("banan"), "@banan", null))
        add(c("mention: a name then the word", entry("banan"), "@banan banan", "banan"))
        add(c("mention: glued to a letter is not a mention", entry("banan"), "mail@banan", "banan"))
        add(c("mention: with a dash", entry("banan"), "@jan-banan co", null))
        add(c("hashtag: counts as a word", entry("banan"), "#banan", "banan"))
        add(c("hashtag: glued to a word", entry("banan"), "to#banan", "banan"))
        add(c("hashtag: two words stay two", entry("banan"), "#ban #an", null))

        val zly = entry("zly pies", kind = phrase)
        add(c("phrase: consecutive", zly, "to zly pies", "zly pies"))
        add(c("phrase: comma between", zly, "zly, pies", "zly, pies"))
        add(c("phrase: dot between", zly, "zly. pies", "zly. pies"))
        add(c("phrase: newline between", zly, "zly\npies", "zly\npies"))
        add(c("phrase: other order", zly, "pies zly", null))
        add(c("phrase: gap word", zly, "zly maly pies", null))
        add(c("phrase: inflected last word", zly, "zly pieskiem", "zly pieskiem"))
        add(c("phrase: first word only", zly, "to zly", null))
        add(c("phrase: diacritics", entry("źle się czuje", kind = phrase), "zle sie czuje", "zle sie czuje"))
        add(c("phrase: upper case", zly, "ZLY PIES", "ZLY PIES"))
        add(c("phrase: six words", entry("a b c d e f", kind = phrase, match = exact), "x a b c d e f y", "a b c d e f"))
        add(c("phrase: seven words are refused", entry("a b c d e f g", kind = phrase, match = exact), "a b c d e f g", null))
        add(c("phrase: one word is not a phrase", entry("pies", kind = phrase), "pies", null))
        add(c("phrase: no barrier across a quote", zly, "zly\n> cytat\npies", null))
        add(c("phrase: no barrier across a link", zly, "zly https://x.pl pies", null))
        add(c("phrase: exact mode", entry("zly pies", exact, kind = phrase), "zly pieskiem", null))
        add(c("phrase: short first word is exact", entry("ala ma kota", kind = phrase), "ala ma kotami", "ala ma kotami"))
        add(c("phrase: shared word with another phrase", entry("pies zly", kind = phrase), "zly pies", null))
        add(Case("phrase: not across title and body", listOf(zly), "", null, post("zly", "pies")))
        add(Case("phrase: inside the title", listOf(zly), "", "zly pies", post("to zly pies", "reszta")))

        add(c("exception: equal word", entry("banan", contains, exceptions = listOf("bananowy")), "bananowy", null))
        add(c("exception: other form still hits", entry("banan", contains, exceptions = listOf("bananowy")), "bananowa", "bananowa"))
        add(c("exception: covers the inflection", entry("ciota", exceptions = listOf("ciotka")), "ciotkami", null))
        add(c("exception: base still hits", entry("ciota", exceptions = listOf("ciotka")), "ciota", "ciota"))
        add(c("exception: diacritics", entry("banan", contains, exceptions = listOf("żółtybanan")), "zoltybanan", null))
        add(c("exception: upper case", entry("banan", contains, exceptions = listOf("BANANOWY")), "bananowy", null))
        add(c("exception: two words in context", entry("banan", exceptions = listOf("zielony banan")), "zielony banan", null))
        add(c("exception: two words, other context", entry("banan", exceptions = listOf("zielony banan")), "dojrzaly banan", "banan"))
        add(c("exception: gap breaks the context", entry("banan", exceptions = listOf("zielony banan")), "zielony i banan", "banan"))
        add(c("exception: context after the hit", entry("banan", exceptions = listOf("banan split")), "banan split", null))
        add(c("exception: context on both sides", entry("banan", exceptions = listOf("zielony banan split")), "zielony banan split", null))
        add(c("exception: another hit in the same text survives", entry("banan", exceptions = listOf("zielony banan")), "zielony banan i banan", "banan"))
        add(c("exception: contains with a prefix before", entry("banan", contains, exceptions = listOf("superbananowy")), "superbananowy", null))
        add(c("exception: shorter exception does not cover", entry("banan", contains, exceptions = listOf("ban")), "bananowy", "bananowy"))
        add(c("exception: on a phrase token", entry("zly pies", kind = phrase, exceptions = listOf("pieskiem")), "zly pieskiem", null))

        add(Case("list: disabled entry", listOf(entry("banan", enabled = false)), "banan", null))
        add(Case("list: snoozed entry", listOf(entry("banan", snoozeUntil = NOW + kotlin.time.Duration.parse("1h"))), "banan", null))
        add(Case("list: expired snooze", listOf(entry("banan", snoozeUntil = NOW - kotlin.time.Duration.parse("1s"))), "banan", "banan"))
        add(Case("list: scope posts, comment", listOf(entry("banan", scope = WatchScope.Posts)), "banan", null))
        add(Case("list: scope posts, post", listOf(entry("banan", scope = WatchScope.Posts)), "", "banan", post(null, "banan")))
        add(Case("list: scope comments, post", listOf(entry("banan", scope = WatchScope.Comments)), "", null, post(null, "banan")))
        add(Case("list: scope comments, comment", listOf(entry("banan", scope = WatchScope.Comments)), "banan", "banan"))
        add(Case("list: title counts for a post", listOf(entry("banan")), "", "banan", post("banan w tytule", "inne")))
        add(Case("list: invalid entry is skipped", listOf(entry("a")), "a", null))
        add(Case("list: contains guard through validation", listOf(entry("kot", contains)), "kot", null))
        add(Case("list: empty list", emptyList(), "banan", null))
        add(Case("list: empty text", listOf(entry("banan")), "", null))
        add(Case("list: only punctuation", listOf(entry("banan")), "!!! ??? ...", null))

        val spam = entry("spam.pl", kind = EntryKind.Domain)
        add(c("domain: plain link", spam, "https://spam.pl/x", "https://spam.pl/x"))
        add(c("domain: www link", spam, "https://www.spam.pl", "https://www.spam.pl"))
        add(c("domain: subdomain", spam, "http://sub.spam.pl/a", "http://sub.spam.pl/a"))
        add(c("domain: other registrable part", spam, "https://notspam.pl", null))
        add(c("domain: as a subdomain of another host", spam, "https://spam.pl.evil.com", null))
        add(c("domain: bare host", spam, "wejdz na spam.pl i zobacz", "spam.pl"))
        add(c("domain: with port", spam, "https://spam.pl:8080/", "https://spam.pl:8080/"))
        add(c("domain: user info", spam, "https://jan@spam.pl", "https://jan@spam.pl"))
        add(c("domain: upper case", spam, "HTTPS://SPAM.PL", "HTTPS://SPAM.PL"))
        add(c("domain: entry written as a link", entry("https://www.spam.pl/page", kind = EntryKind.Domain), "https://spam.pl", "https://spam.pl"))
        add(c("domain: in a quoted line", spam, "> https://spam.pl", null))
        add(c("domain: the word is not a domain", entry("spam"), "https://spam.pl", null))
        add(c("domain: exception host", entry("spam.pl", kind = EntryKind.Domain, exceptions = listOf("ok.spam.pl")), "https://ok.spam.pl", null))
        add(c("domain: exception leaves the rest", entry("spam.pl", kind = EntryKind.Domain, exceptions = listOf("ok.spam.pl")), "https://zle.spam.pl", "https://zle.spam.pl"))
        add(c("domain: no dot is no domain", entry("spam", kind = EntryKind.Domain), "https://spam.pl", null))
        add(c("domain: trailing punctuation", spam, "zobacz https://spam.pl.", "https://spam.pl"))
        add(c("domain: in brackets", spam, "(https://spam.pl/a)", "https://spam.pl/a"))
        add(c("domain: other tld", spam, "https://spam.com", null))
        add(Case("domain: scope posts, comment", listOf(entry("spam.pl", kind = EntryKind.Domain, scope = WatchScope.Posts)), "https://spam.pl", null))
    }

    @Test
    fun theTableHasAtLeast150Cases() {
        assertTrue(cases.size >= 150, "only ${cases.size} cases")
    }

    @Test
    fun everyCase() {
        val failures = ArrayList<String>()
        for (case in cases) {
            val content = case.content ?: comment(case.text)
            val result = scan(case.entries, content)
            val got = result.hits.firstOrNull()?.matched
            if (got != case.matched) failures += "${case.name}: expected ${case.matched?.escaped()} got ${got?.escaped()} (hits ${result.hits.size})"
        }
        assertEquals(emptyList(), failures)
    }

    private fun String.escaped(): String = buildString {
        for (ch in this@escaped) if (ch.code in 32..126) append(ch) else append("\\u").append(ch.code.toString(16).padStart(4, '0'))
    }
}
