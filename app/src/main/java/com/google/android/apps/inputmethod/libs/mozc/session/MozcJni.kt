package com.google.android.apps.inputmethod.libs.mozc.session

/**
 * JNI bridge matching `mozc/src/android/jni/mozcjni.cc`.
 * Package and method names must stay exact for `RegisterNatives`.
 */
object MozcJni {
    @Volatile
    private var loaded = false

    @Synchronized
    fun ensureLoaded(userProfileDirectoryPath: String, dataFilePath: String): Boolean {
        if (loaded) return true
        System.loadLibrary("mozc")
        if (!initialize()) {
            return false
        }
        if (!onPostLoad(userProfileDirectoryPath, dataFilePath)) {
            return false
        }
        loaded = true
        return true
    }

    @JvmStatic
    private external fun initialize(): Boolean

    @JvmStatic
    external fun onPostLoad(userProfileDirectoryPath: String, dataFilePath: String): Boolean

    @JvmStatic
    external fun evalCommand(inBytes: ByteArray): ByteArray

    @JvmStatic
    external fun getDataVersion(): String
}
