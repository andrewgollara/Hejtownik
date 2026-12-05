package pl.hejtownik.android.ui.settings

import pl.hejtownik.android.settings.InterfaceSizeChoice
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PreviewPinningTest {

    @Test
    fun aTallWindowAtANormalTextAndInterfaceSizePinsThePreview() {
        assertTrue(shouldPinPreview(windowHeightDp = 1100f, textScale = 1f, interfaceSize = InterfaceSizeChoice.Normal))
        assertTrue(shouldPinPreview(windowHeightDp = 1100f, textScale = 1.1f, interfaceSize = InterfaceSizeChoice.Compact))
    }

    @Test
    fun aShortWindowDoesNotPinIt() {
        assertFalse(shouldPinPreview(windowHeightDp = 400f, textScale = 1f, interfaceSize = InterfaceSizeChoice.Normal))
        assertFalse(shouldPinPreview(windowHeightDp = 999f, textScale = 1f, interfaceSize = InterfaceSizeChoice.Normal))
    }

    @Test
    fun aLargeTextDoesNotPinItBecauseTheCardWouldTakeAThirdOfTheScreen() {
        assertFalse(shouldPinPreview(windowHeightDp = 1100f, textScale = 1.15f, interfaceSize = InterfaceSizeChoice.Normal))
        assertFalse(shouldPinPreview(windowHeightDp = 1100f, textScale = 1.3f, interfaceSize = InterfaceSizeChoice.Normal))
    }

    @Test
    fun theLargerInterfaceDoesNotPinItEither() {
        assertFalse(shouldPinPreview(windowHeightDp = 1100f, textScale = 1f, interfaceSize = InterfaceSizeChoice.Comfortable))
    }
}
