package io.github.suniumion.godanist.mozc

import android.content.Context
import android.util.Log
import com.google.android.apps.inputmethod.libs.mozc.session.MozcJni
import org.json.JSONObject
import java.io.File

/**
 * Extracts `assets/mozc/mozc.data` atomically to `filesDir/mozc/mozc.data`
 * (invalidated via `mozc_build_info.json` SHA-256) and initializes `MozcJni`.
 */
object MozcDataInitializer {
    private const val TAG = "MozcDataInitializer"
    private const val ASSET_DATA_PATH = "mozc/mozc.data"
    private const val ASSET_INFO_PATH = "mozc/mozc_build_info.json"
    private const val DATA_FILE_NAME = "mozc.data"
    private const val STAMP_FILE_NAME = "mozc.data.sha256"

    @Volatile
    private var initialized = false

    fun userProfileDir(context: Context): File =
        File(context.filesDir, "mozc_profile").apply { mkdirs() }

    fun userDictionaryFile(context: Context): File =
        File(userProfileDir(context), "user_dictionary.db")

    @Synchronized
    fun ensureInitialized(context: Context): String {
        val appContext = context.applicationContext
        val dataDir = File(appContext.filesDir, "mozc").apply { mkdirs() }
        val profileDir = userProfileDir(appContext)
        val dataFile = File(dataDir, DATA_FILE_NAME)
        val stampFile = File(dataDir, STAMP_FILE_NAME)

        val expectedSha = readExpectedSha256(appContext)
        val currentSha = if (stampFile.exists()) stampFile.readText().trim() else ""

        if (!dataFile.exists() || dataFile.length() == 0L || (expectedSha.isNotEmpty() && expectedSha != currentSha)) {
            val tmpFile = File(dataDir, "$DATA_FILE_NAME.tmp")
            appContext.assets.open(ASSET_DATA_PATH).use { input ->
                tmpFile.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            }
            if (dataFile.exists()) {
                dataFile.delete()
            }
            check(tmpFile.renameTo(dataFile)) {
                "Failed to move extracted mozc.data into place: ${dataFile.absolutePath}"
            }
            if (expectedSha.isNotEmpty()) {
                stampFile.writeText(expectedSha)
            }
        }

        if (!initialized) {
            check(MozcJni.ensureLoaded(profileDir.absolutePath, dataFile.absolutePath)) {
                "MozcJni.ensureLoaded failed"
            }
            initialized = true
        }
        return MozcJni.getDataVersion()
    }

    private fun readExpectedSha256(context: Context): String = runCatching {
        context.assets.open(ASSET_INFO_PATH).bufferedReader().use { reader ->
            JSONObject(reader.readText()).optString("mozcDataSha256", "")
        }
    }.onFailure {
        Log.w(TAG, "Failed to read expected SHA-256 from $ASSET_INFO_PATH", it)
    }.getOrDefault("")
}
