package com.wannlabs.emma.background

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.wannlabs.emma.MainActivity
import com.wannlabs.emma.R
import com.wannlabs.emma.actions.ActionProtocol
import com.wannlabs.emma.api.EmmaChatClient
import com.wannlabs.emma.api.EmmaWritingStyleClient
import com.wannlabs.emma.api.WannlabsCalendarClient
import com.wannlabs.emma.comms.NotificationInboxStore
import com.wannlabs.emma.comms.PhoneCommsReader
import com.wannlabs.emma.comms.WritingHabitLearner
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.core.EmmaConfig
import com.wannlabs.emma.core.ScheduledBackgroundTask
import com.wannlabs.emma.core.SecureStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * Manages scheduled, recurring, and incoming-message-triggered background Emma routines.
 * Persists tasks in encrypted storage, schedules AlarmManager wakeups, gathers fresh phone context
 * (SMS, notifications, missed calls, Wannlabs Calendar), runs Emma in the background, and notifies the user.
 */
class BackgroundTaskManager(
    private val context: Context,
    private val storage: SecureStorage,
    private val chatClient: EmmaChatClient,
    private val commsReader: PhoneCommsReader,
    private val notificationInbox: NotificationInboxStore,
    private val calendarClient: WannlabsCalendarClient,
    private val writingHabitLearner: WritingHabitLearner,
    private val writingStyleClient: EmmaWritingStyleClient,
    private val scope: CoroutineScope
) {
    private val _tasks = MutableStateFlow(storage.getScheduledTasks())
    val tasks: StateFlow<List<ScheduledBackgroundTask>> = _tasks.asStateFlow()

    fun scheduleTask(
        label: String,
        prompt: String,
        delayMinutes: Int? = null,
        timeHHMM: String? = null,
        repeatDaily: Boolean = false,
        repeatIntervalMinutes: Int = 0,
        triggerKeyword: String = ""
    ): ScheduledBackgroundTask {
        val nextRunAt = computeNextRunMs(delayMinutes, timeHHMM, repeatIntervalMinutes)
        val task = ScheduledBackgroundTask(
            id = UUID.randomUUID().toString(),
            label = label.ifBlank { prompt.take(48) },
            prompt = prompt,
            nextRunAtMs = nextRunAt,
            repeatDaily = repeatDaily,
            repeatIntervalMinutes = repeatIntervalMinutes,
            triggerKeyword = triggerKeyword.trim()
        )
        val nextList = _tasks.value + task
        persist(nextList)
        if (task.triggerKeyword.isBlank()) {
            scheduleAlarm(task)
        }
        return task
    }

    fun cancelTask(taskId: String): Boolean {
        val existing = _tasks.value.firstOrNull { it.id == taskId } ?: return false
        cancelAlarm(existing.id)
        persist(_tasks.value.filterNot { it.id == taskId })
        return true
    }

    fun rescheduleAllAlarms() {
        val now = System.currentTimeMillis()
        val updated = _tasks.value.map { t ->
            if (!t.enabled || t.triggerKeyword.isNotBlank()) return@map t
            if (t.nextRunAtMs <= now) {
                if (t.repeatDaily) t.copy(nextRunAtMs = t.nextRunAtMs + DAY_MS)
                else if (t.repeatIntervalMinutes > 0) t.copy(nextRunAtMs = now + t.repeatIntervalMinutes * 60_000L)
                else t
            } else t
        }
        persist(updated)
        updated.filter { it.enabled && it.triggerKeyword.isBlank() && it.nextRunAtMs > now }
            .forEach { scheduleAlarm(it) }
    }

    fun runTaskNow(taskId: String) {
        val task = _tasks.value.firstOrNull { it.id == taskId } ?: return
        scope.launch(Dispatchers.IO) {
            executeTask(task)
        }
    }

    fun onIncomingMessage(
        source: String,
        sender: String,
        body: String,
        notificationId: String? = null,
        packageName: String = ""
    ) {
        // 1. Evaluate per-contact adaptive writing-habit & auto-reply rules
        val contactRule = writingHabitLearner.findContactRule(sender)
        if (contactRule != null && body.isNotBlank()) {
            scope.launch(Dispatchers.IO) {
                val appCtx = WritingHabitLearner.resolveAppChannel(packageName.ifBlank { source })
                val eval = writingStyleClient.evaluateAutoReply(
                    channel = appCtx.channel,
                    incomingMessage = body,
                    senderName = sender,
                    contactKey = contactRule.contactKey,
                    language = storage.getLanguage()
                )
                val replyText = eval.selectedOption?.reply.orEmpty()
                if (eval.decision == "auto_reply" && replyText.isNotBlank() && !notificationId.isNullOrBlank()) {
                    val sent = notificationInbox.replyDirect(context, notificationId, replyText)
                    if (sent.isSuccess) {
                        postResultNotification(
                            title = "Olvie replied to $sender (${eval.selectedOption?.label ?: "Adaptive"})",
                            body = replyText,
                            notificationId = ("auto_${sender}_$notificationId").hashCode()
                        )
                    } else {
                        postResultNotification(
                            title = "Olvie drafted reply for $sender",
                            body = "$replyText\n(${eval.reason})",
                            notificationId = ("draft_$sender").hashCode()
                        )
                    }
                } else if (replyText.isNotBlank()) {
                    val holdNote = if (eval.riskFlags.isNotEmpty()) " [Held for review: ${eval.riskFlags.joinToString()}]" else ""
                    postResultNotification(
                        title = "Olvie suggested reply for $sender$holdNote",
                        body = replyText,
                        notificationId = ("draft_$sender").hashCode()
                    )
                }
            }
        }

        // 2. Evaluate keyword-triggered background watchers
        val watchers = _tasks.value.filter { it.enabled && it.triggerKeyword.isNotBlank() }
        if (watchers.isEmpty()) return
        val combined = "$source $sender $body".lowercase()
        watchers.forEach { watcher ->
            val kw = watcher.triggerKeyword.lowercase()
            if (kw == "*" || kw == "all" || combined.contains(kw)) {
                scope.launch(Dispatchers.IO) {
                    val prompt = "${watcher.prompt}\n\nTriggered by new $source message from $sender:\n\"$body\""
                    executeTask(watcher.copy(prompt = prompt), reschedule = false)
                }
            }
        }
    }

    suspend fun executeTask(task: ScheduledBackgroundTask, reschedule: Boolean = true) {
        val phoneContext = gatherLivePhoneDigest()
        val system = """
You are Emma running a background task on the user's Android phone.
Be concise, clear, and actionable (2-5 short bullet points max) because your answer is delivered as a phone notification.
Here is live context from the user's phone right now:
$phoneContext
""".trimIndent()

        val resultText = chatClient.completeStateless(system, task.prompt, storage.getSelectedModel())
            .getOrElse { e -> "Background task couldn't reach Olvie: ${e.message}" }
            .trim()
            .ifBlank { "Task completed." }

        postResultNotification(
            title = "Olvie · ${task.label}",
            body = resultText,
            notificationId = task.id.hashCode()
        )

        val now = System.currentTimeMillis()
        val updatedList = _tasks.value.mapNotNull { cur ->
            if (cur.id != task.id) return@mapNotNull cur
            if (!reschedule || cur.triggerKeyword.isNotBlank()) {
                cur.copy(lastRunAtMs = now, lastResultPreview = resultText.take(180))
            } else if (cur.repeatDaily) {
                val next = cur.copy(
                    nextRunAtMs = now + DAY_MS,
                    lastRunAtMs = now,
                    lastResultPreview = resultText.take(180)
                )
                scheduleAlarm(next)
                next
            } else if (cur.repeatIntervalMinutes > 0) {
                val next = cur.copy(
                    nextRunAtMs = now + cur.repeatIntervalMinutes * 60_000L,
                    lastRunAtMs = now,
                    lastResultPreview = resultText.take(180)
                )
                scheduleAlarm(next)
                next
            } else {
                cur.copy(
                    enabled = false,
                    lastRunAtMs = now,
                    lastResultPreview = resultText.take(180)
                )
            }
        }
        persist(updatedList)
    }

    fun postResultNotification(title: String, body: String, notificationId: Int = System.currentTimeMillis().toInt()) {
        val openIntent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pi = PendingIntent.getActivity(
            context,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(context, EmmaConfig.NOTIFICATION_CHANNEL_RESULTS)
            .setSmallIcon(R.drawable.ic_emma_tile)
            .setContentTitle(title)
            .setContentText(body.take(120))
            .setStyle(NotificationCompat.BigTextStyle().bigText(body.take(800)))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        runCatching {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm?.notify(notificationId, notif)
        }
    }

    private suspend fun gatherLivePhoneDigest(): String {
        val sb = StringBuilder()
        val sms = commsReader.readRecentSms(limit = 8).getOrNull()
        if (!sms.isNullOrEmpty()) {
            sb.appendLine("Recent SMS:")
            sb.appendLine(PhoneCommsReader.formatSmsList(sms))
        }
        val notifs = notificationInbox.query(limit = 10)
        if (notifs.isNotEmpty()) {
            sb.appendLine("Recent App Notifications:")
            sb.appendLine(NotificationInboxStore.formatNotifications(notifs))
        }
        val missed = commsReader.readRecentCalls(limit = 5, missedOnly = true).getOrNull()
        if (!missed.isNullOrEmpty()) {
            sb.appendLine("Missed Calls:")
            sb.appendLine(PhoneCommsReader.formatCallList(missed))
        }
        val cal = calendarClient.listItems(
            Instant.now().toString(),
            Instant.now().plus(2, ChronoUnit.DAYS).toString()
        ).getOrNull()
        if (!cal.isNullOrEmpty()) {
            sb.appendLine("Wannlabs Calendar (next 48h):")
            cal.take(6).forEach { ev ->
                sb.appendLine("- ${ev.title} (${ev.startIso.take(16).replace('T', ' ')})")
            }
        }
        return sb.toString().ifBlank { "No recent messages or calendar events found." }
    }

    private fun scheduleAlarm(task: ScheduledBackgroundTask) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = alarmPendingIntent(task.id)
        val triggerAt = task.nextRunAtMs.coerceAtLeast(System.currentTimeMillis() + 5_000L)
        runCatching {
            val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
            if (canExact) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            }
        }
    }

    private fun cancelAlarm(taskId: String) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        am.cancel(alarmPendingIntent(taskId))
    }

    private fun alarmPendingIntent(taskId: String): PendingIntent {
        val intent = Intent(context, BackgroundTaskReceiver::class.java).apply {
            action = ACTION_RUN_SCHEDULED_TASK
            putExtra(EXTRA_TASK_ID, taskId)
        }
        return PendingIntent.getBroadcast(
            context,
            taskId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun persist(list: List<ScheduledBackgroundTask>) {
        _tasks.value = list
        storage.setScheduledTasks(list)
    }

    companion object {
        const val ACTION_RUN_SCHEDULED_TASK = "com.wannlabs.emma.ACTION_RUN_SCHEDULED_TASK"
        const val EXTRA_TASK_ID = "extra_task_id"
        private const val DAY_MS = 24L * 60L * 60L * 1000L

        fun computeNextRunMs(
            delayMinutes: Int?,
            timeHHMM: String?,
            repeatIntervalMinutes: Int,
            now: ZonedDateTime = ZonedDateTime.now()
        ): Long {
            if (delayMinutes != null && delayMinutes > 0) {
                return now.plusMinutes(delayMinutes.toLong()).toInstant().toEpochMilli()
            }
            if (!timeHHMM.isNullOrBlank()) {
                val parts = timeHHMM.trim().split(":")
                val h = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23)
                val m = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 0
                if (h != null) {
                    var target = now.withHour(h).withMinute(m).withSecond(0).withNano(0)
                    if (!target.isAfter(now)) target = target.plusDays(1)
                    return target.toInstant().toEpochMilli()
                }
            }
            if (repeatIntervalMinutes > 0) {
                return now.plusMinutes(repeatIntervalMinutes.toLong()).toInstant().toEpochMilli()
            }
            return now.plusMinutes(15).toInstant().toEpochMilli()
        }
    }
}

class BackgroundTaskReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != BackgroundTaskManager.ACTION_RUN_SCHEDULED_TASK) return
        val taskId = intent.getStringExtra(BackgroundTaskManager.EXTRA_TASK_ID) ?: return
        EmmaBackgroundService.ensureRunning(context)
        val pending = goAsync()
        val container = EmmaApp.containerOf(context.applicationContext)
        container.appScope.launch(Dispatchers.IO) {
            try {
                val task = container.backgroundTaskManager.tasks.value.firstOrNull { it.id == taskId }
                if (task != null && task.enabled) {
                    container.backgroundTaskManager.executeTask(task)
                }
            } finally {
                pending.finish()
            }
        }
    }
}

class EmmaBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val act = intent.action ?: return
        if (act != Intent.ACTION_BOOT_COMPLETED && act != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val container = EmmaApp.containerOf(context.applicationContext)
        if (container.storage.isBackgroundModeEnabled()) {
            EmmaBackgroundService.ensureRunning(context)
        }
        container.backgroundTaskManager.rescheduleAllAlarms()
    }
}
