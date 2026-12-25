package pl.hejtownik.tor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class TorModulePinTableTest {
    private val a = TorModulePin("arm64-v8a", "a".repeat(64), 100)
    private val b = TorModulePin("x86_64", "b".repeat(64), 200)
    private val table = TorModulePinTable("1.2.3", listOf(a, b))

    @Test
    fun theAbiIsTheFirstSupportedOneThatTheTableHas() {
        assertEquals(a, table.forDevice(listOf("arm64-v8a", "armeabi-v7a")))
        assertEquals(b, table.forDevice(listOf("x86", "x86_64", "arm64-v8a")))
        assertNull(table.forDevice(listOf("x86", "mips")))
        assertNull(table.forDevice(emptyList()))
    }

    @Test
    fun theAssetNameIsTheOneTheReleaseCarries() {
        assertEquals("hejtownik-tor-1.2.3-arm64-v8a.so", table.assetName("arm64-v8a"))
        assertEquals("hejtownik-tor-1.2.3-arm64-v8a.sha256", table.checksumName("arm64-v8a"))
    }

    @Test
    fun aPinMustBeAWellFormedDigestAndASaneSize() {
        assertFailsWith<IllegalArgumentException> { TorModulePin("x86_64", "ABC", 10) }
        assertFailsWith<IllegalArgumentException> { TorModulePin("x86_64", "G".repeat(64), 10) }
        assertFailsWith<IllegalArgumentException> { TorModulePin("x86_64", "a".repeat(64), 0) }
        assertFailsWith<IllegalArgumentException> { TorModulePin("x86_64", "a".repeat(64), TorModuleLimits.ABSOLUTE_CEILING_BYTES + 1) }
        assertFailsWith<IllegalArgumentException> { TorModulePin("../x", "a".repeat(64), 10) }
        assertFailsWith<IllegalArgumentException> { TorModulePin("x86_64", "A".repeat(64), 10) }
        assertFailsWith<IllegalArgumentException> { TorModulePin("x86_64", "a".repeat(64), -1) }
        TorModulePin("x86_64", "a".repeat(64), 1)
        TorModulePin("x86_64", "a".repeat(64), TorModuleLimits.ABSOLUTE_CEILING_BYTES)
    }

    @Test
    fun theTableRefusesDuplicateAbisAndAnEmptyTable() {
        assertFailsWith<IllegalArgumentException> { TorModulePinTable("1", listOf(a, a)) }
        assertFailsWith<IllegalArgumentException> { TorModulePinTable("1", emptyList()) }
    }
}
