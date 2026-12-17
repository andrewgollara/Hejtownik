package pl.hejtownik.core.model

import pl.hejtownik.core.words.WordFolding

const val TINDER_MIN_RANK_EXCLUSIVE = "Kompan"

object RankLadder {

    val names: List<String> = listOf(
        "Statysta", "Debiutant", "Praktykant", "Kompan", "Specjalista", "Zawodowiec", "Twórca", "Koneser", "Gwiazdor", "Wirtuoz",
        "Inspirator", "Mocarz", "Sum", "Tytan", "Kosmonauta", "Osobistość", "Fenomen", "Autorytet", "Gruba ryba", "Fanatyk",
        "GURU", "LIDER", "MISTRZ", "IKONA", "LEGENDA", "Ω",
    )

    private val folded: Map<String, Int> = names.mapIndexed { index, name -> WordFolding.fold(name) to index }.toMap()

    fun indexOf(rank: String?): Int? {
        val key = WordFolding.fold(rank.orEmpty().trim())
        if (key.isEmpty()) return null
        return folded[key]
    }

    fun isAbove(rank: String?, than: String): Boolean {
        val mine = indexOf(rank) ?: return false
        val other = indexOf(than) ?: return false
        return mine > other
    }
}
