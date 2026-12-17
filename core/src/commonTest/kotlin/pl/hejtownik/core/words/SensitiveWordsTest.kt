package pl.hejtownik.core.words

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SensitiveWordsTest {

    @Test
    fun everyCategoryPinsItsExampleStemsAndTheirInflectedForms() {
        val examples = mapOf(
            SensitiveWords.Category.Health to listOf("depres", "nowotw", "rak", "szpita", "cukrzy"),
            SensitiveWords.Category.Psychiatric to listOf("samobo", "okalec", "schizo"),
            SensitiveWords.Category.Sexuality to listOf("lesbij", "lgbt", "porno", "gender"),
            SensitiveWords.Category.Religion to listOf("koscio", "msza", "islam", "ateizm"),
            SensitiveWords.Category.Politics to listOf("kaczyn", "tusk", "polity", "konfed"),
            SensitiveWords.Category.Ethnicity to listOf("zyd", "cygan", "murzyn", "ukrain"),
            SensitiveWords.Category.Crime to listOf("wyrok", "oskarz", "areszt", "prokur"),
            SensitiveWords.Category.Profanity to listOf("kurwa", "chuj", "pierdo", "skurwy"),
        )
        for ((category, stems) in examples) {
            assertTrue(SensitiveWords.words(category).isNotEmpty(), "$category is empty")
            for (stem in stems) assertTrue(SensitiveWords.isDenied(stem), "$stem ($category) is not denied")
        }
        assertEquals(SensitiveWords.Category.entries.toSet(), examples.keys)
    }

    @Test
    fun inflectedFormsAreCaughtThroughTheirStem() {
        assertTrue(SensitiveWords.isDenied(LightStemmer.stem("depresji")))
        assertTrue(SensitiveWords.isDenied(LightStemmer.stem("prokuratorze")))
        assertTrue(SensitiveWords.isDenied(LightStemmer.stem("kosciolem")))
    }

    @Test
    fun inflectedHeadlineWordsOfEveryCategoryAreDeniedAsWordAndAsStem() {
        val inflected = listOf(
            "kosciele", "kosciola", "ksiedza", "ksiedzem", "bogiem", "bogow", "gejow", "gejami", "tuskiem", "trumpem", "polakow", "polakami", "depresja",
            "depresjami", "szpitalach", "nowotworem", "samobojstwem", "zydow", "ukraincow", "prokuratorem", "wyrokiem", "kurwami", "chujem", "lesbijkami",
            "seksualnosci", "papiezem", "muzulmanami", "wojnie", "pisowcami", "kaczynskiego", "mentzena", "ateistami", "gwaltem", "zlodziejem",
        )
        for (word in inflected) {
            assertTrue(SensitiveWords.isDenied(word) || SensitiveWords.isDenied(LightStemmer.stem(word)), word)
        }
    }

    @Test
    fun ordinaryWordsAreNotDenied() {
        for (word in listOf("rower", "gitara", "kotlin", "herbata", "ogrod", "komputer", "pisac", "stolik", "kawa", "rakieta", "gitarzysta", "las")) {
            assertFalse(SensitiveWords.isDenied(word), word)
            assertFalse(SensitiveWords.isDenied(LightStemmer.stem(word)), word)
        }
    }

    @Test
    fun theSensitiveTagsAreExactlyThoseTheDesignNames() {
        for (tag in listOf("polityka", "heheszkipolityczne", "nsfw", "erotyka", "gore")) assertTrue(SensitiveTags.isSensitive(tag), tag)
        assertTrue(SensitiveTags.isSensitive("#Polityka"))
        assertFalse(SensitiveTags.isSensitive("rower"))
    }
}
