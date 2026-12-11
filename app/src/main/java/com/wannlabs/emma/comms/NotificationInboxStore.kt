package com.wannlabs.emma.comms

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.wannlabs.emma.core.IncomingNotificationItem
import com.wannlabs.emma.core.SecureStorage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class DirectReplyHandle(
    val actionIntent: PendingIntent,
    val remoteInput: RemoteInput
)

/**
 * Rolling encrypted inbox of recent notifications and live SMS messages captured in the background.
 * Retains direct-reply RemoteInput handles and contentIntents, and synchronizes swipe-to-dismiss
 * and Clear All back to Android's real system notification tray via EmmaNotificationListenerService.
 */
class NotificationInboxStore(private val storage: SecureStorage) {
    private val _items = MutableStateFlow(storage.getRecentNotifications())
    val items: StateFlow<List<IncomingNotificationItem>> = _items.asStateFlow()

    private val _ongoingItems = MutableStateFlow<List<IncomingNotificationItem>>(emptyList())
    val ongoingItems: StateFlow<List<IncomingNotificationItem>> = _ongoingItems.asStateFlow()

    private val _dismissedHistory = MutableStateFlow<List<IncomingNotificationItem>>(emptyList())
    val dismissedHistory: StateFlow<List<IncomingNotificationItem>> = _dismissedHistory.asStateFlow()

    private val replyHandles = ConcurrentHashMap<String, DirectReplyHandle>()
    private val contentIntents = ConcurrentHashMap<String, PendingIntent>()

    fun recordOngoing(item: IncomingNotificationItem, contentIntent: PendingIntent? = null) {
        if (contentIntent != null) {
            contentIntents[item.id] = contentIntent
        }
        val current = _ongoingItems.value.filterNot {
            it.id == item.id || (item.systemKey.isNotBlank() && it.systemKey == item.systemKey)
        }
        _ongoingItems.value = (current + item).takeLast(20)
    }

    fun record(
        item: IncomingNotificationItem,
        replyHandle: DirectReplyHandle? = null,
        contentIntent: PendingIntent? = null
    ) {
        if (replyHandle != null) {
            replyHandles[item.id] = replyHandle
        }
        if (contentIntent != null) {
            contentIntents[item.id] = contentIntent
        }
        val current = _items.value.filterNot {
            it.id == item.id ||
                (item.systemKey.isNotBlank() && it.systemKey == item.systemKey) ||
                (it.packageName == item.packageName && it.sender == item.sender && it.text == item.text && kotlin.math.abs(it.timestampMs - item.timestampMs) < 3000L)
        }
        val updated = (current + item).takeLast(80)
        _items.value = updated
        storage.setRecentNotifications(updated)
    }

    /**
     * Dismisses a single notification from both Emma's Lock Screen / Screen Saver inbox
     * AND Android's real system notification shade (when Notification Access is connected).
     */
    fun dismiss(notificationId: String) {
        val target = _items.value.firstOrNull { it.id == notificationId }
        val updated = _items.value.filterNot { it.id == notificationId }
        _items.value = updated
        storage.setRecentNotifications(updated)
        if (target != null) {
            _dismissedHistory.value = (listOf(target) + _dismissedHistory.value.filterNot { it.id == target.id }).take(40)
        }
        replyHandles.remove(notificationId)
        contentIntents.remove(notificationId)
        if (target != null && target.systemKey.isNotBlank()) {
            EmmaNotificationListenerService.dismissNotification(target.systemKey)
        }
    }

    /**
     * Removes an entry locally when Android's notification shade reports it was already swiped away.
     */
    fun removeBySystemKey(systemKey: String) {
        if (systemKey.isBlank()) return
        val ongoingRemoved = _ongoingItems.value.filter { it.systemKey == systemKey }
        if (ongoingRemoved.isNotEmpty()) {
            _ongoingItems.value = _ongoingItems.value.filterNot { it.systemKey == systemKey }
            ongoingRemoved.forEach { contentIntents.remove(it.id) }
        }
        val removed = _items.value.filter { it.systemKey == systemKey }
        if (removed.isEmpty()) return
        val updated = _items.value.filterNot { it.systemKey == systemKey }
        _items.value = updated
        storage.setRecentNotifications(updated)
        removed.forEach {
            replyHandles.remove(it.id)
            contentIntents.remove(it.id)
        }
    }

