package io.github.suniumion.godanist.mozc

import org.mozc.android.inputmethod.japanese.protobuf.ProtoUserDictionaryStorage.UserDictionary
import org.mozc.android.inputmethod.japanese.protobuf.ProtoUserDictionaryStorage.UserDictionary.Entry
import org.mozc.android.inputmethod.japanese.protobuf.ProtoUserDictionaryStorage.UserDictionary.PosType
import org.mozc.android.inputmethod.japanese.protobuf.ProtoUserDictionaryStorage.UserDictionaryStorage
import java.io.File

data class UserDictionaryItem(
    val reading: String,
    val word: String,
    val pos: PosType = PosType.NOUN,
    val comment: String = "",
)

/**
 * Reads and writes Mozc's binary `user_dictionary.db` (`UserDictionaryStorage` protobuf)
 * atomically, with TSV import/export helpers.
 */
class UserDictionaryStore(private val storageFile: File) {

    fun loadEntries(): List<UserDictionaryItem> {
        if (!storageFile.exists() || storageFile.length() == 0L) return emptyList()
        val storage = storageFile.inputStream().use { UserDictionaryStorage.parseFrom(it) }
        val dict = storage.dictionariesList.firstOrNull() ?: return emptyList()
        return dict.entriesList.map { e ->
            UserDictionaryItem(
                reading = e.key,
                word = e.value,
                pos = e.pos,
                comment = e.comment,
            )
        }
    }

    fun saveEntries(items: List<UserDictionaryItem>) {
        storageFile.parentFile?.mkdirs()
        val dictBuilder = UserDictionary.newBuilder()
            .setId(1L)
            .setName("Godanist")
        for (item in items) {
            if (item.reading.isBlank() || item.word.isBlank()) continue
            dictBuilder.addEntries(
                Entry.newBuilder()
                    .setKey(item.reading.trim())
                    .setValue(item.word.trim())
                    .setPos(item.pos)
                    .setComment(item.comment.trim()),
            )
        }
        val storage = UserDictionaryStorage.newBuilder()
            .setVersion(1)
            .addDictionaries(dictBuilder)
            .build()

        val tmpFile = File(storageFile.parentFile, "${storageFile.name}.tmp")
        tmpFile.outputStream().use { out: java.io.OutputStream -> storage.writeTo(out) }
        if (storageFile.exists()) {
            storageFile.delete()
        }
        check(tmpFile.renameTo(storageFile)) {
            "Failed to save user_dictionary.db to ${storageFile.absolutePath}"
        }
    }

    fun addOrUpdate(item: UserDictionaryItem): List<UserDictionaryItem> {
        val current = loadEntries().toMutableList()
        val idx = current.indexOfFirst { it.reading == item.reading && it.word == item.word }
        if (idx >= 0) {
            current[idx] = item
        } else {
            current.add(0, item)
        }
        saveEntries(current)
        return current
    }

    fun deleteAt(index: Int): List<UserDictionaryItem> {
        val current = loadEntries().toMutableList()
        if (index in current.indices) {
            current.removeAt(index)
            saveEntries(current)
        }
        return current
    }

    fun exportTsv(): String = buildString {
        for (item in loadEntries()) {
            append(item.reading).append('\t')
                .append(item.word).append('\t')
                .append(item.pos.name)
            if (item.comment.isNotEmpty()) {
                append('\t').append(item.comment)
            }
            append('\n')
        }
    }

    fun importTsv(tsvText: String): List<UserDictionaryItem> {
        val existing = loadEntries().toMutableList()
        val seen = existing.map { it.reading to it.word }.toHashSet()
        for (rawLine in tsvText.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val cols = line.split('\t')
            if (cols.size < 2) continue
            val reading = cols[0].trim()
            val word = cols[1].trim()
            if (reading.isEmpty() || word.isEmpty()) continue
            val pos = cols.getOrNull(2)?.trim()?.let { parsePos(it) } ?: PosType.NOUN
            val comment = cols.getOrNull(3)?.trim().orEmpty()
            if (seen.add(reading to word)) {
                existing.add(UserDictionaryItem(reading, word, pos, comment))
            }
        }
        saveEntries(existing)
        return existing
    }

    companion object {
        fun parsePos(name: String): PosType =
            PosType.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
                ?: PosType.NOUN
    }
}
