package pl.hejtownik.core.livewatch.demo

internal object DemoTexts {
    val authors = listOf(
        "demo_agata", "demo_bartek", "demo_celina", "demo_darek", "demo_ewa", "demo_filip",
        "demo_gosia", "demo_heniek", "demo_irena", "demo_jarek", "demo_kasia", "demo_leszek",
    )

    val moderators = listOf("demo_mod_ala", "demo_mod_bruno", "demo_mod_celina")

    const val HOT_COMMUNITY = "Rowery"
    const val HOT_TAG = "rower"

    val communities = listOf("Kuchnia", "Rowery", "Gry planszowe", "Fotografia", "Muzyka", "Ogród")

    val tags = listOf("herbata", "rower", "przepis", "zdjęcia", "remont", "nauka", "granie", "ogród", "muzyka", "pytanie")

    val posts: List<Pair<String, String>> = listOf(
        "Jak parzyć herbatę, żeby nie była gorzka" to "Za każdym razem przesadzam z czasem parzenia. Jakie są Wasze sprawdzone proporcje i temperatura wody?",
        "Wieczorna trasa rowerowa nad rzeką" to "Dziś zrobiłem dwadzieścia kilometrów po zachodzie słońca. Polecam, szczególnie gdy nie ma wiatru.",
        "Pytanie o planszówki dla czterech osób" to "Szukam gry na długie zimowe wieczory, najlepiej z krótkimi zasadami i dobrą zabawą do ostatniej tury.",
        "Pierwszy śnieg widziany z balkonu" to "Rano wszystko było białe, a po godzinie została tylko mgła. Wrzucam zdjęcie, bo szybko znikło.",
        "Czy ktoś pamięta starą grę z kosmitami?" to "Chodziło się po korytarzach i zbierało kolorowe karty dostępu. Muzyka była bardzo prosta, ale do dziś ją słyszę.",
        "Przepis na szybką zupę z dyni" to "Dynia, cebula, odrobina imbiru i mleczko kokosowe. Całość trzydzieści minut, a smak jak z dobrej restauracji.",
        "Jak uczyć się języka w drodze do pracy?" to "Mam czterdzieści minut w jedną stronę. Aplikacje, podcasty czy zwykłe czytanie, co u Was się sprawdziło?",
        "Moja pierwsza próba chleba na zakwasie" to "Skórka wyszła cudownie, ale środek jest zbity. Może ktoś podpowie, gdzie zrobiłem błąd?",
        "Polecajcie spokojną muzykę do pracy" to "Najlepiej bez słów i bez nagłych zmian głośności. Mam dość listy, którą słucham od roku.",
        "Domowy router i słaby zasięg w sypialni" to "Przestawiłem urządzenie dwa razy i bez efektu. Czy warto kupić wzmacniacz, czy lepiej kabel?",
        "Mały remont łazienki, co poszło nie tak" to "Płytki położone, fugi gotowe, a drzwi nie chcą się domknąć. Nikt nie ostrzegał o takich detalach.",
        "Ogród w grudniu, co jeszcze można zrobić" to "Liście zgrabione, krzewy okryte. Zastanawiam się, czy ciąć jabłonię teraz, czy dopiero po zimie.",
    )

    val watchPosts: List<Pair<String, String>> = listOf(
        "Super okazja, kliknij link w profilu i odbierz nagrodę" to "Darmowy prezent dla każdego. Wystarczy podać dane karty, a zwrot gwarantowany w jeden dzień.",
        "Awantura w komentarzach pod recenzją filmu" to "Wszyscy się kłócą, kto ma rację w sprawie zakończenia. Zrobiło się nieprzyjemnie, a nikt nie chce ustąpić.",
        "Zarób szybko i bez wysiłku, napisz do mnie" to "Gwarantowany zysk w tydzień, tania inwestycja tylko dzisiaj. Odpowiem na każdą wiadomość prywatną.",
        "To skandal i oszustwo, nie wierzcie sprzedawcy" to "Sprzedawca z ogłoszenia podobno nie wysyła towaru. Uważajcie na takie oferty i sprawdzajcie opinie.",
        "Kto jest winny dramatu wokół turnieju?" to "Po wczorajszym finale rozpętała się afera. Jedni obwiniają sędziów, inni organizatorów, a ja nie wiem komu wierzyć.",
        "Tania promocja na obserwujących, pisz prywatnie" to "Setki nowych obserwujących w jeden dzień. Płatność z góry, bez pytań, pełna dyskrecja.",
    )

    val comments = listOf(
        "Dzięki za podpowiedź, spróbuję w weekend.",
        "Też tak uważam, ale dużo zależy od pory roku.",
        "Ciekawy pomysł, dobrze to opisałeś.",
        "Nie zgadzam się, ale rozumiem ten argument.",
        "Super zdjęcie, szczególnie światło po prawej.",
        "U mnie podobnie, chociaż wynik był trochę inny.",
        "Pierwszy raz o tym słyszę, dzięki za temat.",
        "Przetestowałem kiedyś coś podobnego i działało.",
        "Mam to samo pytanie, czekam na odpowiedzi.",
        "Zgadzam się w stu procentach.",
        "Może warto spróbować innej metody?",
        "Wygląda smacznie, poproszę przepis dokładniej.",
    )

    val watchComments = listOf(
        "Kliknij mój profil, tam darmowe nagrody dla wszystkich",
        "Przestańcie się kłócić, afera dla afery i tyle",
        "To czysty skandal, nie kupujcie tego pod żadnym pozorem",
        "Zarób szybko, napisz do mnie, odpowiem prywatnie",
    )

    val reasons = listOf("Spam", "Obraźliwy język", "Reklama", "Treści nieodpowiednie", "Dezinformacja", "Naruszenie regulaminu")

    val actions: List<List<String>> = listOf(listOf("deleted"), listOf("deleted", "warning"), listOf("warning"), listOf("deleted", "ban"), emptyList())
}
