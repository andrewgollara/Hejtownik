package pl.hejtownik.android.watch

import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.watch.WatchList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class WatchListStoreTest {
    private val secrets = MemorySecrets()
    private val store = SecretWatchListStore(secrets)

    @Test
    fun nothingStoredIsMissing() = runTest {
        assertEquals(WatchStored.Missing, store.load("Mod_A"))
    }

    @Test
    fun aSavedListIsOneValueUnderAHashedKeyAndLoadsBack() = runTest {
        val list = sampleList()
        assertTrue(store.save("Mod_A", list))
        assertEquals(4, secrets.values.size, "the list, the index and the two copies of the salt of this install")
        val key = secrets.values.keys.single { it.startsWith(SecretWatchListStore.KEY_PREFIX) }
        assertTrue(Regex("""watch\.list\.[0-9a-f]{16}""").matches(key), "the key is a prefix and a short hash: $key")
        assertFalse("mod" in key.lowercase(), "the account name is not in the key")
        val loaded = assertIs<WatchStored.Loaded>(store.load("Mod_A"))
        assertEquals(list.entries.map { it.text }, loaded.list.entries.map { it.text })
        assertEquals(list.ignoredAuthors, loaded.list.ignoredAuthors)
        assertEquals(list.ignoredPosts, loaded.list.ignoredPosts)
        assertEquals(0, loaded.skipped)
    }

    @Test
    fun theKeyFollowsTheAccountWhateverTheCase() = runTest {
        store.save("Mod_A", sampleList())
        assertIs<WatchStored.Loaded>(store.load("mod_a "))
    }

    @Test
    fun anotherAccountHasAListOfItsOwn() = runTest {
        store.save("Mod_A", sampleList())
        assertEquals(WatchStored.Missing, store.load("Mod_B"))
        store.save("Mod_B", WatchList())
        assertEquals(2, secrets.values.keys.count { it.startsWith(SecretWatchListStore.KEY_PREFIX) })
        assertEquals(3, assertIs<WatchStored.Loaded>(store.load("Mod_A")).list.entries.size)
        assertEquals(0, assertIs<WatchStored.Loaded>(store.load("Mod_B")).list.entries.size)
    }

    @Test
    fun aValueThisVersionCannotReadIsUnreadableNotEmptyAndNotAnException() = runTest {
        store.save("Mod_A", WatchList())
        val key = secrets.values.keys.single { it.startsWith(SecretWatchListStore.KEY_PREFIX) }
        for (garbage in listOf("not json {{", "[]", "{\"format\":\"other\",\"version\":1}", "{\"format\":\"hejtownik-watch-list\",\"version\":999}", "")) {
            secrets.values[key] = garbage
            assertEquals(WatchStored.Unreadable, store.load("Mod_A"), garbage)
        }
    }

    @Test
    fun aSaveThePlatformDroppedIsReportedAsNotKept() = runTest {
        secrets.failWrites = true
        assertFalse(store.save("Mod_A", sampleList()))
        assertTrue(secrets.values.isEmpty())
    }

    @Test
    fun clearRemovesOnlyThatAccountsValue() = runTest {
        store.save("Mod_A", sampleList())
        store.save("Mod_B", sampleList())
        store.clear("Mod_A")
        assertEquals(WatchStored.Missing, store.load("Mod_A"))
        assertIs<WatchStored.Loaded>(store.load("Mod_B"))
    }

    @Test
    fun nothingPrintsAWord() = runTest {
        store.save("Mod_A", sampleList())
        val loaded = assertIs<WatchStored.Loaded>(store.load("Mod_A"))
        assertFalse("alfa" in loaded.toString())
    }

    private fun listKeys() = secrets.values.keys.filter { it.startsWith(SecretWatchListStore.KEY_PREFIX) }

    @Test
    fun theKeyIsKeyedWithASaltOfThisInstallSoTheSameNameHasAnotherKeyElsewhere() = runTest {
        val mine = SecretWatchListStore(secrets) { ByteArray(16) { 1 } }
        mine.save("Mod_A", sampleList())
        val here = listKeys().single()
        val elsewhereSecrets = MemorySecrets()
        SecretWatchListStore(elsewhereSecrets) { ByteArray(16) { 2 } }.save("Mod_A", sampleList())
        assertTrue(here != elsewhereSecrets.values.keys.single { it.startsWith(SecretWatchListStore.KEY_PREFIX) })
        assertTrue(here != SecretWatchListStore.legacyKeyOf("Mod_A"), "not the bare hash of the name any more")
    }

    @Test
    fun theSaltIsKeptSoALaterStoreFindsTheList() = runTest {
        SecretWatchListStore(secrets) { ByteArray(16) { 1 } }.save("Mod_A", sampleList())
        val later = SecretWatchListStore(secrets) { ByteArray(16) { 9 } }
        assertEquals(3, assertIs<WatchStored.Loaded>(later.load("Mod_A")).list.entries.size)
    }

    @Test
    fun aListUnderTheOldBareHashKeyMovesToTheSaltedKeyForTheSameAccountOnly() = runTest {
        val old = SecretWatchListStore.legacyKeyOf("Mod_A")
        val oldOther = SecretWatchListStore.legacyKeyOf("Mod_B")
        val text = pl.hejtownik.core.watch.WatchListCodec.encode(sampleList())
        secrets.values[old] = text
        secrets.values[oldOther] = text
        assertEquals(WatchStored.Missing, store.load("Mod_C"))
        assertEquals(3, assertIs<WatchStored.Loaded>(store.load("mod_a")).list.entries.size)
        assertFalse(old in secrets.values, "the old key is deleted after the move")
        assertTrue(oldOther in secrets.values, "another account's old value is not touched")
        assertEquals(3, assertIs<WatchStored.Loaded>(store.load("Mod_A")).list.entries.size, "now read from the new key")
    }

    @Test
    fun aMoveThatCannotBeKeptLeavesTheOldValueInPlace() = runTest {
        val old = SecretWatchListStore.legacyKeyOf("Mod_A")
        secrets.values[old] = pl.hejtownik.core.watch.WatchListCodec.encode(sampleList())
        secrets.failWrites = true
        assertIs<WatchStored.Loaded>(store.load("Mod_A"))
        assertTrue(old in secrets.values)
    }

    @Test
    fun clearAndSaveAlsoRemoveTheOldKey() = runTest {
        val old = SecretWatchListStore.legacyKeyOf("Mod_A")
        val text = pl.hejtownik.core.watch.WatchListCodec.encode(sampleList())
        secrets.values[old] = text
        store.clear("Mod_A")
        assertFalse(old in secrets.values)
        secrets.values[old] = text
        store.save("Mod_A", sampleList())
        assertFalse(old in secrets.values)
    }

    private fun index() = secrets.values[SecretWatchListStore.INDEX_KEY]

    @Test
    fun theIndexNamesTheKeysOfTheListsAndNothingElse() = runTest {
        store.save("Mod_A", sampleList())
        store.save("Mod_B", sampleList())
        assertEquals(listKeys().sorted(), index()!!.split(',').sorted())
        store.clear("Mod_A")
        assertEquals(listKeys(), index()!!.split(','))
        store.clear("Mod_B")
        assertEquals(null, index())
    }

    @Test
    fun clearAllDeletesEveryListButKeepsTheSaltSoLaterListsStillWork() = runTest {
        store.save("Mod_A", sampleList())
        store.save("Mod_B", sampleList())
        store.clearAll()
        assertTrue(listKeys().isEmpty())
        assertEquals(null, index())
        assertEquals(WatchStored.Missing, store.load("Mod_A"))
        assertTrue(store.save("Mod_A", sampleList()))
        assertEquals(1, listKeys().size)
    }

    @Test
    fun aSaltThatFailsToReadOnceIsNotReplacedWhileItsCopyReads() = runTest {
        store.save("Mod_A", sampleList())
        val salt = secrets.values[SecretWatchListStore.SALT_KEY]
        secrets.unreadable += SecretWatchListStore.SALT_KEY
        val later = SecretWatchListStore(secrets) { ByteArray(16) { 9 } }
        assertEquals(3, assertIs<WatchStored.Loaded>(later.load("Mod_A")).list.entries.size, "the copy of the salt was used")
        assertEquals(salt, secrets.values[SecretWatchListStore.SALT_KEY], "the salt was not overwritten")
    }

    @Test
    fun aNewSaltDeletesTheListsTheOldOneMadeUnreachable() = runTest {
        store.save("Mod_A", sampleList())
        secrets.values.remove(SecretWatchListStore.SALT_KEY)
        secrets.values.remove(SecretWatchListStore.SALT_BACKUP_KEY)
        val later = SecretWatchListStore(secrets) { ByteArray(16) { 5 } }
        assertEquals(WatchStored.Missing, later.load("Mod_A"))
        assertTrue(listKeys().isEmpty(), "no orphan is left behind")
        assertEquals(null, index())
        assertTrue(later.save("Mod_A", sampleList()))
        assertEquals(1, listKeys().size)
    }

    @Test
    fun aSaltThePlatformDidNotKeepMeansNothingIsSavedAndNothingIsCached() = runTest {
        secrets.unwritable += SecretWatchListStore.SALT_KEY
        assertFalse(store.save("Mod_A", sampleList()))
        assertEquals(WatchStored.Missing, store.load("Mod_A"))
        assertTrue(listKeys().isEmpty())
        secrets.unwritable.clear()
        assertTrue(store.save("Mod_A", sampleList()), "the next try creates and keeps a salt")
        val again = SecretWatchListStore(secrets) { ByteArray(16) { 3 } }
        assertIs<WatchStored.Loaded>(again.load("Mod_A"))
    }

    @Test
    fun aListThatWasNeverIndexedIsIndexedWhenLoadedAndThenDeletedByClearAll() = runTest {
        store.save("Mod_A", sampleList())
        secrets.values.remove(SecretWatchListStore.INDEX_KEY)
        assertEquals(null, index())
        store.clearAll()
        assertEquals(1, listKeys().size, "an unindexed list is not known to clearAll")
        assertIs<WatchStored.Loaded>(store.load("Mod_A"))
        assertEquals(listKeys(), index()!!.split(','))
        store.clearAll()
        assertTrue(listKeys().isEmpty())
    }

    @Test
    fun anIndexThePlatformDidNotKeepMeansNoListIsWrittenUnindexed() = runTest {
        secrets.unwritable += SecretWatchListStore.INDEX_KEY
        assertFalse(store.save("Mod_A", sampleList()))
        assertTrue(listKeys().isEmpty())
    }

    @Test
    fun anOldValueIsNotMovedWhileTheIndexCannotBeWritten() = runTest {
        val old = SecretWatchListStore.legacyKeyOf("Mod_A")
        secrets.values[old] = pl.hejtownik.core.watch.WatchListCodec.encode(sampleList())
        secrets.unwritable += SecretWatchListStore.INDEX_KEY
        assertIs<WatchStored.Loaded>(store.load("Mod_A"))
        assertTrue(old in secrets.values)
        assertTrue(listKeys().all { it == old })
    }
}
