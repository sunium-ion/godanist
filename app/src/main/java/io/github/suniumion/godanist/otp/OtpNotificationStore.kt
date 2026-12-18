package io.github.suniumion.godanist.otp

import android.os.Handler
import android.os.Looper
import java.util.concurrent.CopyOnWriteArraySet

/**
 * In-memory, short-lived store for the most recently detected OTP notification code.
 */
object OtpNotificationStore {
    const val DEFAULT_TTL_MS = 5 * 60 * 1000L

    data class OtpEntry(
        val code: String,
        val sourcePackage: String?,
        val receivedAtMs: Long,
        val notificationKey: String? = null,
    )

    private val mainHandler: Handler? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        runCatching { Looper.getMainLooper() }.getOrNull()?.let { Handler(it) }
    }
    private val listeners = CopyOnWriteArraySet<() -> Unit>()

    @Volatile
    private var latestEntry: OtpEntry? = null

    @Synchronized
    fun offer(
        code: String,
        sourcePackage: String?,
        notificationKey: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        if (code.isBlank()) return
        latestEntry = OtpEntry(
            code = code,
            sourcePackage = sourcePackage,
            receivedAtMs = nowMs,
            notificationKey = notificationKey,
        )
        notifyListeners()
    }

    @Synchronized
    fun current(nowMs: Long = System.currentTimeMillis()): OtpEntry? {
        val entry = latestEntry ?: return null
        if (nowMs - entry.receivedAtMs > DEFAULT_TTL_MS) {
            latestEntry = null
            return null
        }
        return entry
    }

    @Synchronized
    fun dismissByNotificationKey(notificationKey: String) {
        if (latestEntry?.notificationKey == notificationKey) {
            latestEntry = null
            notifyListeners()
        }
    }

    @Synchronized
    fun consume() {
        if (latestEntry != null) {
            latestEntry = null
            notifyListeners()
        }
    }

    fun addListener(listener: () -> Unit) {
        listeners += listener
    }

    fun removeListener(listener: () -> Unit) {
        listeners -= listener
    }

    private fun notifyListeners() {
        if (listeners.isEmpty()) return
        val handler = mainHandler
        if (handler == null || Looper.myLooper() == handler.looper) {
            listeners.forEach { it() }
        } else {
            handler.post { listeners.forEach { it() } }
        }
    }
}
