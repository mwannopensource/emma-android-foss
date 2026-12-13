package com.wannlabs.emma.actions

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.telephony.SmsManager
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.wannlabs.emma.api.WannlabsCalendarClient
import com.wannlabs.emma.background.BackgroundTaskManager
import com.wannlabs.emma.background.EmmaBackgroundService
import com.wannlabs.emma.comms.DeviceLocationProvider
import com.wannlabs.emma.comms.NotificationInboxStore
import com.wannlabs.emma.comms.PhoneCommsReader
import com.wannlabs.emma.core.DeviceActionResult
import com.wannlabs.emma.core.EmmaConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.Locale

/**
 * Executes native Android phone actions, SMS/Notification/Call readers, Background Tasks,
 * and Wannlabs Calendar actions on behalf of Emma.
 */
class PhoneActionExecutor(
    private val context: Context,
    private val calendarClient: WannlabsCalendarClient,
    private val commsReader: PhoneCommsReader,
    private val locationProvider: DeviceLocationProvider,
    private val notificationInbox: NotificationInboxStore,
    private val backgroundTaskManager: BackgroundTaskManager
) {
    suspend fun execute(name: String, args: Map<String, String>): DeviceActionResult =
        withContext(Dispatchers.IO) {
            runCatching {
                when (name) {
                    "get_location" -> getLocation()
                    "search_nearby" -> searchNearby(args["query"].orEmpty())
                    "read_sms" -> readSms(args)
                    "read_notifications" -> readNotifications(args)
                    "reply_notification" -> replyNotification(args)
                    "read_calls" -> readCalls(args)
                    "schedule_task" -> scheduleTask(args)
                    "list_background_tasks" -> listBackgroundTasks()
                    "cancel_background_task" -> cancelBackgroundTask(args["id"].orEmpty())
                    "set_alarm" -> setAlarm(args)
                    "set_timer" -> setTimer(args)
                    "open_app" -> openApp(args["app"].orEmpty())
                    "call_contact" -> callContact(args["contact"].orEmpty())
                    "send_sms" -> sendSms(args["to"].orEmpty(), args["message"].orEmpty())
                    "send_whatsapp" -> sendWhatsApp(args["to"].orEmpty(), args["message"].orEmpty())
                    "compose_email" -> composeEmail(
                        to = args["to"].orEmpty(),
                        subject = args["subject"].orEmpty(),
                        body = args["body"].orEmpty()
                    )
                    "navigate" -> navigate(args["destination"].orEmpty())
                    "play_media" -> playMedia(args["query"].orEmpty())
                    "toggle_flashlight" -> toggleFlashlight(args["on"]?.lowercase() != "false")
                    "device_control" -> deviceControl(args["command"].orEmpty())
                    "open_url" -> openUrl(args["url"].orEmpty())
                    "open_settings" -> deviceControl("settings")
                    "calendar_list" -> listCalendarEvents(args["days"]?.toIntOrNull() ?: 7)
                    "calendar_create" -> createCalendarEvent(args)
                    else -> DeviceActionResult(false, "Unknown phone action: $name")
                }
            }.getOrElse { e ->
                DeviceActionResult(false, "Couldn't run ${name.replace('_', ' ')}: ${e.message}")
            }
        }

    private suspend fun getLocation(): DeviceActionResult {
        if (!locationProvider.hasLocationPermission()) {
            return DeviceActionResult(false, "Location permission isn't granted yet. Open Settings -> Phone Permissions to enable GPS.")
        }
        val loc = locationProvider.getCurrentLocation(forceFresh = true)
            ?: return DeviceActionResult(false, "Couldn't get a GPS fix right now. Make sure Location is turned on.")
        val desc = loc.toPromptLine()
        return DeviceActionResult(true, "Located: $desc", "Current user GPS location: $desc")
    }

    private suspend fun searchNearby(query: String): DeviceActionResult {
        val q = query.trim().ifBlank { return DeviceActionResult(false, "Nothing specified to search nearby.") }
        val loc = locationProvider.getCurrentLocation(forceFresh = false)
        val uri = if (loc != null) {
            Uri.parse("geo:${loc.latitude},${loc.longitude}?q=${Uri.encode(q)}")
        } else {
            Uri.parse("geo:0,0?q=${Uri.encode(q)}")
        }
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return DeviceActionResult(true, "Searching nearby for \"$q\" on Maps.")
    }

    private fun readSms(args: Map<String, String>): DeviceActionResult {
        val contact = args["contact"].orEmpty()
        val query = args["query"].orEmpty()
        val limit = args["limit"]?.toIntOrNull() ?: 12
        return commsReader.readRecentSms(contact, query, limit).fold(
            onSuccess = { msgs ->
                val formatted = PhoneCommsReader.formatSmsList(msgs)
                DeviceActionResult(true, "Read ${msgs.size} SMS message(s).", formatted)
            },
            onFailure = { e -> DeviceActionResult(false, e.message ?: "Couldn't read SMS.") }
        )
    }

    private fun readNotifications(args: Map<String, String>): DeviceActionResult {
        val app = args["app"].orEmpty()
        val query = args["query"].orEmpty()
        val limit = args["limit"]?.toIntOrNull() ?: 15
        val list = notificationInbox.query(app, query, limit)
        val formatted = NotificationInboxStore.formatNotifications(list)
        return DeviceActionResult(true, "Read ${list.size} notification(s).", formatted)
    }

    private fun replyNotification(args: Map<String, String>): DeviceActionResult {
        val id = args["id"].orEmpty().trim()
        val msg = args["message"].orEmpty().trim()
        if (id.isBlank() || msg.isBlank()) {
            return DeviceActionResult(false, "Notification reply needs both id and message.")
        }
        return notificationInbox.replyDirect(context, id, msg).fold(
            onSuccess = { DeviceActionResult(true, it) },
            onFailure = { e -> DeviceActionResult(false, e.message ?: "Direct reply failed.") }
        )
    }

    private fun readCalls(args: Map<String, String>): DeviceActionResult {
        val limit = args["limit"]?.toIntOrNull() ?: 12
        val missedOnly = args["missedOnly"]?.lowercase() == "true"
        return commsReader.readRecentCalls(limit, missedOnly).fold(
            onSuccess = { calls ->
                val formatted = PhoneCommsReader.formatCallList(calls)
                DeviceActionResult(true, "Read ${calls.size} call log entry(s).", formatted)
            },
            onFailure = { e -> DeviceActionResult(false, e.message ?: "Couldn't read call log.") }
        )
    }

    private fun scheduleTask(args: Map<String, String>): DeviceActionResult {
        val prompt = args["prompt"].orEmpty().ifBlank { args["label"].orEmpty() }
        if (prompt.isBlank()) return DeviceActionResult(false, "Background task needs a prompt.")
        val label = args["label"].orEmpty().ifBlank { prompt.take(44) }
        val delayMin = args["delayMinutes"]?.toIntOrNull()
        val timeHHMM = args["timeHHMM"]?.ifBlank { null }
        val repeatDaily = args["repeatDaily"]?.lowercase() == "true"
        val repeatInterval = args["repeatIntervalMinutes"]?.toIntOrNull() ?: 0
        val keyword = args["triggerKeyword"].orEmpty()

        EmmaBackgroundService.ensureRunning(context)
        val created = backgroundTaskManager.scheduleTask(
            label = label,
            prompt = prompt,
            delayMinutes = delayMin,
            timeHHMM = timeHHMM,
            repeatDaily = repeatDaily,
            repeatIntervalMinutes = repeatInterval,
            triggerKeyword = keyword
        )
        val whenDesc = when {
            created.triggerKeyword.isNotBlank() -> "watching incoming messages for \"${created.triggerKeyword}\""
            else -> {
                val fmt = SimpleDateFormat("MMM d, h:mm a", Locale.US)
                val daily = if (created.repeatDaily) " (daily)" else ""
                "scheduled for ${fmt.format(Date(created.nextRunAtMs))}$daily"
            }
        }
        return DeviceActionResult(true, "Background task \"${created.label}\" $whenDesc.")
    }

    private fun listBackgroundTasks(): DeviceActionResult {
        val list = backgroundTaskManager.tasks.value
        if (list.isEmpty()) {
            return DeviceActionResult(true, "No background tasks scheduled.", "No background tasks currently scheduled.")
        }
        val fmt = SimpleDateFormat("MMM d, h:mm a", Locale.US)
        val summary = list.joinToString("\n") { t ->
            val mode = when {
                t.triggerKeyword.isNotBlank() -> "Watcher: \"${t.triggerKeyword}\""
                t.repeatDaily -> "Daily at ${fmt.format(Date(t.nextRunAtMs))}"
                else -> "Next: ${fmt.format(Date(t.nextRunAtMs))}"
            }
            "- [${t.id.take(8)}] ${t.label} ($mode, ${if (t.enabled) "active" else "done"})"
        }
        return DeviceActionResult(true, "${list.size} background task(s).", summary)
    }

    private fun cancelBackgroundTask(idOrPrefix: String): DeviceActionResult {
        val target = backgroundTaskManager.tasks.value.firstOrNull {
            it.id == idOrPrefix || it.id.startsWith(idOrPrefix) || it.label.equals(idOrPrefix, ignoreCase = true)
        } ?: return DeviceActionResult(false, "Couldn't find background task \"$idOrPrefix\".")
        backgroundTaskManager.cancelTask(target.id)
        return DeviceActionResult(true, "Cancelled background task \"${target.label}\".")
    }

    private fun setAlarm(args: Map<String, String>): DeviceActionResult {
        val hour = (args["hour"]?.toIntOrNull() ?: 7).coerceIn(0, 23)
        val minute = (args["minute"]?.toIntOrNull() ?: 0).coerceIn(0, 59)
        val message = args["message"].orEmpty().ifBlank { "Olvie Alarm" }
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, message)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        val formatted = "%02d:%02d".format(hour, minute)
        return DeviceActionResult(true, "Alarm set for $formatted ($message).")
    }

    private fun setTimer(args: Map<String, String>): DeviceActionResult {
        val seconds = (args["seconds"]?.toIntOrNull() ?: 60).coerceIn(1, 86_400)
        val message = args["message"].orEmpty().ifBlank { "Olvie Timer" }
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, message)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        val human = if (seconds >= 60 && seconds % 60 == 0) "${seconds / 60} min" else "$seconds sec"
        return DeviceActionResult(true, "Timer started for $human ($message).")
    }

    fun findAppPackage(query: String): Pair<String, String>? {
        val clean = query.trim().lowercase()
        if (clean.isBlank()) return null

        val aliasPackage = when (clean) {
            "mail", "wannlabs mail", "email" -> EmmaConfig.WANNLABS_MAIL_PACKAGE
            "calendar", "wannlabs calendar" -> EmmaConfig.WANNLABS_CALENDAR_PACKAGE
            "maps", "google maps" -> "com.google.android.apps.maps"
            "youtube" -> "com.google.android.youtube"
            "youtube music", "yt music" -> "com.google.android.apps.youtube.music"
            "spotify" -> "com.spotify.music"
            "whatsapp" -> "com.whatsapp"
            "chrome", "browser" -> "com.android.chrome"
            "camera" -> "com.android.camera2"
            "settings" -> "com.android.settings"
            else -> null
        }

        val pm = context.packageManager
        if (aliasPackage != null && pm.getLaunchIntentForPackage(aliasPackage) != null) {
            val label = runCatching {
                pm.getApplicationLabel(pm.getApplicationInfo(aliasPackage, 0)).toString()
            }.getOrDefault(query)
            return aliasPackage to label
        }

        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(mainIntent, 0)
        var bestScore = 0
        var bestMatch: Pair<String, String>? = null

        for (ri in apps) {
            val pkg = ri.activityInfo.packageName
            val label = ri.loadLabel(pm).toString()
            val labelLower = label.lowercase()
            val score = when {
                labelLower == clean || pkg.lowercase() == clean -> 100
                labelLower.startsWith(clean) -> 80
                labelLower.contains(clean) -> 60
                pkg.lowercase().contains(clean) -> 40
                else -> 0
            }
            if (score > bestScore) {
                bestScore = score
                bestMatch = pkg to label
            }
        }
        return bestMatch
    }

    fun openApp(appQuery: String): DeviceActionResult {
        val found = findAppPackage(appQuery)
            ?: return DeviceActionResult(false, "I couldn't find an installed app named \"$appQuery\".")
        val launch = context.packageManager.getLaunchIntentForPackage(found.first)
            ?: return DeviceActionResult(false, "Cannot launch ${found.second}.")
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launch)
        return DeviceActionResult(true, "Opened ${found.second}.")
    }

    private fun callContact(target: String): DeviceActionResult {
        val number = resolvePhoneNumber(target)
            ?: return DeviceActionResult(false, "Couldn't find a phone number for \"$target\".")
        val canDirectCall = hasPermission(Manifest.permission.CALL_PHONE)
        val action = if (canDirectCall) Intent.ACTION_CALL else Intent.ACTION_DIAL
        val intent = Intent(action, Uri.parse("tel:${Uri.encode(number)}")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return DeviceActionResult(
            true,
            if (canDirectCall) "Calling $target ($number)…" else "Opened dialer for $target ($number)."
        )
    }

    @Suppress("DEPRECATION")
    private fun sendSms(to: String, message: String): DeviceActionResult {
        val number = resolvePhoneNumber(to)
            ?: return DeviceActionResult(false, "Couldn't find a phone number for \"$to\".")
        if (hasPermission(Manifest.permission.SEND_SMS) && message.isNotBlank()) {
            val res = com.wannlabs.emma.core.EmmaApp.containerOf(context)
                .smsMmsRepository
                .sendSmsImmediate(number, message)
            return res.fold(
                onSuccess = { DeviceActionResult(true, "SMS sent to $to ($number).") },
                onFailure = { e -> DeviceActionResult(false, e.message ?: "Failed to send SMS.") }
            )
        }
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(number)}")).apply {
            putExtra("sms_body", message)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return DeviceActionResult(true, "Opened SMS draft to $to.")
    }

    private fun sendWhatsApp(to: String, message: String): DeviceActionResult {
        val number = resolvePhoneNumber(to)?.filter { it.isDigit() }
        val encodedText = URLEncoder.encode(message, "UTF-8")
        val uri = if (!number.isNullOrBlank()) {
            Uri.parse("https://wa.me/$number?text=$encodedText")
        } else {
            Uri.parse("https://api.whatsapp.com/send?text=$encodedText")
        }
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return DeviceActionResult(true, "Opened WhatsApp for $to.")
    }

    private fun composeEmail(to: String, subject: String, body: String): DeviceActionResult {
        val uri = Uri.parse(
            "mailto:${Uri.encode(to)}?subject=${Uri.encode(subject)}&body=${Uri.encode(body)}"
        )
        val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return DeviceActionResult(true, "Opened email draft to ${to.ifBlank { "recipient" }}.")
    }

    private fun navigate(destination: String): DeviceActionResult {
        if (destination.isBlank()) return DeviceActionResult(false, "No destination provided.")
        val navIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("google.navigation:q=${Uri.encode(destination)}")
        ).apply {
            setPackage("com.google.android.apps.maps")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val fallbackIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("geo:0,0?q=${Uri.encode(destination)}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (navIntent.resolveActivity(context.packageManager) != null) {
            context.startActivity(navIntent)
        } else {
            context.startActivity(fallbackIntent)
        }
        return DeviceActionResult(true, "Starting navigation to $destination.")
    }

    private fun playMedia(query: String): DeviceActionResult {
        if (query.isBlank()) return DeviceActionResult(false, "No song or artist specified.")
        val intent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
            putExtra(android.app.SearchManager.QUERY, query)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (intent.resolveActivity(context.packageManager) != null) {
            context.startActivity(intent)
            return DeviceActionResult(true, "Playing \"$query\".")
        }
        val ytUrl = "https://music.youtube.com/search?q=${URLEncoder.encode(query, "UTF-8")}"
        return openUrl(ytUrl)
    }

    private fun toggleFlashlight(on: Boolean): DeviceActionResult {
        val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
            val chars = cameraManager.getCameraCharacteristics(id)
            chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: cameraManager.cameraIdList.firstOrNull()
            ?: return DeviceActionResult(false, "No camera flash found on this device.")
        cameraManager.setTorchMode(cameraId, on)
        return DeviceActionResult(true, if (on) "Flashlight turned on." else "Flashlight turned off.")
    }

    private fun deviceControl(command: String): DeviceActionResult {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return when (command.lowercase().trim()) {
            "volume_up" -> {
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                DeviceActionResult(true, "Volume raised.")
            }
            "volume_down" -> {
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                DeviceActionResult(true, "Volume lowered.")
            }
            "mute" -> {
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                DeviceActionResult(true, "Media muted.")
            }
            "media_pause", "media_play" -> {
                audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
                audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
                DeviceActionResult(true, "Toggled media playback.")
            }
            "media_next" -> {
                audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_NEXT))
                audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_NEXT))
                DeviceActionResult(true, "Skipped to next track.")
            }
            "media_previous" -> {
                audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PREVIOUS))
                audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PREVIOUS))
                DeviceActionResult(true, "Went to previous track.")
            }
            "dnd_on", "dnd_off" -> {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (nm.isNotificationPolicyAccessGranted) {
                    val filter = if (command.lowercase() == "dnd_on") {
                        NotificationManager.INTERRUPTION_FILTER_PRIORITY
                    } else {
                        NotificationManager.INTERRUPTION_FILTER_ALL
                    }
                    nm.setInterruptionFilter(filter)
                    DeviceActionResult(true, if (command.lowercase() == "dnd_on") "Do Not Disturb enabled." else "Do Not Disturb disabled.")
                } else {
                    context.startActivity(
                        Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                    DeviceActionResult(true, "Opened Do Not Disturb access settings.")
                }
            }
            "wifi_panel", "wifi" -> {
                val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Settings.Panel.ACTION_INTERNET_CONNECTIVITY
                } else {
                    Settings.ACTION_WIFI_SETTINGS
                }
                context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                DeviceActionResult(true, "Opened Internet & Wi-Fi panel.")
            }
            "bluetooth" -> {
                context.startActivity(
                    Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                DeviceActionResult(true, "Opened Bluetooth settings.")
            }
            else -> {
                context.startActivity(
                    Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                DeviceActionResult(true, "Opened Android Settings.")
            }
        }
    }

    private fun openUrl(rawUrl: String): DeviceActionResult {
        val url = normalizeUrl(rawUrl) ?: return DeviceActionResult(false, "Invalid URL.")
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return DeviceActionResult(true, "Opened $url")
    }

    private suspend fun listCalendarEvents(days: Int): DeviceActionResult {
        val safeDays = days.coerceIn(1, 30)
        val from = Instant.now().toString()
        val to = Instant.now().plus(safeDays.toLong(), ChronoUnit.DAYS).toString()
        val res = calendarClient.listItems(from, to)
        return res.fold(
            onSuccess = { items ->
                if (items.isEmpty()) {
                    DeviceActionResult(true, "No Wannlabs Calendar events in the next $safeDays days.", "No calendar events in the next $safeDays days.")
                } else {
                    val summary = items.take(10).joinToString("\n") { ev ->
                        "- ${ev.title} (${ev.startIso.take(16).replace('T', ' ')})" +
                            (ev.location?.let { " @ $it" } ?: "")
                    }
                    DeviceActionResult(true, "Read ${items.size} calendar event(s).", summary)
                }
            },
            onFailure = { e -> DeviceActionResult(false, "Calendar lookup failed: ${e.message}") }
        )
    }

    private suspend fun createCalendarEvent(args: Map<String, String>): DeviceActionResult {
        val title = args["title"].orEmpty().ifBlank { return DeviceActionResult(false, "Event needs a title.") }
        val start = args["start"].orEmpty().ifBlank { Instant.now().plus(1, ChronoUnit.HOURS).toString() }
        val end = args["end"]?.ifBlank { null }
        val location = args["location"]?.ifBlank { null }
        val notes = args["notes"]?.ifBlank { null }
        val addMeet = args["addMeet"]?.lowercase() == "true"
        val res = calendarClient.createEvent(title, start, end, location, notes, addMeet)
        return res.fold(
            onSuccess = { ev ->
                val meetSuffix = ev.meetUrl?.let { " · Meet: $it" } ?: ""
                DeviceActionResult(true, "Added \"${ev.title}\" to Wannlabs Calendar$meetSuffix.")
            },
            onFailure = { e -> DeviceActionResult(false, "Couldn't save event: ${e.message}") }
        )
    }

    private fun resolvePhoneNumber(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.isBlank()) return null
        val digitCount = trimmed.count { it.isDigit() }
        if (digitCount >= 7 && trimmed.all { it.isDigit() || it in "+-() ." }) {
            return trimmed
        }
        if (!hasPermission(Manifest.permission.READ_CONTACTS)) return null

        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
        val selectionArgs = arrayOf("%$trimmed%")
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                return cursor.getString(1)
            }
        }
        return null
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    companion object {
        fun normalizeUrl(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) return null
            val candidate = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                trimmed
            } else {
                "https://$trimmed"
            }
            return if (candidate.startsWith("https://") || candidate.startsWith("http://")) candidate else null
        }
    }
}
