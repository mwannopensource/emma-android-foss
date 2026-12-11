package com.wannlabs.emma.comms

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.core.IncomingNotificationItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Listens to incoming notifications across messaging & productivity apps (WhatsApp, Messages,
 * Mail, Instagram, Telegram, Slack, etc.) so Emma can read, summarize, watch, reply,
 * and synchronize Lock Screen / Screen Saver swipe-to-dismiss with Android's system tray.
 */
class EmmaNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        activeInstance = this
        _connected.value = true
        // Snapshot currently active notifications immediately
        runCatching {
            activeNotifications?.forEach { ingest(it, triggerWatchers = false) }
        }
    }

    override fun onListenerDisconnected() {
        if (activeInstance === this) activeInstance = null
        _connected.value = false
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        if (activeInstance === this) activeInstance = null
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        ingest(sbn, triggerWatchers = true)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val key = sbn?.key ?: return
        runCatching {
            EmmaApp.containerOf(applicationContext).notificationInbox.removeBySystemKey(key)
        }
    }

    private fun ingest(sbn: StatusBarNotification, triggerWatchers: Boolean) {
        val pkg = sbn.packageName.orEmpty()
        if (pkg.isBlank()) return
        val notif = sbn.notification ?: return
        val isOngoing = (notif.flags and Notification.FLAG_ONGOING_EVENT) != 0 || !sbn.isClearable
        val isLowPriority = @Suppress("DEPRECATION") (notif.priority <= Notification.PRIORITY_LOW)
        val isSystemOrSelf = pkg == packageName || pkg == "android" || pkg == "com.android.systemui"

        val extras = notif.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val text = bigText.ifBlank {
            extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        }
        if (title.isBlank() && text.isBlank()) return

        val appName = runCatching {
            val ai = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(ai).toString()
        }.getOrDefault(pkg.substringAfterLast('.'))

        val container = EmmaApp.containerOf(applicationContext)

        if (isOngoing || isSystemOrSelf) {
            val ongoingItem = IncomingNotificationItem(
                id = "ongoing_${pkg}_${sbn.id}",
                packageName = pkg,
                appName = appName,
                sender = title.ifBlank { appName },
                text = text.take(300),
                timestampMs = sbn.postTime,
                canDirectReply = false,
                systemKey = sbn.key.orEmpty(),
                isSilent = isLowPriority || isOngoing,
                isOngoing = isOngoing
            )
            container.notificationInbox.recordOngoing(ongoingItem, notif.contentIntent)
            return
        }

        val replyHandle = NotificationInboxStore.extractDirectReply(notif)
        val item = IncomingNotificationItem(
            id = "${pkg}_${sbn.id}_${sbn.postTime}",
            packageName = pkg,
            appName = appName,
            sender = title.ifBlank { appName },
            text = text.take(500),
            timestampMs = sbn.postTime,
            canDirectReply = replyHandle != null,
            systemKey = sbn.key.orEmpty(),
            isSilent = isLowPriority,
            isOngoing = false
        )

        container.notificationInbox.record(item, replyHandle, notif.contentIntent)
        if (triggerWatchers) {
            container.backgroundTaskManager.onIncomingMessage(
                source = item.appName,
                sender = item.sender,
                body = item.text,
                notificationId = if (item.canDirectReply) item.id else null,
                packageName = item.packageName
            )
        }
    }

    companion object {
        @Volatile
        private var activeInstance: EmmaNotificationListenerService? = null

        private val _connected = MutableStateFlow(false)
        val connected: StateFlow<Boolean> = _connected.asStateFlow()

        fun dismissNotification(systemKey: String): Boolean {
            val svc = activeInstance ?: return false
            if (systemKey.isBlank()) return false
            return runCatching { svc.cancelNotification(systemKey); true }.getOrDefault(false)
        }

        fun dismissAllNotifications(): Boolean {
            val svc = activeInstance ?: return false
            return runCatching { svc.cancelAllNotifications(); true }.getOrDefault(false)
        }
    }
}
