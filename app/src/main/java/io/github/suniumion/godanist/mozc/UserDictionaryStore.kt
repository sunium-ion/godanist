package io.github.suniumion.godanist.mozc

import android.util.Log
import org.mozc.android.inputmethod.japanese.protobuf.ProtoUserDictionaryStorage.UserDictionary
import org.mozc.android.inputmethod.japanese.protobuf.ProtoUserDictionaryStorage.UserDictionary.Entry
import org.mozc.android.inputmethod.japanese.protobuf.ProtoUserDictionaryStorage.UserDictionary.PosType
import org.mozc.android.inputmethod.japanese.protobuf.ProtoUserDictionaryStorage.UserDictionaryStorage
import java.io.File
import java.io.OutputStream

data class UserDictionaryItem(
    val reading: String,
    val word: String,
    val pos: PosType = PosType.NOUN,
    val comment: String = "",
)

data class UserDictionaryInfo(
    val id: Long,
    val name: String,
    val enabled: Boolean,
    val entries: List<UserDictionaryItem>,
)

data class UserDictionaryImportResult(
    val addedCount: Int,
    val skippedCount: Int,
)

/**
 * Manages multiple user dictionaries with per-dictionary enable/disable flags.
 *
 * All dictionaries (enabled and disabled) are persisted in a master protobuf + metadata file,
 * and only enabled dictionaries are compiled atomically into Mozc's `user_dictionary.db`.
 */
