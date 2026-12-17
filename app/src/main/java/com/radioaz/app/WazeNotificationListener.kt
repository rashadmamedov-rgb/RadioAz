package com.radioaz.app

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class WazeNotificationListener : NotificationListenerService() {

    data class WazeLiveInfo(
        val title: String,
        val text: String,
        val updatedAtMs: Long
    ) {
        fun summaryLine(): String {
            return when {
                title.isNotBlank() && text.isNotBlank() && !text.contains(title, ignoreCase = true) ->
                    "$title • $text"
                text.isNotBlank() -> text
                else -> title
            }
        }
    }

    companion object {
        private const val WAZE_PACKAGE = "com.waze"
        private const val MAX_AGE_MS = 3L * 60L * 1000L

        @Volatile
        var latestInfo: WazeLiveInfo? = null
            private set

        fun isPermissionEnabled(context: Context): Boolean {
            return try {
                val enabledListeners = android.provider.Settings.Secure.getString(
                    context.contentResolver,
                    "enabled_notification_listeners"
                ).orEmpty()
                val cn1 = ComponentName(context, WazeNotificationListener::class.java).flattenToString()
                val cn2 = ComponentName(context, WazeNotificationListener::class.java).flattenToShortString()
                enabledListeners.contains(cn1) || enabledListeners.contains(cn2)
            } catch (_: Exception) {
                false
            }
        }

        fun currentActiveInfo(nowMs: Long = System.currentTimeMillis()): WazeLiveInfo? {
            val cur = latestInfo ?: return null
            if (nowMs - cur.updatedAtMs > MAX_AGE_MS) return null
            return cur
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null || sbn.packageName != WAZE_PACKAGE) return
        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val normalText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()

        val body = when {
            bigText.isNotBlank() -> bigText
            normalText.isNotBlank() -> normalText
            else -> subText
        }

        if (title.isBlank() && body.isBlank()) return
        latestInfo = WazeLiveInfo(
            title = title,
            text = body,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn?.packageName == WAZE_PACKAGE) {
            // Не сбрасываем сразу, чтобы кратковременное обновление уведомления не обрывало подсказку
        }
    }
}
