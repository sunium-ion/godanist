package io.github.suniumion.godanist.mozc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mozc.android.inputmethod.japanese.protobuf.ProtoUserDictionaryStorage.UserDictionary
import org.mozc.android.inputmethod.japanese.protobuf.ProtoUserDictionaryStorage.UserDictionary.Entry
import org.mozc.android.inputmethod.japanese.protobuf.ProtoUserDictionaryStorage.UserDictionary.PosType
import org.mozc.android.inputmethod.japanese.protobuf.ProtoUserDictionaryStorage.UserDictionaryStorage
import java.io.File

class UserDictionaryStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun posOptionsCoverAllPosTypesExceptNoPosWithUniqueJapaneseLabels() {
        val expectedCount = PosType.entries.count { it != PosType.NO_POS }
        assertEquals(expectedCount, UserDictionaryPos.options.size)
        assertEquals(
            UserDictionaryPos.options.size,
            UserDictionaryPos.options.map { it.label }.distinct().size,
        )

        assertEquals(PosType.NOUN, UserDictionaryPos.parse("名詞"))
        assertEquals(PosType.ABBREVIATION, UserDictionaryPos.parse("短縮よみ"))
        assertEquals(PosType.KA_GROUP1_VERB, UserDictionaryPos.parse("動詞カ行五段"))
        assertEquals(PosType.SUPPRESSION_WORD, UserDictionaryPos.parse("抑制単語"))
        assertEquals(PosType.PERSONAL_NAME, UserDictionaryPos.parse("personal_name"))
    }

    @Test
    fun multipleDictionariesAndEnableToggleFilterMozcDb() {
        val dbFile = File(tempFolder.root, "user_dictionary.db")
        var masterEnabled = true
        val store = UserDictionaryStore(dbFile, isMasterEnabled = { masterEnabled })

        val dict1 = store.loadDictionaries().single()
        store.addOrUpdateEntry(dict1.id, UserDictionaryItem("てすと", "テスト", PosType.NOUN))

        val dict2 = store.createDictionary("専門用語")
        store.addOrUpdateEntry(dict2.id, UserDictionaryItem("ごだん", "Godanist", PosType.PROPER_NOUN, "IME名"))

        // Both dictionaries should be in user_dictionary.db
        val compiledBoth = dbFile.inputStream().use { UserDictionaryStorage.parseFrom(it) }
        assertEquals(2, compiledBoth.dictionariesCount)

        // Disable dict2 -> compiled DB has only dict1, while master retains both
        store.setDictionaryEnabled(dict2.id, false)
        val compiledOne = dbFile.inputStream().use { UserDictionaryStorage.parseFrom(it) }
        assertEquals(1, compiledOne.dictionariesCount)
        assertEquals(dict1.id, compiledOne.getDictionaries(0).id)

        val allAfterDisable = store.loadDictionaries()
        assertEquals(2, allAfterDisable.size)
        assertFalse(allAfterDisable.first { it.id == dict2.id }.enabled)
        assertEquals(1, allAfterDisable.first { it.id == dict2.id }.entries.size)

        // Master switch off -> compiled DB is empty
        masterEnabled = false
        store.syncMozcDb()
        val compiledMasterOff = dbFile.inputStream().use { UserDictionaryStorage.parseFrom(it) }
        assertEquals(0, compiledMasterOff.dictionariesCount)

        // Master switch on + re-enable dict2 -> both back in compiled DB
        masterEnabled = true
        store.setDictionaryEnabled(dict2.id, true)
        val compiledRestored = dbFile.inputStream().use { UserDictionaryStorage.parseFrom(it) }
        assertEquals(2, compiledRestored.dictionariesCount)

        // Rename and delete
        store.renameDictionary(dict2.id, "開発用語")
        assertEquals("開発用語", store.loadDictionaries().first { it.id == dict2.id }.name)
        store.deleteDictionary(dict2.id)
        assertEquals(1, store.loadDictionaries().size)
    }

    @Test
    fun migratesLegacySingleDictionaryDb() {
        val dbFile = File(tempFolder.root, "user_dictionary.db")
        val legacy = UserDictionaryStorage.newBuilder()
            .setVersion(1)
            .addDictionaries(
                UserDictionary.newBuilder()
                    .setId(1L)
                    .setName("Godanist")
                    .addEntries(
                        Entry.newBuilder()
                            .setKey("れがしー")
                            .setValue("レガシー")
                            .setPos(PosType.NOUN),
                    ),
            )
            .build()
        dbFile.outputStream().use { legacy.writeTo(it) }

        val store = UserDictionaryStore(dbFile)
        val loaded = store.loadDictionaries()
        assertEquals(1, loaded.size)
        assertEquals("Godanist", loaded.single().name)
        assertTrue(loaded.single().enabled)
        assertEquals("レガシー", loaded.single().entries.single().word)
    }

    @Test
    fun tsvImportExportAndEntryEditWorkWithJapanesePos() {
        val dbFile = File(tempFolder.root, "user_dictionary.db")
        val store = UserDictionaryStore(dbFile)
        val dict = store.loadDictionaries().single()

        val tsv = """
            # comment line
            めあど	user@example.com	短縮よみ	仕事用
            たなか	田中	人名
            めあど	user@example.com	名詞
        """.trimIndent()

        val result = store.importTsv(dict.id, tsv)
        assertEquals(2, result.addedCount)
        assertEquals(1, result.skippedCount)

        val entries = store.loadDictionaries().single().entries
        assertEquals(PosType.ABBREVIATION, entries[0].pos)
        assertEquals("仕事用", entries[0].comment)
        assertEquals(PosType.PERSONAL_NAME, entries[1].pos)

        // Edit first entry
        store.addOrUpdateEntry(
            dict.id,
            UserDictionaryItem("めあど", "dev@example.com", PosType.ALPHABET, "更新"),
            editIndex = 0,
        )
        val updated = store.loadDictionaries().single().entries
        assertEquals("dev@example.com", updated[0].word)
        assertEquals(PosType.ALPHABET, updated[0].pos)

        val exported = store.exportTsv(dict.id)
        assertTrue(exported.contains("めあど\tdev@example.com\tアルファベット\t更新"))
        assertTrue(exported.contains("たなか\t田中\t人名"))
    }
}
