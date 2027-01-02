package pl.hejtownik.core.watch

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WatchFalsePositiveTest {

    private val starter = WatchStarterSet.entries()

    private val innocentWords = listOf(
        "sukienka", "sukienki", "suknia", "sukces", "sukcesy", "ciotka", "ciotki", "ciocia", "dziwny", "dziwna", "dziwić", "dziwi", "dziwactwo",
        "debiut", "debiutant", "debiutancki", "idiom", "idiomatyczny", "idea", "kret", "krety", "kretowisko", "szmaragd", "szmaragdowy", "pedagog",
        "pedagogika", "pedantyczny", "kurier", "kurs", "kursy", "kura", "kury", "kurczak", "kurtka", "kurator", "kuracja", "kurort", "kurczę",
        "cholewka", "cholesterol", "chlopak", "chodnik", "chuligan", "chustka", "chusta", "cipher", "pizza", "pizzeria", "gonitwa", "frajda",
        "fraktal", "cwal", "cwiek", "jedwab", "jeden", "jedna", "pierwszy", "pierze", "pierścień", "pierniki", "perła", "psa", "opsa", "psy",
        "pies", "piesek", "dupleks", "duplikat", "dukat", "kutner", "kutia", "skurcz", "szal", "szmal", "szlak", "szkoła",
    )

    private val paragraphs = listOf(
        "Wczoraj poszedłem na spacer do parku i zobaczyłem starego kreta, który wygrzewał się na słońcu obok kępy szmaragdowej trawy.",
        "Moja ciotka uszyła mi sukienkę na wesele, a kuzyn przyniósł kurczaka z rożna i wielką miskę sałatki z pomidorów.",
        "Ten film miał swój debiut w zeszłym roku i od razu zdobył kilka nagród za reżyserię, scenariusz oraz za najlepszą muzykę.",
        "Dziwne, że pedagog szkolny nie zauważył, jak bardzo zmieniła się atmosfera w klasie po powrocie z wycieczki nad morze.",
        "Kurier przywiózł paczkę z kurtką i kilkoma książkami o historii idiomów, które zamówiłem w zeszłym tygodniu w księgarni internetowej.",
        "Na kursie gotowania nauczyłem się robić pierogi, naleśniki i zupę z cukinii, a potem zaprosiłem sąsiadów na kolację.",
        "Pies sąsiada szczekał całą noc, więc rano poszedłem porozmawiać z właścicielem psa i ustaliliśmy, że kupi mu nową budę.",
        "Rower elektryczny kosztuje sporo, ale oszczędza czas, bo do pracy dojeżdżam w dwadzieścia minut zamiast w godzinę autobusem.",
        "Wiadomości 5G, aparat 4K, ekran 3D, wyścig na 100 metrów, 24h na dobę i plik mp3 to zwykłe liczby i skróty.",
        "W kuchni pachniało świeżym chlebem, a na stole czekały dżem, masło, ser żółty i kubek gorącej herbaty z cytryną.",
        "Kto mi poleci dobrą książkę o astronomii? Chętnie przeczytam coś o gwiazdach, planetach i o tym, jak powstał wszechświat.",
        "Po deszczu wyszło słońce, nad łąką pojawiła się tęcza, a dzieci pobiegły do kałuży, żeby sprawdzić, jak głęboka jest woda.",
        "Pomóżcie, bo komputer znowu się zawiesza: system wolno się uruchamia, wentylator hałasuje i przeglądarka zjada całą pamięć.",
        "Spotkanie zespołu przeniesiono na czwartek, a prezentację przygotuje Ania razem z Tomkiem, który zna się na wykresach i tabelach.",
        "Nasz nowy sąsiad gra na gitarze, a jego córka uczy się skrzypiec, więc w bloku zrobiło się wreszcie trochę muzyki.",
        "Podobno jutro będzie zimno, ale w sobotę ma być już ciepło, więc wybieramy się nad jezioro na ryby i grilla.",
        "Oglądaliście ostatni mecz? Obrona zagrała świetnie, napastnik strzelił dwie bramki, a bramkarz obronił rzut karny w ostatniej minucie.",
        "Z lasu wyszła sarna i zatrzymała się przy drodze, a my staliśmy w ciszy, żeby jej nie spłoszyć, i robiliśmy zdjęcia.",
        "Zrobiłem remont łazienki własnymi rękami: wymieniłem płytki, zamontowałem nową umywalkę i pomalowałem ściany na kolor morski.",
        "To jest zwykły komentarz bez żadnych brzydkich słów, za to z cytatem z książki, linkiem https://example.com/strona i wzmianką @marek.",
        "Cena paliwa znowu wzrosła, ale i tak dojeżdżam samochodem, bo pociąg jest zatłoczony, a rower odpada przy takiej pogodzie.",
        "Czytam właśnie powieść o szmaragdowej wyspie, na której mieszka stary latarnik, jego pies i kilka wiecznie głodnych kotów.",
    )

    @Test
    fun theStarterSetHasNoHitInOrdinaryText() {
        val matcher = WatchMatcher.compile(starter)
        val failures = ArrayList<String>()
        for (p in paragraphs) matcher.scan(comment(p), NOW).hits.forEach { failures += "${it.entryId}: ${it.matched} in \"$p\"" }
        assertEquals(emptyList(), failures)
    }

    @Test
    fun theStarterSetHasNoHitOnInnocentWordsAlone() {
        val matcher = WatchMatcher.compile(starter)
        val failures = ArrayList<String>()
        for (w in innocentWords) {
            matcher.scan(comment(w), NOW).hits.forEach { failures += "${it.entryId}: ${it.matched} for \"$w\"" }
        }
        assertEquals(emptyList(), failures)
    }

    @Test
    fun theStarterSetStillCatchesItsOwnWordsAndInflections() {
        val matcher = WatchMatcher.compile(starter)
        for (text in listOf("ty kurwo", "to jest kurwa", "kurwami", "chujowy dzien", "debil", "k u r w a", "k.u.r.w.a", "kurw4")) {
            assertTrue(matcher.scan(comment(text), NOW).hits.isNotEmpty(), text)
        }
    }

    @Test
    fun scunthorpeStyleEmbeddingsDoNotHitAtTheDefaultModes() {
        val entries = listOf(entry("psa", MatchMode.Exact), entry("dupa"), entry("kot"), entry("pies"), entry("rak"), entry("gej"), entry("sex"), entry("ass"))
        val matcher = WatchMatcher.compile(entries)
        val failures = ArrayList<String>()
        for (w in listOf("opsa", "wypsa", "dupleks", "dupnik", "kotlet", "kotwica", "skotek", "rakieta", "rakiety", "terakota", "gejzer", "sexta", "class", "classic", "assassin", "kompas", "wypies", "opiesn")) {
            matcher.scan(comment(w), NOW).hits.forEach { failures += "${it.entryId} in $w" }
        }
        assertEquals(emptyList(), failures)
    }

    @Test
    fun theInflectedStemOfTheStarterRootsIsNotAnOrdinaryPolishWord() {
        val roots = starter.filter { it.match == MatchMode.Inflected }
        assertTrue(roots.size >= 5)
        val matcher = WatchMatcher.compile(roots)
        for (w in innocentWords) assertTrue(matcher.scan(comment(w), NOW).hits.isEmpty(), w)
    }

    @Test
    fun obfuscationLevelsDoNotInventHitsInOrdinaryText() {
        for (level in listOf(Obfuscation.Off, Obfuscation.Standard)) {
            val entries = listOf("banan", "kotek", "rower", "samochod").map { entry(it, obfuscation = level) }
            val matcher = WatchMatcher.compile(entries)
            val hits = paragraphs.flatMap { p -> matcher.scan(comment(p), NOW).hits.map { it.matched } }
            assertTrue(hits.all { it.startsWith("rower", ignoreCase = true) || it.startsWith("samochod", ignoreCase = true) }, hits.toString())
        }
    }
}
