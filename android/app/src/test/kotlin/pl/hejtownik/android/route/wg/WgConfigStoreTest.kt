package pl.hejtownik.android.route.wg

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class WgConfigStoreTest {

    private val secrets = MapSecretStore()
    private val store = WgConfigStore(secrets)

    @Test
    fun nothingStoredIsMissing() = runTest {
        assertEquals(WgLoad.Missing, store.load())
    }

    @Test
    fun aSavedConfigurationIsOneValueUnderTheRouteKeyAndLoadsBack() = runTest {
        val config = WgFixtures.config()
        assertTrue(store.save(config))
        assertEquals(listOf("route.wg.config"), secrets.values.keys.toList(), "exactly one entry, under the documented key")
        assertEquals(config.canonicalText(), secrets.values.getValue("route.wg.config"), "the canonical text, not what was pasted")
        val loaded = assertIs<WgLoad.Loaded>(store.load())
        assertEquals(config.summary, loaded.config.summary)
    }

    @Test
    fun savingAgainReplacesTheOldOneAndDeletingRemovesIt() = runTest {
        store.save(WgFixtures.config())
        val other = assertIs<WgParse.Valid>(WgConfigParser.parse(WgFixtures.text.replace("vpn.example.test", "other.example.test"))).config
        store.save(other)
        assertEquals(1, secrets.values.size)
        assertEquals("other.example.test:51820", assertIs<WgLoad.Loaded>(store.load()).config.summary.endpoint)
        store.delete()
        assertTrue(secrets.values.isEmpty())
        assertEquals(WgLoad.Missing, store.load())
    }

    @Test
    fun aValueThatIsNoLongerAValidConfigurationIsInvalidNotMissingAndNotAnException() = runTest {
        secrets.values["route.wg.config"] = "garbage with PrivateKey = SECRETMARKER"
        assertEquals(WgLoad.Invalid, store.load())
    }

    @Test
    fun noLoadResultCanQuoteTheStoredValue() = runTest {
        secrets.values["route.wg.config"] = "garbage with PrivateKey = SECRETMARKER"
        assertFalse("SECRETMARKER" in store.load().toString())
        store.save(WgFixtures.config())
        assertFalse(WgFixtures.privateKey in store.load().toString(), "a loaded configuration prints redacted")
    }

    @Test
    fun aWriteThatTheSecretStoreSwallowedIsReportedAsNotSaved() = runTest {
        val dropping = object : pl.hejtownik.core.auth.SecretStore {
            override suspend fun read(key: String): String? = null
            override suspend fun write(key: String, value: String) = Unit
            override suspend fun remove(key: String) = Unit
        }
        assertEquals(false, WgConfigStore(dropping).save(WgFixtures.config()))
    }
}
