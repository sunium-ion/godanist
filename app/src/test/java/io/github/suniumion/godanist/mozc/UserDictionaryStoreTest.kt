package io.github.suniumion.godanist.mozc

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mozc.android.inputmethod.japanese.protobuf.ProtoUserDictionaryStorage.UserDictionary.PosType
import java.io.File

class UserDictionaryStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun roundTripAndTsvImportExport() {
        val dbFile = File(tempFolder.root, "user_dictionary.db")
        val store = UserDictionaryStore(dbFile)

        store.addOrUpdate(UserDictionaryItem("ごだん", "Godanist", PosType.NOUN, "ime"))
        store.addOrUpdate(UserDictionaryItem("よてい", "予定", PosType.NOUN))

        val loaded = store.loadEntries()
        assertEquals(2, loaded.size)
        assertEquals("よてい", loaded[0].reading)
        assertEquals("ごだん", loaded[1].reading)
        assertEquals("Godanist", loaded[1].word)

        val tsv = store.exportTsv()
        val store2 = UserDictionaryStore(File(tempFolder.root, "user_dictionary_2.db"))
        val imported = store2.importTsv(tsv)
        assertEquals(loaded, imported)

        val afterDelete = store.deleteAt(0)
        assertEquals(1, afterDelete.size)
        assertEquals("Godanist", afterDelete[0].word)
    }
}
