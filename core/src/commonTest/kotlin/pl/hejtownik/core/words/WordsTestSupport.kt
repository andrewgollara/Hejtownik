package pl.hejtownik.core.words

import kotlin.random.Random

internal object Corpus {
    val sport = listOf(
        "rower", "bieganie", "maraton", "trening", "siłownia", "kolarstwo", "hantle", "kondycja", "wyścig", "rowerowy", "pływanie", "basen",
        "boisko", "mecz", "drużyna", "bramka", "sprint", "dystans", "rozgrzewka", "formy", "zawodnik", "turniej", "puchar", "skakanka",
        "wspinaczka", "narty", "łyżwy", "tenis", "piłka", "szosa",
    )
    val kuchnia = listOf(
        "zupa", "makaron", "piekarnik", "przepis", "pomidory", "czosnek", "patelnia", "ciasto", "sernik", "obiad", "kuchenka", "przyprawy",
        "bulion", "sałatka", "chleb", "masło", "mąka", "drożdże", "zakwas", "sos", "grill", "pieczeń", "naleśniki", "pierogi", "barszcz",
        "kotlet", "deser", "śniadanie", "kolacja", "marynata",
    )
    val technika = listOf(
        "kompilator", "serwer", "baza", "procesor", "klawiatura", "monitor", "programowanie", "algorytm", "biblioteka", "funkcja", "sieć",
        "router", "pamięć", "dysk", "laptop", "aktualizacja", "błąd", "wersja", "kod", "testy", "framework", "interfejs", "przeglądarka",
        "terminal", "skrypt", "plik", "kontener", "wdrożenie", "repozytorium", "gałąź",
    )
    val ogrod = listOf(
        "ogród", "kwiaty", "grządki", "nasiona", "podlewanie", "kompost", "warzywa", "szklarnia", "trawnik", "róże", "krzewy", "drzewka",
        "nawóz", "sadzonki", "motyka", "grabie", "altana", "płot", "kwietnik", "zioła", "tulipany", "jabłoń", "wiśnia", "żywopłot", "taczka",
        "konewka", "wiosna", "przymrozki", "plony", "doniczki",
    )
    val common = listOf(
        "pogoda", "weekend", "wakacje", "miasto", "kawa", "książka", "film", "muzyka", "podróż", "zakupy", "spacer", "wieczór", "rodzina",
        "praca", "dom", "przyjaciele",
    )

    fun text(random: Random, topic: List<String>, words: Int = 80, extra: List<String> = common): String =
        (1..words).joinToString(" ") { if (random.nextInt(100) < 70) topic.random(random) else extra.random(random) } + "."

    fun profile(random: Random, topic: List<String>, docs: Int = 6, minCount: Int = 2, stems: Int = 64): WordProfile {
        val builder = WordProfileBuilder(WordTokenizer())
        repeat(docs) { builder.addDocument(text(random, topic)) }
        return builder.build(stems, minCount)
    }
}
