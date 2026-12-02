package pl.hejtownik.designsystem.text

class CharacterBudget private constructor(val length: Int, val max: Int) {

    val remaining: Int get() = max - length

    val isOver: Boolean get() = length > max

    val showsCounter: Boolean get() = length.toLong() * 100 >= max.toLong() * SHOW_FROM_PERCENT

    companion object {
        const val SHOW_FROM_PERCENT = 90

        fun of(text: String, max: Int): CharacterBudget {
            require(max > 0) { "max must be positive" }
            val trimmed = text.trim()
            return CharacterBudget(length = trimmed.codePointCount(0, trimmed.length), max = max)
        }
    }
}
