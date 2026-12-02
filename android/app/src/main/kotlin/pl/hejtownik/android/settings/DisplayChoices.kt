package pl.hejtownik.android.settings

import pl.hejtownik.designsystem.theme.DisplayScale

enum class FontSizeChoice(val stored: String, val scale: Float?) {
    System("system", null),
    Small("small", 0.85f),
    Normal("normal", 1.0f),
    Large("large", 1.15f),
    ExtraLarge("extra_large", 1.3f),
    ;

    val sliderIndex: Int? get() = SliderSteps.indexOf(this).takeIf { it >= 0 }

    companion object {

        fun fromStored(value: String?): FontSizeChoice = entries.firstOrNull { it.stored == value } ?: System

        val SliderSteps: List<FontSizeChoice> = listOf(Small, Normal, Large, ExtraLarge)

        fun nearestTo(phoneScale: Float): FontSizeChoice = SliderSteps.minBy { kotlin.math.abs((it.scale ?: 1f) - phoneScale) }

        fun fromSliderIndex(index: Int): FontSizeChoice = SliderSteps[index.coerceIn(0, SliderSteps.lastIndex)]
    }
}

enum class InterfaceSizeChoice(val stored: String, val scale: Float) {
    Compact("compact", 0.9f),
    Normal("normal", 1.0f),
    Comfortable("comfortable", 1.12f),
    ;

    companion object {

        fun fromStored(value: String?): InterfaceSizeChoice = entries.firstOrNull { it.stored == value } ?: Normal
    }
}

fun LocalSettings.toDisplayScale(): DisplayScale = DisplayScale(fontScale = fontSize.scale, interfaceScale = interfaceSize.scale)

fun LocalSettings.withDefaultDisplay(): LocalSettings = copy(fontSize = FontSizeChoice.System, interfaceSize = InterfaceSizeChoice.Normal)
