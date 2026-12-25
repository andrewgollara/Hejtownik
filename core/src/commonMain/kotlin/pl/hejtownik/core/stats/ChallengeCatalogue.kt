package pl.hejtownik.core.stats

enum class ChallengeDirection { Up, Down, Measurement }

data class Challenge(
    val tag: String,
    val routeSegment: String,
    val unit: String,
    val direction: ChallengeDirection,
    val decimals: Int,
    val community: String,
    val addPath: String,
    val extraTags: List<String> = emptyList(),
    val secondaryUnit: String? = null,
    val hasCheck: Boolean = true,
)

object ChallengeCatalogue {
    const val version: Int = 1

    val challenges: List<Challenge> = listOf(
        counter("rowerowyrownik", "km", ChallengeDirection.Up, 0, "rowerowy-rownik"),
        counter("sztafeta", "km", ChallengeDirection.Up, 2, "sztafeta", extra = listOf("bieganie")),
        counter("ksiezycowyspacer", "km", ChallengeDirection.Down, 2, "ksiezycowy-spacer"),
        counter("stacjonarnyrownik", "km", ChallengeDirection.Up, 0, "stacjonarny-rownik"),
        counter("pompujwpoprzekziemi", "powt.", ChallengeDirection.Down, 0, "sport"),
        counter("rokmedytacji", "min", ChallengeDirection.Down, 0, "rozwoj"),
        counter("deskaprzezrok", "sek", ChallengeDirection.Down, 0, "sport"),
        counter("kaloryferniebojler", "powt.", ChallengeDirection.Up, 0, "sport"),
        counter("przysiadznaolimpie", "powt.", ChallengeDirection.Up, 0, "sport"),
        counter("pletwalztwarogu", "g", ChallengeDirection.Down, 0, "hydepark"),
        counter("plyniemydojadraziemi", "m", ChallengeDirection.Down, 0, "hydepark", extra = listOf("plywanie")),
        counter("oceankrwi", "ml", ChallengeDirection.Up, 0, "krwiodawstwo", extra = listOf("krwiodawstwo", "barylkakrwi")),
        Challenge(
            tag = "bębensmalcu",
            routeSegment = "b%C4%99bensmalcu",
            unit = "kg",
            secondaryUnit = "cm",
            direction = ChallengeDirection.Measurement,
            decimals = 1,
            community = "chudnijzhejto",
            addPath = "/b%C4%99bensmalcu/add_custom",
            extraTags = listOf("swiniobicie"),
            hasCheck = false,
        ),
    )

    private fun counter(tag: String, unit: String, direction: ChallengeDirection, decimals: Int, community: String, extra: List<String> = emptyList()) =
        Challenge(tag, tag, unit, direction, decimals, community, "/$tag/add", extra)

    fun byTag(raw: String): Challenge? {
        val key = fold(raw)
        if (key.isEmpty()) return null
        return challenges.firstOrNull { fold(it.tag) == key }
    }

    internal fun fold(raw: String): String = raw.trim().removePrefix("#").lowercase().map { foldLetter(it) }.joinToString("")

    private fun foldLetter(c: Char): Char = when (c) {
        'ą' -> 'a'
        'ć' -> 'c'
        'ę' -> 'e'
        'ł' -> 'l'
        'ń' -> 'n'
        'ó' -> 'o'
        'ś' -> 's'
        'ź', 'ż' -> 'z'
        else -> c
    }
}
