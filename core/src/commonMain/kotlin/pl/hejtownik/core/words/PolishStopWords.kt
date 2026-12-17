package pl.hejtownik.core.words

object PolishStopWords {

    private val words = """
        ale albo bardzo bez bylem byla bylo byli byly byc bedzie bede beda bedzie chyba ciebie cie czy czyli dla dlatego dlaczego dobrze dopiero
        dosc duzo gdy gdzie gdyby gdyz hejto hejtu ich inne inny inna jak jakby jaki jaka jakie jako jednak jego jej jeszcze jesli jezeli jest jestem
        jestes jestesmy sa juz kazdy kiedy kilka komentarz komentarze ktora ktore ktory ktorzy kto ktos lol mam masz maja mamy miec mial mialem
        moj moja moje moi moze mozna mozliwe mnie mi mowi mowic musi musze musisz musimy my mysle nad nam nami nas nasz nasza nasze nawet nic nich
        nie niech niego niej niemu nim nigdy ona one oni ono on obok oraz od ono ok okolo owszem po pod podczas poniewaz potem pozniej post
        posty przed przez przy raczej raz razem sie sobie soba swoj swoja swoje tak takze taki taka takie tam tego tej tem ten teraz tez tylko
        tu tutaj twoj twoja twoje twoi ty tych tym tymi to tobie ta te tez wiec wiecej wlasnie wpis wpisy wszyscy wszystko wszystkie wszedzie
        wtedy wy wam was wasz za zaraz zawsze zeby zebym znowu zeby zas ze zadny zadna zadne plus xd xdd xddd haha hehe nadal ktos cos czegos
        czemu czym czego kogo komu kim jaka jakiego jakim jacy ile ilu kazda kazde kazdej niz niby natomiast oczywiscie pewnie prawie
        potrzeba ponad pomiedzy miedzy poza wobec zamiast zdecydowanie trzeba mozesz moge mogl mogla chce chcesz chcialem chcial bo wlasciwie
        poprostu prostu wydaje widze wiem wiesz wiedziec cala caly cale calej jedna jeden jedno jednego dwa dwie trzy cztery pare kolejny
        kolejna kolejne pierwszy pierwsza ostatni ostatnia nowy nowa nowe jakos nikt nikogo dzis dzisiaj wczoraj jutro rok roku lat lata
        dzien dnia godzina czas czasu raz razy ludzie ludzi czlowiek rzecz rzeczy sprawa sprawy tego tych wasze
    """.trimIndent().split(Regex("\\s+")).filter { it.isNotEmpty() }.map { WordFolding.fold(it) }.toHashSet()

    fun isStopWord(folded: String): Boolean = folded in words

    val size: Int get() = words.size
}
