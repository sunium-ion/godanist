package io.github.suniumion.godanist.otp

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import io.github.suniumion.godanist.extract.OtpCodeExtractor
import io.github.suniumion.godanist.settings.PreferencesRepository

class OtpNotificationListenerService : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        if (sbn.packageName == packageName) return
        val prefs = PreferencesRepository(this)
        if (!prefs.otpAutoFillEnabled) return

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)

        val code = OtpCodeExtractor.extract(title, text, bigText, subText) ?: return
        OtpNotificationStore.offer(
            code = code,
            sourcePackage = sbn.packageName,
            notificationKey = sbn.key,
        )
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        sbn?.key?.let(OtpNotificationStore::dismissByNotificationKey)
    }

    companion object {
        fun isNotificationAccessEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners",
            ) ?: return false
            val component = ComponentName(context, OtpNotificationListenerService::class.java)
            val flat = component.flattenToString()
            val shortFlat = component.flattenToShortString()
            return enabled.split(':').any { it == flat || it == shortFlat }
        }
    }
}