    /**
     * Clears all dismissible notifications from Emma Lock Screen / Screen Saver / Shade and Android's shade.
     */
    fun dismissAll() {
        val prev = _items.value
        if (prev.isNotEmpty()) {
            _dismissedHistory.value = (prev.asReversed() + _dismissedHistory.value).distinctBy { it.id }.take(40)
        }
        _items.value = emptyList()
        storage.setRecentNotifications(emptyList())
        replyHandles.clear()
        contentIntents.clear()
        EmmaNotificationListenerService.dismissAllNotifications()
    }

    /**
     * Opens the notification's original PendingIntent (or falls back to launching its app).
     */
    fun openNotification(context: Context, item: IncomingNotificationItem): Boolean {
        val pi = contentIntents[item.id]
        if (pi != null) {
            val ok = runCatching { pi.send(); true }.getOrDefault(false)
            if (ok) return true
        }
        val launch = context.packageManager.getLaunchIntentForPackage(item.packageName) ?: return false
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(launch); true }.getOrDefault(false)
    }

    fun query(appFilter: String = "", textQuery: String = "", limit: Int = 15): List<IncomingNotificationItem> {
        val appLower = appFilter.trim().lowercase()
        val qLower = textQuery.trim().lowercase()
        return _items.value
            .asReversed()
            .filter { item ->
                val appOk = appLower.isBlank() ||
                    item.appName.lowercase().contains(appLower) ||
                    item.packageName.lowercase().contains(appLower)
                val qOk = qLower.isBlank() ||
                    item.sender.lowercase().contains(qLower) ||
                    item.text.lowercase().contains(qLower)
                appOk && qOk
            }
            .take(limit.coerceIn(1, 30))
    }

    fun replyDirect(context: Context, notificationId: String, replyMessage: String): Result<String> =
        runCatching {
            val handle = replyHandles[notificationId]
                ?: error("Direct reply is no longer available for that notification.")
            val fillIn = Intent()
            val bundle = Bundle().apply {
                putCharSequence(handle.remoteInput.resultKey, replyMessage)
            }
            RemoteInput.addResultsToIntent(arrayOf(handle.remoteInput), fillIn, bundle)
            handle.actionIntent.send(context, 0, fillIn)
            "Reply sent: \"$replyMessage\""
        }

    companion object {
        private val fmt = SimpleDateFormat("MMM d, h:mm a", Locale.US)

        fun filterForDisplay(
            items: List<IncomingNotificationItem>,
            mutedPackages: List<String>,
            maxCount: Int
        ): List<IncomingNotificationItem> {
            val muted = mutedPackages.map { it.lowercase(Locale.US) }.toSet()
            return items
                .asReversed()
                .filterNot { it.packageName.lowercase(Locale.US) in muted }
                .take(maxCount.coerceIn(1, 20))
        }

        fun formatNotifications(list: List<IncomingNotificationItem>): String {
            if (list.isEmpty()) return "No recent notifications captured yet. Make sure Notification Access is enabled in Settings."
            return list.joinToString("\n") { n ->
                val time = fmt.format(Date(n.timestampMs))
                val replyTag = if (n.canDirectReply) " [reply_id:${n.id}]" else ""
                "- [$time] ${n.appName} · ${n.sender}: ${n.text.replace("\n", " ")}$replyTag"
            }
        }

        fun extractDirectReply(notification: Notification?): DirectReplyHandle? {
            val actions = notification?.actions ?: return null
            for (action in actions) {
                val ri = action.remoteInputs?.firstOrNull() ?: continue
                val pi = action.actionIntent ?: continue
                return DirectReplyHandle(pi, ri)
            }
            return null
        }
    }
}
