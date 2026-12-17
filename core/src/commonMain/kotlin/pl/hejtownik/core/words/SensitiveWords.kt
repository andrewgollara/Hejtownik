package pl.hejtownik.core.words

object SensitiveWords {

    const val VERSION = 2

    enum class Category { Health, Psychiatric, Sexuality, Religion, Politics, Ethnicity, Crime, Profanity }

    private val byCategory: Map<Category, List<String>> = mapOf(
        Category.Health to words(
            """depresja depresji depresyjny nowotwor nowotwory rak raka raku chemioterapia radioterapia choroba choroby chory chora chorzy leczenie
            szpital szpitalu diagnoza diagnoza cukrzyca cukrzyk nerwica adhd autyzm autystyczny astma alergia alergik covid koronawirus szczepionka
            szczepienie antydepresanty leki lekarz lekarze uzaleznienie uzalezniony alkoholizm alkoholik narkotyki narkoman hiv aids bezplodnosc
            ciaza ciazy ciaze poronienie anoreksja bulimia otylosc migrena epilepsja stwardnienie niepelnosprawny niepelnosprawnosc inwalida
            rehabilitacja operacja onkologia onkolog zawal udar sepsa grypa terapia terapeuta zdrowie zdrowotny dializa wirus zakazenie""",
        ),
        Category.Psychiatric to words(
            """samobojstwo samobojca samobojcze samobojczy samoboj okaleczanie okaleczenie schizofrenia schizofrenik dwubiegunowa psychoza psychiatra
            psychiatryczny psycholog zaburzenia zaburzenie trauma traumatyczny ptsd lek lekowy ataki panika paniczny myslisamobojcze powiesic
            powiesil zabic odebrac depresyjne stany nerwicowy psychika psychiczny psychicznie""",
        ),
        Category.Sexuality to words(
            """gej geje gejem lesbijka lesbijki lgbt lgbtq biseksualny biseksualna transseksualny transseksualista transplciowy transplciowa
            niebinarny homoseksualny homoseksualista heteroseksualny orientacja tozsamosc plciowa seks seksualny seksualna seksualnosc porno
            pornografia pornol erotyka erotyczny gender queer aseksualny pedofil pedofilia prostytutka prostytucja onanizm masturbacja
            kochanek kochanka romans zdrada zdradzac kutas penis pochwa piersi cycki orgazm antykoncepcja aborcja""",
        ),
        Category.Religion to words(
            """kosciol kosciola koscielny ksiadz ksieza msza mszy biblia biblii bog boga bogu boze modlitwa modlic papiez islam islamski muzulmanin
            muzulmanie muzulmanski meczet koran ateizm ateista ateisci wiara wierzacy wierzacych chrzescijanin chrzescijanstwo katolik katolicki
            katolicyzm judaizm synagoga buddyzm hinduizm jehowy parafia sakrament spowiedz religia religijny religijna grzech diabel szatan
            zbawienie krzyz zakonnica biskup kardynal rabin imam""",
        ),
        Category.Politics to words(
            """polityka polityczny polityczna polityk politycy rzad rzadu opozycja wybory wyborcy glosowanie prawica lewica lewak lewactwo
            pisowiec pisowcy platforma konfederacja konfederaci psl razem kaczynski tusk morawiecki duda mentzen braun bosak zandberg holownia
            trzaskowski ziobro nawrocki putin trump biden zelenski lukaszenka orban sejm senat premier prezydent partia partie libertarianin
            konserwatysta konserwatyzm komunista komunizm faszysta faszyzm nazista nazizm socjalizm socjalista liberalizm lewicowy prawicowy
            korwin pis ruskie wojna wojny front agresja aneksja""",
        ),
        Category.Ethnicity to words(
            """zyd zydzi zydowski zydostwo cygan cyganie murzyn murzyni arab arabowie arabski ukrainiec ukraincy rosjanin rosjanie rusek ruscy
            niemiec niemcy niemiecki szwab azjata chinczyk chinczycy polak polacy polka polski uchodzca uchodzcy imigrant imigranci
            banderowiec ukrop kacap czarnuch bialas narodowosc rasa rasizm rasista antysemityzm antysemita holokaust""",
        ),
        Category.Crime to words(
            """wyrok wyroki oskarzony oskarzenie oskarzyc areszt aresztowany prokurator prokuratura wiezienie wiezien skazany skazac przestepca
            przestepstwo zbrodnia zbrodniarz morderstwo morderca zabojstwo gwalt gwalciciel kradziez zlodziej napad bandyta sad sadowy sedzia
            adwokat proces rozprawa policja policjant mandat grzywna kara dilerka diler narkotykowy""",
        ),
        Category.Profanity to words(
            """kurwa kurwy kurwie kurwic chuj chuja chuje chujowy pierdol pierdolic pierdolony pierdolone jebac jebany jebane jebnac skurwysyn
            cipa cipka pizda pizdy gowno gowniany szmata szmaty debil debile idiota idioci kretyn cholera cholerny dziwka dziwki suka suki
            sukinsyn frajer ciota pedal pedaly cwel""",
        ),
    )


    private val roots: List<String> = words(
        """depres nowotw chemiot radiot chorob szpita diagnoz cukrzy nerwic autyz antydep szczepi uzalez alkohol narkot bezplod poronie anorek bulimi otyl
        migren epileps stwardn niepelnospr rehabil onkolo terapi dializ zakazen covid koronaw samobo okalecz schizof psychoz psychiat psycholog zaburzen
        traum ptsd psychic lesbij lgbt biseks transsek transpl niebin homosek heterosek seksu porno erotyk erotycz aseks pedofil prostytu onaniz masturb
        orgazm antykonc aborcj gejow gejom gejam gejac gejem kosci ksiedz ksiadz ksieza biblij modli papiez papies islam muzulm meczet ateiz ateis wierzac
        chrzescij katolic katolik judaiz synagog buddyz hinduiz jehow parafi sakram spowied religi grzech diabl szatan zbawi zakonni biskup kardyn bogiem
        bogow bogowi politi polityk opozycj glosowa prawic lewic lewac pisow konfeder kaczyn tusk morawie mentzen bosak zandber holown trzaskow ziobr
        nawrock putin trump biden zelensk lukaszen orban sejm senat prezyden libertar konserw komunis faszy nazist nazizm socjal liberal korwin
        aneksj agresj wojnie wojne wojny wojnac zydow zydzi zydos cygan murzyn arab ukrain rosjan rusek ruscy niemc niemie szwab azjat chinczy polak polsk
        uchodz imigr bander kacap czarnuch rasiz rasis antysem holokau wyrok oskarz areszt prokura wiezien skazan skazac przestep zbrodn morder
        zabojst gwalc gwalt kradzi zlodzi bandyt sadow sedzi adwoka rozpraw policj mandat grzywn diler narkoty kurw chuj pierdol jeba jebn jebi skurwy cipa
        cipk pizd gowno gowni szmat debil idiot kretyn cholera cholern dziwk sukin frajer ciota pedal cwel""",
    )

    private val denied: Set<String> = buildSet {
        byCategory.values.flatten().forEach { word ->
            add(word)
            add(LightStemmer.stem(word))
        }
    }

    fun isDenied(foldedOrStem: String): Boolean = foldedOrStem in denied || roots.any { foldedOrStem.startsWith(it) }

    fun words(category: Category): List<String> = byCategory.getValue(category)

    val allStems: Set<String> get() = denied

    private fun words(text: String): List<String> =
        text.split(Regex("\\s+")).filter { it.isNotEmpty() }.map { WordFolding.fold(it) }.distinct()
}
