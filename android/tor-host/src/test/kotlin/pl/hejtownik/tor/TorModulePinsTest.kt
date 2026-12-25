package pl.hejtownik.tor

import kotlin.test.Test
import kotlin.test.assertEquals

class TorModulePinsTest {
    @Test
    fun theGeneratedPinsAreTheBytesOfTheReviewedAar() {
        val pins = TorModulePins.table
        assertEquals("0.4.9.18.1", TorModulePins.TOR_ANDROID_VERSION)
        assertEquals("0.4.9.18.1", pins.moduleVersion)
        assertEquals(listOf("arm64-v8a", "armeabi-v7a", "x86_64"), pins.pins.map { it.abi })
        assertEquals(TorModulePin("arm64-v8a", "2b75a5d76ee5baa739c1cf507252ce04f81d39fb3128117cf02e3c110598378e", 7_508_592), pins.forAbi("arm64-v8a"))
        assertEquals(TorModulePin("armeabi-v7a", "c88855fef9296d3419f6d283a606431d03dc8ea4fd68587a7fe982cd7a64b5fd", 6_747_876), pins.forAbi("armeabi-v7a"))
        assertEquals(TorModulePin("x86_64", "7a7bca6c151cba33d36fb46dd7394f0b1a958a19b2d6987cf469d7a473e9b5d0", 8_360_448), pins.forAbi("x86_64"))
    }

    @Test
    fun noX86OnPurposeBecauseTheAarHasNone() {
        assertEquals(null, TorModulePins.table.forAbi("x86"))
    }
}
