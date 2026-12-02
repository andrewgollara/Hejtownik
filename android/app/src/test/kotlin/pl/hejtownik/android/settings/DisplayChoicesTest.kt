package pl.hejtownik.android.settings

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import pl.hejtownik.designsystem.theme.DisplayScale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DisplayChoicesTest {

    @Test
    fun theStoredWordsAreFixedAndAnythingElseIsTheDefault() {
        assertEquals(listOf("system", "small", "normal", "large", "extra_large"), FontSizeChoice.entries.map { it.stored })
        assertEquals(listOf("compact", "normal", "comfortable"), InterfaceSizeChoice.entries.map { it.stored })
        for (choice in FontSizeChoice.entries) assertEquals(choice, FontSizeChoice.fromStored(choice.stored))
        for (choice in InterfaceSizeChoice.entries) assertEquals(choice, InterfaceSizeChoice.fromStored(choice.stored))
        for (stored in listOf(null, "", "huge", "LARGE")) {
            assertEquals(FontSizeChoice.System, FontSizeChoice.fromStored(stored), "font, stored=$stored")
            assertEquals(InterfaceSizeChoice.Normal, InterfaceSizeChoice.fromStored(stored), "interface, stored=$stored")
        }
    }

    @Test
    fun theSystemFontSizeIsNoOverrideAndTheOthersGrowInSteps() {
        assertNull(FontSizeChoice.System.scale)
        val scales = FontSizeChoice.entries.mapNotNull { it.scale }
        assertEquals(scales.sorted(), scales, "small < normal < large < extra large")
        assertEquals(1f, FontSizeChoice.Normal.scale)
        assertTrue(FontSizeChoice.ExtraLarge.scale!! <= 1.5f, "the largest step stays one the layouts are checked at")
        assertEquals(1f, InterfaceSizeChoice.Normal.scale)
        assertTrue(InterfaceSizeChoice.Compact.scale < 1f && InterfaceSizeChoice.Comfortable.scale > 1f)
    }

    @Test
    fun theDefaultDisplayChangesNothing() {
        val phone = Density(density = 2.75f, fontScale = 1.3f)
        val shown = DisplayScale.Default.apply(phone)
        assertEquals(2.75f, shown.density)
        assertEquals(1.3f, shown.fontScale, "the phone's own font size is followed")
    }

    @Test
    fun anExplicitFontSizeReplacesThePhonesAndTheInterfaceSizeScalesTheDpWithoutTouchingTheText() {
        val phone = Density(density = 2f, fontScale = 1.0f)
        val shown = DisplayScale(fontScale = 1.3f, interfaceScale = 1.12f).apply(phone)
        assertEquals(2f * 1.12f, shown.density, 1e-4f)

        assertEquals(1.3f * 2f, shown.fontScale * shown.density, 1e-4f)

        assertEquals(100.dp.value * 2f * 1.12f, with(shown) { 100.dp.toPx() }, 1e-3f)
    }

    @Test
    fun theFontSizeIsKeptWithinWhatTheLayoutsAreCheckedAt() {
        assertEquals(DisplayScale.MaxFontScale, DisplayScale.Default.apply(Density(density = 2f, fontScale = 3f)).fontScale, "a phone at 300% is held at the limit")
        assertEquals(DisplayScale.MaxFontScale, DisplayScale(fontScale = 9f).apply(Density(2f, 1f)).fontScale)
        assertEquals(DisplayScale.MinFontScale, DisplayScale(fontScale = 0.1f).apply(Density(2f, 1f)).fontScale)
    }

    @Test
    fun aTapTargetStaysFortyEightDpOnTheScreenAtEveryInterfaceSize() {
        for (choice in InterfaceSizeChoice.entries) {
            val scale = DisplayScale(interfaceScale = choice.scale)
            assertEquals(48f, scale.minTouchTarget().value * choice.scale, 1e-3f, "$choice")
        }
        assertEquals(48.dp, DisplayScale.Default.minTouchTarget())
    }

    @Test
    fun theLocalSettingsMapToTheDisplayScale() {
        assertEquals(DisplayScale.Default, LocalSettings().toDisplayScale())
        val chosen = LocalSettings(fontSize = FontSizeChoice.Large, interfaceSize = InterfaceSizeChoice.Compact).toDisplayScale()
        assertEquals(DisplayScale(fontScale = FontSizeChoice.Large.scale, interfaceScale = InterfaceSizeChoice.Compact.scale), chosen)
    }

    @Test
    fun theFontSizeSliderHasTheFourOwnSizesInOrderAndTheSystemSizeIsNotOnIt() {
        assertEquals(listOf(FontSizeChoice.Small, FontSizeChoice.Normal, FontSizeChoice.Large, FontSizeChoice.ExtraLarge), FontSizeChoice.SliderSteps)
        assertNull(FontSizeChoice.System.sliderIndex, "\"Jak w telefonie\" is the switch above the slider, not a tick")
        assertEquals(listOf(0, 1, 2, 3), FontSizeChoice.SliderSteps.map { it.sliderIndex })
        for (choice in FontSizeChoice.SliderSteps) assertEquals(choice, FontSizeChoice.fromSliderIndex(choice.sliderIndex!!))
    }

    @Test
    fun aSliderIndexOutsideTheTicksIsHeldToTheNearestOne() {
        assertEquals(FontSizeChoice.Small, FontSizeChoice.fromSliderIndex(-3))
        assertEquals(FontSizeChoice.ExtraLarge, FontSizeChoice.fromSliderIndex(9))
    }

    @Test
    fun theSliderStartsFromTheTickNearestToThePhonesTextSizeWhenTheSystemSizeIsTurnedOff() {
        assertEquals(FontSizeChoice.Normal, FontSizeChoice.nearestTo(1.0f))
        assertEquals(FontSizeChoice.Small, FontSizeChoice.nearestTo(0.85f))
        assertEquals(FontSizeChoice.Small, FontSizeChoice.nearestTo(0.7f), "below the smallest tick is the smallest")
        assertEquals(FontSizeChoice.Large, FontSizeChoice.nearestTo(1.15f))
        assertEquals(FontSizeChoice.Large, FontSizeChoice.nearestTo(1.2f))
        assertEquals(FontSizeChoice.ExtraLarge, FontSizeChoice.nearestTo(1.3f))
        assertEquals(FontSizeChoice.ExtraLarge, FontSizeChoice.nearestTo(2.0f), "above the largest tick is the largest")
        for (choice in FontSizeChoice.SliderSteps) assertEquals(choice, FontSizeChoice.nearestTo(choice.scale!!))
    }
}
