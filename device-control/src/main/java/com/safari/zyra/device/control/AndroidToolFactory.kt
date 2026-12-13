package com.safari.zyra.device.control

import android.Manifest
import android.provider.AlarmClock
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Settings
import com.safari.zyra.core.data.SettingsRepository
import kotlinx.coroutines.flow.first
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import org.json.JSONArray
import org.json.JSONObject

@Singleton
class AndroidToolFactory @Inject constructor(@ApplicationContext private val context: Context, private val settings: SettingsRepository) {
    private val stringSchema = { key: String, description: String ->
        JSONObject().put("type", "OBJECT")
            .put("properties", JSONObject().put(key, JSONObject().put("type", "STRING").put("description", description)))
            .put("required", JSONArray().put(key))
    }
    private fun tool(
        name: String, description: String, schema: JSONObject, risk: ToolRisk,
        permissions: Set<String> = emptySet(), block: suspend (JSONObject) -> ToolResult
    ) = FunctionalZyraTool(name, description, schema, risk, permissions, action = block)

    fun create(): Set<ZyraTool> = setOf(
        tool("open_url", "Open a web URL in the user's browser.", stringSchema("url", "An http or https URL."), ToolRisk.LOW) { args ->
            val raw = ToolArgumentValidator.requiredString(args, "url")
            val uri = Uri.parse(raw)
            require(uri.scheme in setOf("http", "https") && !uri.host.isNullOrBlank()) { "Only valid http or https URLs are allowed." }
            launch(Intent(Intent.ACTION_VIEW, uri)); ToolResult.Success("Opened the URL in the browser.")
        },
        tool("web_search", "Open a web search page for a query.", stringSchema("query", "Search terms."), ToolRisk.LOW) { args ->
            val query = ToolArgumentValidator.requiredString(args, "query", 300)
            launch(Intent(Intent.ACTION_WEB_SEARCH).putExtra("query", query))
            ToolResult.Success("Opened a web search for: $query")
        },
        tool("open_app", "Open an installed app by exact package name or launcher label.", JSONObject()
            .put("type", "OBJECT").put("properties", JSONObject()
                .put("package", JSONObject().put("type", "STRING"))
                .put("label", JSONObject().put("type", "STRING"))), ToolRisk.LOW) { args ->
            val packageName = args.optString("package").takeIf { it.isNotBlank() }
            val label = args.optString("label").trim()
            val launchables = context.packageManager.queryIntentActivities(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.MATCH_ALL
            )
            val target = packageName ?: launchables.firstOrNull {
                it.loadLabel(context.packageManager).toString().equals(label, true)
            }?.activityInfo?.packageName ?: if (label.length >= 2) {
                launchables
                    .map { it to it.loadLabel(context.packageManager).toString() }
                    .filter { (_, appLabel) -> appLabel.contains(label, ignoreCase = true) }
                    .minByOrNull { (_, appLabel) -> appLabel.length }
                    ?.first?.activityInfo?.packageName
            } else {
                null
            } ?: return@tool ToolResult.Failed("I couldn't find an installed app matching \"$label\".")
            val intent = context.packageManager.getLaunchIntentForPackage(target)
                ?: return@tool ToolResult.Failed("That app has no launchable activity.")
            launch(intent); ToolResult.Success("Opened the app.")
        },
        tool("list_installed_apps", "List installed launchable apps on the phone so Zyra can open the right one.", JSONObject()
            .put("type", "OBJECT").put("properties", JSONObject()
                .put("filter", JSONObject().put("type", "STRING").put("description", "Optional text filter"))), ToolRisk.LOW) { args ->
            val filter = args.optString("filter").trim()
            val apps = context.packageManager.queryIntentActivities(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.MATCH_ALL
            ).map { resolve ->
                resolve.loadLabel(context.packageManager).toString() to resolve.activityInfo.packageName
            }.distinctBy { it.second }
                .filter { (name, pkg) -> filter.isBlank() || name.contains(filter, true) || pkg.contains(filter, true) }
                .sortedBy { it.first.lowercase() }
                .take(80)
            if (apps.isEmpty()) ToolResult.Failed("No matching installed apps were found.")
            else ToolResult.Success(apps.joinToString("\n") { "${it.first} (${it.second})" })
        },
        tool("call", "Open the phone dialer with a number. The user places the call.", stringSchema("number", "Phone number to dial."), ToolRisk.HIGH) { args ->
            val number = ToolArgumentValidator.requiredString(args, "number", 40)
            require(number.matches(Regex("[+0-9*#(). -]{3,40}"))) { "Phone number contains unsupported characters." }
            launch(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)))
            ToolResult.Success("Opened the dialer with this number; tap Call to continue.")
        },
        tool("call_direct", "Place a direct phone call immediately after explicit user opt-in, permission, and exact confirmation.", stringSchema("number", "Phone number to call directly."), ToolRisk.HIGH, setOf(Manifest.permission.CALL_PHONE)) { args ->
            val current = settings.settings.first()
            if (!current.toolsEnabled || !current.directCallsEnabled) {
                return@tool ToolResult.Denied("Direct calling is disabled in Settings.")
            }
            if (context.checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
                return@tool ToolResult.Denied("CALL_PHONE permission is required for direct calls.")
            }
            val number = ToolArgumentValidator.requiredString(args, "number", 40)
            require(number.matches(Regex("[+0-9*#(). -]{3,40}"))) { "Phone number contains unsupported characters." }
            launch(Intent(Intent.ACTION_CALL, Uri.fromParts("tel", number, null)))
            ToolResult.Success("Started a direct phone call to $number.")
        },
        tool("message", "Prefill an SMS message; the user must press Send.", JSONObject()
            .put("type", "OBJECT").put("properties", JSONObject()
                .put("number", JSONObject().put("type", "STRING"))
                .put("message", JSONObject().put("type", "STRING"))
                .put("channel", JSONObject().put("type", "STRING").put("enum", JSONArray().put("sms").put("whatsapp"))))
            .put("required", JSONArray().put("number").put("message")), ToolRisk.HIGH) { args ->
            val number = ToolArgumentValidator.requiredString(args, "number", 40)
            val body = ToolArgumentValidator.requiredString(args, "message", 2000)
            if (args.optString("channel").equals("whatsapp", true)) {
                val digits = number.filter { it.isDigit() }
                require(digits.length >= 7) { "Enter a full international phone number for WhatsApp." }
                val whatsappPackage = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull { packageName ->
                    runCatching { context.packageManager.getPackageInfo(packageName, 0) }.isSuccess
                } ?: return@tool ToolResult.Failed("WhatsApp or WhatsApp Business is not installed.")
                launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + digits + "?text=" + Uri.encode(body)))
                    .setPackage(whatsappPackage))
                ToolResult.Success("Opened WhatsApp with a prefilled message; review it and tap Send.")
            } else {
                launch(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number))).putExtra("sms_body", body))
                ToolResult.Success("Opened the SMS composer with the recipient and message; review it and tap Send.")
            }
        },
        tool("set_alarm", "Open the system alarm app to create an alarm.", JSONObject()
            .put("type", "OBJECT").put("properties", JSONObject()
                .put("hour", JSONObject().put("type", "INTEGER"))
                .put("minute", JSONObject().put("type", "INTEGER"))
                .put("message", JSONObject().put("type", "STRING")))
            .put("required", JSONArray().put("hour").put("minute")), ToolRisk.MEDIUM) { args ->
            val hour = args.getInt("hour"); val minute = args.getInt("minute")
            require(hour in 0..23 && minute in 0..59) { "Alarm time is invalid." }
            launch(Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, hour)
                .putExtra(AlarmClock.EXTRA_MINUTES, minute).putExtra(AlarmClock.EXTRA_MESSAGE, args.optString("message")))
            ToolResult.Success("Opened the system alarm form. Review and save the alarm there.")
        },
        tool("set_timer", "Open the system clock to create a timer.", JSONObject()
            .put("type", "OBJECT").put("properties", JSONObject()
                .put("seconds", JSONObject().put("type", "INTEGER"))
                .put("message", JSONObject().put("type", "STRING")))
            .put("required", JSONArray().put("seconds")), ToolRisk.MEDIUM) { args ->
            val seconds = args.getInt("seconds"); require(seconds in 1..86400) { "Timer must be between 1 second and 24 hours." }
            launch(Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, seconds)
                .putExtra(AlarmClock.EXTRA_MESSAGE, args.optString("message")).putExtra(AlarmClock.EXTRA_SKIP_UI, false))
            ToolResult.Success("Opened the system timer form. Review and start the timer there.")
        },
        tool("calendar_event", "Open the calendar event editor prefilled with an event.", JSONObject()
            .put("type", "OBJECT").put("properties", JSONObject()
                .put("title", JSONObject().put("type", "STRING"))
                .put("beginMillis", JSONObject().put("type", "INTEGER"))
                .put("endMillis", JSONObject().put("type", "INTEGER"))
                .put("description", JSONObject().put("type", "STRING")))
            .put("required", JSONArray().put("title").put("beginMillis").put("endMillis")), ToolRisk.MEDIUM) { args ->
            val title = ToolArgumentValidator.requiredString(args, "title", 160)
            val begin = args.getLong("beginMillis"); val end = args.getLong("endMillis")
            require(begin > System.currentTimeMillis() && end > begin) { "Event times must be in the future and end after start." }
            launch(Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                .putExtra(CalendarContract.Events.TITLE, title)
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
                .putExtra(CalendarContract.Events.DESCRIPTION, args.optString("description")))
            ToolResult.Success("Opened the calendar event editor. Review and save the event there.")
        },
        tool("flashlight", "Turn the camera torch on or off.", JSONObject()
            .put("type", "OBJECT").put("properties", JSONObject().put("enabled", JSONObject().put("type", "BOOLEAN")))
            .put("required", JSONArray().put("enabled")), ToolRisk.MEDIUM, setOf(Manifest.permission.CAMERA)) { args ->
            val camera = context.getSystemService(CameraManager::class.java)
            val id = camera.cameraIdList.firstOrNull { camera.getCameraCharacteristics(it).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
                ?: return@tool ToolResult.Failed("No camera flash is available.")
            camera.setTorchMode(id, args.getBoolean("enabled"))
            ToolResult.Success(if (args.getBoolean("enabled")) "Turned the flashlight on." else "Turned the flashlight off.")
        },
        tool("volume", "Set media volume to a percentage from 0 to 100.", JSONObject()
            .put("type", "OBJECT").put("properties", JSONObject().put("percent", JSONObject().put("type", "INTEGER")))
            .put("required", JSONArray().put("percent")), ToolRisk.MEDIUM) { args ->
            val percent = args.getInt("percent"); require(percent in 0..100) { "Volume percentage must be from 0 to 100." }
            val audio = context.getSystemService(AudioManager::class.java)
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, (max * percent / 100.0).toInt(), 0)
            ToolResult.Success("Set media volume to approximately $percent percent.")
        },
        tool("media_control", "Send a play, pause, play-pause, next or previous event to the active media app.", JSONObject()
            .put("type", "OBJECT").put("properties", JSONObject().put("action", JSONObject().put("type", "STRING")
                .put("enum", JSONArray().put("play").put("pause").put("play_pause").put("next").put("previous"))))
            .put("required", JSONArray().put("action")), ToolRisk.MEDIUM) { args ->
            val action = ToolArgumentValidator.requiredString(args, "action", 20).lowercase()
            val keyCode = when (action) {
                "play" -> android.view.KeyEvent.KEYCODE_MEDIA_PLAY
                "pause" -> android.view.KeyEvent.KEYCODE_MEDIA_PAUSE
                "play_pause" -> android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                "next" -> android.view.KeyEvent.KEYCODE_MEDIA_NEXT
                "previous" -> android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS
                else -> error("Unsupported media action.")
            }
            val audio = context.getSystemService(AudioManager::class.java)
            audio.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, keyCode))
            audio.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, keyCode))
            ToolResult.Success("Sent the $action media control event. The active media app determines the result.")
        },
        tool("navigation", "Open a map route to a destination.", stringSchema("destination", "Place name or address."), ToolRisk.LOW) { args ->
            val destination = ToolArgumentValidator.requiredString(args, "destination", 300)
            launch(Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${Uri.encode(destination)}")))
            ToolResult.Success("Opened navigation for $destination.")
        },
        tool("device_info", "Read battery and connectivity status.", JSONObject().put("type", "OBJECT").put("properties", JSONObject()), ToolRisk.LOW) {
            val battery = context.getSystemService(BatteryManager::class.java)
            val percent = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            val cm = context.getSystemService(ConnectivityManager::class.java)
            val capabilities = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
            val connected = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            val localTime = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm z", java.util.Locale.getDefault()).format(java.util.Date())
            ToolResult.Success("Local time: " + localTime + ". Battery: " + (if (percent >= 0) "$percent%" else "unavailable") +
                ". Internet connectivity: " + (if (connected) "connected" else "not connected") + ".")
        },
        tool("wifi_settings", "Open Android Wi-Fi settings. Android controls the Wi-Fi switch.", JSONObject().put("type", "OBJECT").put("properties", JSONObject()), ToolRisk.LOW) {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Intent(Settings.Panel.ACTION_WIFI)
                else Intent(Settings.ACTION_WIFI_SETTINGS)
            launch(intent); ToolResult.Success("Opened Android Wi-Fi settings. Turn Wi-Fi on or off there.")
        },
        tool("bluetooth_settings", "Open Android Bluetooth settings. Android controls the Bluetooth switch.", JSONObject().put("type", "OBJECT").put("properties", JSONObject()), ToolRisk.LOW) {
            launch(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); ToolResult.Success("Opened Android Bluetooth settings. Change Bluetooth there.")
        },
        tool("current_location", "Read the most recent device location only when the user asks.", JSONObject()
            .put("type", "OBJECT").put("properties", JSONObject()), ToolRisk.MEDIUM, setOf(Manifest.permission.ACCESS_COARSE_LOCATION)) {
            if (context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED &&
                context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                return@tool ToolResult.Denied("Location permission is required to read your recent location.")
            }
            val manager = context.getSystemService(android.location.LocationManager::class.java)
            val location = manager.getProviders(true).asSequence()
                .mapNotNull { provider -> runCatching { manager.getLastKnownLocation(provider) }.getOrNull() }
                .maxByOrNull { it.time }
                ?: return@tool ToolResult.Failed("No recent location is available. Enable device location and try again.")
            ToolResult.Success("Most recent location: latitude ${location.latitude}, longitude ${location.longitude}. Accuracy: ${location.accuracy.toInt()} metres. This may be cached, not live GPS.")
        },
        tool("clipboard_read", "Read clipboard text only when the user explicitly asks.", JSONObject()
            .put("type", "OBJECT").put("properties", JSONObject()), ToolRisk.HIGH) {
            val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
            if (!clipboard.hasPrimaryClip()) return@tool ToolResult.Failed("The clipboard is empty.")
            val value = clipboard.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
            if (value.isBlank()) ToolResult.Failed("The clipboard has no readable text.")
            else ToolResult.Success(value.take(1_000))
        },
        tool("notification_summary", "Summarize recent notification text after the user enables notification access.", JSONObject()
            .put("type", "OBJECT").put("properties", JSONObject()), ToolRisk.MEDIUM) {
            val enabled = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty()
                .contains(context.packageName)
            if (!enabled) {
                launch(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                return@tool ToolResult.NeedsUserAction("Opened Android Notification access settings. Enable Zyra there, then ask for a notification summary again.")
            }
            val items = ZyraNotificationListener.items.value
            if (items.isEmpty()) ToolResult.Success("No recent notification text is available.")
            else ToolResult.Success(items.take(15).joinToString("\n") {
                val time = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(it.postedAt))
                time + " · " + it.packageName + " · " + it.title + ": " + it.text
            }.take(4_000))
        },
        tool("brightness", "Set screen brightness from 0 to 100 percent.", JSONObject()
            .put("type", "OBJECT").put("properties", JSONObject().put("percent", JSONObject().put("type", "INTEGER")))
            .put("required", JSONArray().put("percent")), ToolRisk.MEDIUM) { args ->
            if (!Settings.System.canWrite(context)) {
                launch(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}")))
                return@tool ToolResult.NeedsUserAction("Android opened the Modify system settings permission page. Grant permission, then retry brightness.")
            }
            val percent = args.getInt("percent"); require(percent in 0..100) { "Brightness must be from 0 to 100 percent." }
            val changed = Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, (percent * 255 / 100).coerceIn(0, 255))
            if (changed) ToolResult.Success("Set screen brightness to approximately $percent percent.")
            else ToolResult.Failed("Android did not accept the brightness change.")
        },
        tool("get_contacts", "Look up a contact phone number by name when the user asks to call or message someone.", stringSchema("name", "Contact name to search."), ToolRisk.MEDIUM, setOf(Manifest.permission.READ_CONTACTS)) { args ->
            if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                return@tool ToolResult.Denied("Contacts permission is required to search contacts.")
            }
            val query = ToolArgumentValidator.requiredString(args, "name", 80)
            val results = mutableListOf<String>()
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            )
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%$query%"),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { cursor ->
                val nameCol = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numCol = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext() && results.size < 10) {
                    val name = cursor.getString(nameCol).orEmpty().trim()
                    val num = cursor.getString(numCol).orEmpty().trim()
                    if (name.isNotBlank() && num.isNotBlank()) results += "$name: $num"
                }
            }
            if (results.isEmpty()) ToolResult.Failed("No contact matching \"$query\" was found.")
            else ToolResult.Success(results.distinct().joinToString("\n"))
        },
        tool("read_calendar", "Read upcoming calendar events for the next 1 to 14 days.", JSONObject()
            .put("type", "OBJECT").put("properties", JSONObject()
                .put("days", JSONObject().put("type", "INTEGER").put("description", "Days ahead to read (1-14, default 1)"))), ToolRisk.MEDIUM, setOf(Manifest.permission.READ_CALENDAR)) { args ->
            if (context.checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
                return@tool ToolResult.Denied("Calendar permission is required to read calendar events.")
            }
            val days = args.optInt("days", 1).coerceIn(1, 14)
            val start = System.currentTimeMillis()
            val end = start + days * 86_400_000L
            val events = mutableListOf<String>()
            val projection = arrayOf(
                CalendarContract.Instances.TITLE,
                CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.ALL_DAY
            )
            val formatter = java.text.SimpleDateFormat("EEE MMM d, HH:mm", java.util.Locale.getDefault())
            CalendarContract.Instances.query(context.contentResolver, projection, start, end)?.use { cursor ->
                val titleCol = cursor.getColumnIndexOrThrow(CalendarContract.Instances.TITLE)
                val beginCol = cursor.getColumnIndexOrThrow(CalendarContract.Instances.BEGIN)
                val allDayCol = cursor.getColumnIndexOrThrow(CalendarContract.Instances.ALL_DAY)
                while (cursor.moveToNext() && events.size < 20) {
                    val title = cursor.getString(titleCol).orEmpty().ifBlank { "Untitled event" }
                    val begin = cursor.getLong(beginCol)
                    val allDay = cursor.getInt(allDayCol) == 1
                    val timeLabel = if (allDay) "All day" else formatter.format(java.util.Date(begin))
                    events += "$timeLabel — $title"
                }
            }
            if (events.isEmpty()) ToolResult.Success("No calendar events scheduled in the next $days day(s).")
            else ToolResult.Success(events.joinToString("\n"))
        },
        tool("daily_briefing", "Read a quick morning/daily briefing with local time, battery, connectivity, and optional calendar/notifications.", JSONObject()
            .put("type", "OBJECT").put("properties", JSONObject()), ToolRisk.LOW) {
            val battery = context.getSystemService(BatteryManager::class.java)
            val percent = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            val cm = context.getSystemService(ConnectivityManager::class.java)
            val connected = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
                ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            val localTime = java.text.SimpleDateFormat("EEEE, MMM d · HH:mm", java.util.Locale.getDefault()).format(java.util.Date())
            val parts = mutableListOf(
                "Time: $localTime",
                "Battery: " + (if (percent >= 0) "$percent%" else "unavailable"),
                "Network: " + (if (connected) "Connected" else "Offline")
            )
            if (context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED) {
                val now = System.currentTimeMillis()
                val end = now + 86_400_000L
                val count = runCatching {
                    CalendarContract.Instances.query(
                        context.contentResolver,
                        arrayOf(CalendarContract.Instances.TITLE),
                        now,
                        end
                    )?.use { it.count } ?: 0
                }.getOrDefault(0)
                parts += "Calendar (next 24h): $count event(s)"
            }
            val current = settings.settings.first()
            if (current.toolsEnabled && current.toolToggles["notification_summary"] == true) {
                parts += "Recent notifications buffered: ${ZyraNotificationListener.items.value.size}"
            }
            ToolResult.Success(parts.joinToString("\n"))
        }
    )

    private fun launch(intent: Intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        check(intent.resolveActivity(context.packageManager) != null) { "No compatible app is installed for this action." }
        context.startActivity(intent)
    }
}