class UserDictionaryStore(
    private val storageFile: File,
    private val isMasterEnabled: () -> Boolean = { true },
) {

    private val masterDbFile: File
        get() = File(storageFile.parentFile, "user_dictionaries_master.db")

    private val metaFile: File
        get() = File(storageFile.parentFile, "user_dictionaries_meta.tsv")

    @Synchronized
    fun loadDictionaries(): List<UserDictionaryInfo> {
        ensureMigrated()
        if (!masterDbFile.exists() || masterDbFile.length() == 0L) {
            return emptyList()
        }
        val storage = runCatching {
            masterDbFile.inputStream().use { UserDictionaryStorage.parseFrom(it) }
        }.onFailure {
            Log.w(TAG, "Failed to parse master user dictionary DB", it)
        }.getOrNull() ?: return emptyList()
        val enabledById = loadEnabledMap()
        return storage.dictionariesList.map { dict ->
            UserDictionaryInfo(
                id = dict.id,
                name = dict.name.ifBlank { DEFAULT_DICT_NAME },
                enabled = enabledById[dict.id] ?: true,
                entries = dict.entriesList.map { e ->
                    UserDictionaryItem(
                        reading = e.key,
                        word = e.value,
                        pos = if (e.pos == PosType.NO_POS) PosType.NOUN else e.pos,
                        comment = e.comment,
                    )
                },
            )
        }
    }

    @Synchronized
    fun saveDictionaries(dictionaries: List<UserDictionaryInfo>) {
        storageFile.parentFile?.mkdirs()

        val masterEnabled = isMasterEnabled()
        val masterBuilder = UserDictionaryStorage.newBuilder().setVersion(1)
        val mozcBuilder = UserDictionaryStorage.newBuilder().setVersion(1)
        val metaLines = ArrayList<String>(dictionaries.size)

        for (dict in dictionaries) {
            val dictProto = buildUserDictionaryProto(dict)
            masterBuilder.addDictionaries(dictProto)
            if (masterEnabled && dict.enabled) {
                mozcBuilder.addDictionaries(dictProto)
            }
            metaLines += "${dict.id}\t${if (dict.enabled) 1 else 0}"
        }

        writeAtomically(masterDbFile) { out -> masterBuilder.build().writeTo(out) }
        writeAtomically(metaFile) { out ->
            out.write(metaLines.joinToString("\n").toByteArray(Charsets.UTF_8))
        }
        writeAtomically(storageFile) { out -> mozcBuilder.build().writeTo(out) }
    }

    @Synchronized
    fun syncMozcDb() {
        val dictionaries = loadDictionaries()
        val masterEnabled = isMasterEnabled()
        val mozcBuilder = UserDictionaryStorage.newBuilder().setVersion(1)
        if (masterEnabled) {
            for (dict in dictionaries) {
                if (dict.enabled) {
                    mozcBuilder.addDictionaries(buildUserDictionaryProto(dict))
                }
            }
        }
        writeAtomically(storageFile) { out -> mozcBuilder.build().writeTo(out) }
    }

    @Synchronized
    fun createDictionary(name: String): UserDictionaryInfo {
        val current = loadDictionaries().toMutableList()
        val nextId = (current.maxOfOrNull { it.id } ?: 0L) + 1L
        val cleanName = name.trim().ifEmpty { "ユーザー辞書 ${current.size + 1}" }
        val created = UserDictionaryInfo(
            id = nextId,
            name = cleanName,
            enabled = true,
            entries = emptyList(),
        )
        current.add(created)
        saveDictionaries(current)
        return created
    }

    @Synchronized
    fun renameDictionary(dictId: Long, newName: String): List<UserDictionaryInfo> {
        val cleanName = newName.trim()
        if (cleanName.isEmpty()) return loadDictionaries()
        val updated = loadDictionaries().map { dict ->
            if (dict.id == dictId) dict.copy(name = cleanName) else dict
        }
        saveDictionaries(updated)
        return updated
    }

    @Synchronized
    fun setDictionaryEnabled(dictId: Long, enabled: Boolean): List<UserDictionaryInfo> {
        val updated = loadDictionaries().map { dict ->
            if (dict.id == dictId) dict.copy(enabled = enabled) else dict
        }
        saveDictionaries(updated)
        return updated
    }

    @Synchronized
    fun deleteDictionary(dictId: Long): List<UserDictionaryInfo> {
        val updated = loadDictionaries().filterNot { it.id == dictId }
        saveDictionaries(updated)
        return updated
    }

    @Synchronized
    fun addOrUpdateEntry(
        dictId: Long,
        item: UserDictionaryItem,
        editIndex: Int? = null,
    ): List<UserDictionaryInfo> {
        val reading = item.reading.trim()
        val word = item.word.trim()
        if (reading.isEmpty() || word.isEmpty()) return loadDictionaries()

        val cleanItem = item.copy(
            reading = reading,
            word = word,
            comment = item.comment.trim(),
        )
        val current = ensureDictionaryExists(dictId)
        val updated = current.map { dict ->
            if (dict.id != dictId) {
                dict
            } else {
                val entries = dict.entries.toMutableList()
                if (editIndex != null && editIndex in entries.indices) {
                    entries[editIndex] = cleanItem
                } else {
                    val existingIdx = entries.indexOfFirst { it.reading == reading && it.word == word }
                    if (existingIdx >= 0) {
                        entries[existingIdx] = cleanItem
                    } else {
                        entries.add(0, cleanItem)
                    }
                }
                dict.copy(entries = entries)
            }
        }
        saveDictionaries(updated)
        return updated
    }

    @Synchronized
    fun deleteEntryAt(dictId: Long, index: Int): List<UserDictionaryInfo> {
        val updated = loadDictionaries().map { dict ->
            if (dict.id != dictId || index !in dict.entries.indices) {
                dict
            } else {
                val entries = dict.entries.toMutableList().apply { removeAt(index) }
                dict.copy(entries = entries)
            }
        }
        saveDictionaries(updated)
        return updated
    }

    @Synchronized
    fun exportTsv(dictId: Long): String {
        val dict = loadDictionaries().firstOrNull { it.id == dictId } ?: return ""
        return buildString {
            for (item in dict.entries) {
                append(item.reading).append('\t')
                    .append(item.word).append('\t')
                    .append(UserDictionaryPos.labelOf(item.pos))
                if (item.comment.isNotEmpty()) {
                    append('\t').append(item.comment)
                }
                append('\n')
            }
        }
    }

    @Synchronized
    fun importTsv(dictId: Long, tsvText: String): UserDictionaryImportResult {
        val current = ensureDictionaryExists(dictId)
        val target = current.first { it.id == dictId }
        val entries = target.entries.toMutableList()
        val seen = entries.map { it.reading to it.word }.toHashSet()
        var added = 0
        var skipped = 0

        for (rawLine in tsvText.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val cols = line.split('\t')
            if (cols.size < 2) {
                skipped++
                continue
            }
            val reading = cols[0].trim()
            val word = cols[1].trim()
            if (reading.isEmpty() || word.isEmpty()) {
                skipped++
                continue
            }
            val pos = cols.getOrNull(2)?.trim()?.let { UserDictionaryPos.parse(it) } ?: PosType.NOUN
            val comment = cols.getOrNull(3)?.trim().orEmpty()
            if (seen.add(reading to word)) {
                entries.add(UserDictionaryItem(reading, word, pos, comment))
                added++
            } else {
                skipped++
            }
        }

        val updated = current.map { dict ->
            if (dict.id == dictId) dict.copy(entries = entries) else dict
        }
        saveDictionaries(updated)
        return UserDictionaryImportResult(addedCount = added, skippedCount = skipped)
    }

    // Legacy single-dictionary compatibility helpers
    fun loadEntries(): List<UserDictionaryItem> =
        loadDictionaries().firstOrNull()?.entries.orEmpty()

    fun addOrUpdate(item: UserDictionaryItem): List<UserDictionaryItem> {
        val dict = loadDictionaries().firstOrNull() ?: createDictionary(DEFAULT_DICT_NAME)
        addOrUpdateEntry(dict.id, item)
        return loadEntries()
    }

    fun deleteAt(index: Int): List<UserDictionaryItem> {
        val dict = loadDictionaries().firstOrNull() ?: return emptyList()
        deleteEntryAt(dict.id, index)
        return loadEntries()
    }

    fun exportTsv(): String {
        val dict = loadDictionaries().firstOrNull() ?: return ""
        return exportTsv(dict.id)
    }

    fun importTsv(tsvText: String): List<UserDictionaryItem> {
        val dict = loadDictionaries().firstOrNull() ?: createDictionary(DEFAULT_DICT_NAME)
        importTsv(dict.id, tsvText)
        return loadEntries()
    }

    internal class Snapshot(
        val masterBytes: ByteArray?,
        val metaBytes: ByteArray?,
        val storageBytes: ByteArray?,
    )

    @Synchronized
    internal fun captureSnapshot(): Snapshot = Snapshot(
        masterBytes = masterDbFile.takeIf { it.isFile }?.readBytes(),
        metaBytes = metaFile.takeIf { it.isFile }?.readBytes(),
        storageBytes = storageFile.takeIf { it.isFile }?.readBytes(),
    )

    @Synchronized
    internal fun restoreSnapshot(snapshot: Snapshot) {
        restoreFileBytes(masterDbFile, snapshot.masterBytes)
        restoreFileBytes(metaFile, snapshot.metaBytes)
        restoreFileBytes(storageFile, snapshot.storageBytes)
    }

    private fun restoreFileBytes(target: File, bytes: ByteArray?) {
        val parent = target.parentFile
        if (parent != null) {
            val tmpFile = File(parent, "${target.name}.tmp")
            if (tmpFile.isFile) {
                tmpFile.delete()
            }
        }
        if (bytes == null) {
            if (target.isFile) {
                check(target.delete()) { "Failed to delete ${target.absolutePath} during rollback" }
            }
        } else {
            writeAtomically(target) { out -> out.write(bytes) }
        }
    }

    private fun ensureDictionaryExists(dictId: Long): List<UserDictionaryInfo> {
        val current = loadDictionaries()
        if (current.any { it.id == dictId }) return current
        val created = UserDictionaryInfo(
            id = dictId,
            name = DEFAULT_DICT_NAME,
            enabled = true,
            entries = emptyList(),
        )
        val updated = current + created
        saveDictionaries(updated)
        return updated
    }

    private fun ensureMigrated() {
        if (masterDbFile.exists()) return
        if (!storageFile.exists() || storageFile.length() == 0L) {
            val defaultDict = UserDictionaryInfo(
                id = 1L,
                name = DEFAULT_DICT_NAME,
                enabled = true,
                entries = emptyList(),
            )
            saveDictionaries(listOf(defaultDict))
            return
        }
        val legacy = runCatching {
            storageFile.inputStream().use { UserDictionaryStorage.parseFrom(it) }
        }.onFailure {
            Log.w(TAG, "Failed to parse legacy user dictionary DB during migration", it)
        }.getOrNull() ?: UserDictionaryStorage.getDefaultInstance()
        val migrated = if (legacy.dictionariesList.isEmpty()) {
            listOf(UserDictionaryInfo(1L, DEFAULT_DICT_NAME, true, emptyList()))
        } else {
            legacy.dictionariesList.mapIndexed { idx, dict ->
                val id = if (dict.id > 0L) dict.id else (idx + 1L)
                UserDictionaryInfo(
                    id = id,
                    name = dict.name.ifBlank { DEFAULT_DICT_NAME },
                    enabled = true,
                    entries = dict.entriesList.map { e ->
                        UserDictionaryItem(
                            reading = e.key,
                            word = e.value,
                            pos = if (e.pos == PosType.NO_POS) PosType.NOUN else e.pos,
                            comment = e.comment,
                        )
                    },
                )
            }
        }
        saveDictionaries(migrated)
    }

    private fun loadEnabledMap(): Map<Long, Boolean> {
        if (!metaFile.exists()) return emptyMap()
        return runCatching {
            buildMap {
                metaFile.readLines(Charsets.UTF_8).forEach { line ->
                    val parts = line.split('\t')
                    if (parts.size >= 2) {
                        val id = parts[0].toLongOrNull() ?: return@forEach
                        val enabled = parts[1].trim() != "0"
                        put(id, enabled)
                    }
                }
            }
        }.onFailure {
            Log.w(TAG, "Failed to read user dictionary metadata", it)
        }.getOrDefault(emptyMap())
    }

    private fun buildUserDictionaryProto(dict: UserDictionaryInfo): UserDictionary {
        val builder = UserDictionary.newBuilder()
            .setId(dict.id)
            .setName(dict.name)
        for (item in dict.entries) {
            if (item.reading.isBlank() || item.word.isBlank()) continue
            builder.addEntries(
                Entry.newBuilder()
                    .setKey(item.reading.trim())
                    .setValue(item.word.trim())
                    .setPos(item.pos)
                    .setComment(item.comment.trim()),
            )
        }
        return builder.build()
    }

    private fun writeAtomically(target: File, writer: (OutputStream) -> Unit) {
        target.parentFile?.mkdirs()
        val tmpFile = File(target.parentFile, "${target.name}.tmp")
        tmpFile.outputStream().use(writer)
        if (target.exists()) {
            target.delete()
        }
        check(tmpFile.renameTo(target)) {
            "Failed to save ${target.absolutePath}"
        }
    }

    companion object {
        private const val TAG = "UserDictionaryStore"
        private const val DEFAULT_DICT_NAME = "ユーザー辞書 1"

        fun parsePos(name: String): PosType = UserDictionaryPos.parse(name)
    }
}
