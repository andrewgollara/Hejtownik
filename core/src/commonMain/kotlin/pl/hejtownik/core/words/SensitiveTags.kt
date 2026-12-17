package pl.hejtownik.core.words

object SensitiveTags {

    private val tags: Set<String> = listOf(
        "polityka", "heheszkipolityczne", "nsfw", "erotyka", "gore",
        "religia", "kosciol", "bekazpisu", "bekazlewactwa", "neuropa", "4konserwy", "wojna", "ukraina", "izrael", "palestyna",
        "aborcja", "lgbt", "samobojstwo", "depresja", "zdrowiepsychiczne", "seks", "porno", "przemoc", "wypadek",
    ).map { WordFolding.fold(it) }.toHashSet()

    fun isSensitive(tag: String): Boolean = WordFolding.fold(tag.trim().removePrefix("#")) in tags

    val names: Set<String> get() = tags
}
