package pl.hejtownik.android.route

import kotlin.test.Test
import kotlin.test.assertEquals

class TorBackgroundTest {
    @Test
    fun torStaysUpInTheBackgroundOnlyForALoggedInPersonWithAPollingFeatureOn() {
        val expected = mapOf(
            Triple(false, false, false) to false,
            Triple(false, true, true) to false,
            Triple(true, false, false) to false,
            Triple(true, true, false) to true,
            Triple(true, false, true) to true,
            Triple(true, true, true) to true,
        )
        for ((input, wanted) in expected) assertEquals(wanted, torKeptInBackground(input.first, input.second, input.third), "$input")
    }
}
