package com.runner.app.tools

import android.Manifest
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.runner.app.util.tr
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Нативные системные инструменты Android, работающие напрямую через системные
 * Intent / ContentProvider / системные менеджеры (и Shizuku при необходимости) —
 * быстрее и надёжнее, чем кликать по «Часам», «Календарю» или «Настройкам» в Live-режиме.
 */
object SystemTools {

    const val MAX_TIMER_SECONDS = 86_400 // 24 часа

    /** Валидация параметров будильника (pure-Kotlin для JVM-тестов). */
    data class ParsedAlarm(
        val hour: Int,
        val minute: Int,
        val label: String,
        val days: ArrayList<Int>,
        val skipUi: Boolean
    )

    /** Валидация параметров таймера. */
    data class ParsedTimer(
        val seconds: Int,
        val label: String,
        val skipUi: Boolean
    )

    /** Разбор настройки устройства из allowlist. */
    data class ParsedDeviceSetting(
        val key: String,
        val rawValue: String,
        val percentValue: Int? = null,
        val modeValue: String? = null
    )

    private val ALLOWED_MEDIA_ACTIONS = setOf(
        "play", "pause", "toggle", "next", "previous", "stop",
        "volume_up", "volume_down", "mute", "unmute"
    )

    /**
     * Переводит день недели (число 1..7 или рус./англ. название) в константу [Calendar].
     * Поддерживает ISO-нумерацию (1 = пн .. 7 = вс), а также короткие/полные названия.
     */
    fun parseWeekday(raw: String): Int? = when (raw.trim().lowercase(Locale.ROOT)) {
        "1", "mon", "monday", "пн", "пон", "понедельник" -> Calendar.MONDAY
        "2", "tue", "tues", "tuesday", "вт", "вторник" -> Calendar.TUESDAY
        "3", "wed", "wednesday", "ср", "среда" -> Calendar.WEDNESDAY
        "4", "thu", "thur", "thurs", "thursday", "чт", "четверг" -> Calendar.THURSDAY
        "5", "fri", "friday", "пт", "пятница" -> Calendar.FRIDAY
        "6", "sat", "saturday", "сб", "суббота" -> Calendar.SATURDAY
        "7", "0", "sun", "sunday", "вс", "воскресенье" -> Calendar.SUNDAY
        else -> null
    }

    fun parseAlarmArgs(
        hour: Int?,
        minute: Int?,
        label: String,
        rawDays: List<String>,
        skipUi: Boolean
    ): Result<ParsedAlarm> {
        if (hour == null || hour !in 0..23) {
            return Result.failure(
                IllegalArgumentException(tr("Укажите час от 0 до 23.", "Specify hour between 0 and 23."))
            )
        }
        val safeMinute = minute ?: 0
        if (safeMinute !in 0..59) {
            return Result.failure(
                IllegalArgumentException(tr("Укажите минуты от 0 до 59.", "Specify minutes between 0 and 59."))
            )
        }
        val days = ArrayList<Int>()
        for (raw in rawDays) {
            val parsed = parseWeekday(raw)
                ?: return Result.failure(
                    IllegalArgumentException(tr("Неизвестный день недели: '$raw'.", "Unknown weekday: '$raw'."))
                )
            if (parsed !in days) days.add(parsed)
        }
        return Result.success(
            ParsedAlarm(
                hour = hour,
                minute = safeMinute,
                label = label.trim().take(120),
                days = days,
                skipUi = skipUi
            )
        )
    }

    fun resolveTimerSeconds(seconds: Int?, minutes: Double?): Result<Int> {
        val total = when {
            seconds != null && seconds > 0 -> seconds
            minutes != null && minutes > 0.0 -> (minutes * 60.0).toInt()
            else -> 0
        }
        if (total <= 0) {
            return Result.failure(
                IllegalArgumentException(
                    tr(
                        "Укажите длительность таймера в секундах (seconds) или минутах (minutes) > 0.",
                        "Specify timer duration in seconds or minutes > 0."
                    )
                )
            )
        }
        if (total > MAX_TIMER_SECONDS) {
            return Result.failure(
                IllegalArgumentException(
                    tr(
                        "Максимальная длительность таймера — 24 часа ($MAX_TIMER_SECONDS с).",
                        "Maximum timer duration is 24 hours ($MAX_TIMER_SECONDS s)."
                    )
                )
            )
        }
        return Result.success(total)
    }

    fun normalizeMediaAction(raw: String): String? {
        val normalized = raw.trim().lowercase(Locale.ROOT)
            .replace('-', '_')
            .replace(' ', '_')
        val mapped = when (normalized) {
            "play_pause", "playpause" -> "toggle"
            "prev", "back" -> "previous"
            "vol_up", "louder" -> "volume_up"
            "vol_down", "quieter" -> "volume_down"
            else -> normalized
        }
        return mapped.takeIf { it in ALLOWED_MEDIA_ACTIONS }
    }

    /**
     * Разбирает локальную или ISO-8601 дату/время в epoch millis.
     * Поддерживает:
     * - `YYYY-MM-DD HH:MM`, `YYYY-MM-DD HH:MM:SS`
     * - `YYYY-MM-DDTHH:MM`, `YYYY-MM-DDTHH:MM:SS` (с Z или ±HH:MM, либо без — в локальной таймзоне)
     * - `YYYY-MM-DD` (00:00 локального дня, удобно для all_day)
     */
    fun parseDateTimeMillis(
        raw: String,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        trimmed.toLongOrNull()?.let { epoch ->
            // Разрешаем epoch millis или epoch seconds.
            return if (epoch > 100_000_000_000L) epoch else epoch * 1000L
        }

        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ssXXX" to false,
            "yyyy-MM-dd'T'HH:mmXXX" to false,
            "yyyy-MM-dd'T'HH:mm:ss'Z'" to true,
            "yyyy-MM-dd'T'HH:mm'Z'" to true,
            "yyyy-MM-dd'T'HH:mm:ss" to false,
            "yyyy-MM-dd'T'HH:mm" to false,
            "yyyy-MM-dd HH:mm:ss" to false,
            "yyyy-MM-dd HH:mm" to false,
            "yyyy-MM-dd" to false
        )
        for ((pattern, isUtc) in patterns) {
            try {
                val fmt = SimpleDateFormat(pattern, Locale.US).apply {
                    isLenient = false
                    this.timeZone = if (isUtc) TimeZone.getTimeZone("UTC") else timeZone
                }
                val parsed = fmt.parse(trimmed)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
                // Пробуем следующий шаблон.
            }
        }
        return null
    }

    /**
     * Проверяет и нормализует пару `(setting, value)` для [setDeviceSetting].
     */
    fun parseDeviceSettingRequest(setting: String, value: String): Result<ParsedDeviceSetting> {
        val key = setting.trim().lowercase(Locale.ROOT).replace('-', '_').replace(' ', '_')
        val cleanVal = value.trim().lowercase(Locale.ROOT)
        if (key.isEmpty() || cleanVal.isEmpty()) {
            return Result.failure(
                IllegalArgumentException(
                    tr("Укажите параметр (setting) и значение (value).", "Specify both setting and value.")
                )
            )
        }
        return when (key) {
            "volume_media", "volume_ring", "volume_alarm", "volume_notification" -> {
                val pct = cleanVal.removeSuffix("%").toIntOrNull()
                if (pct == null || pct !in 0..100) {
                    Result.failure(
                        IllegalArgumentException(
                            tr("Громкость должна быть числом от 0 до 100.", "Volume must be a number from 0 to 100.")
                        )
                    )
                } else {
                    Result.success(ParsedDeviceSetting(key = key, rawValue = "$pct%", percentValue = pct))
                }
            }
            "ringer_mode" -> {
                val mode = when (cleanVal) {
                    "normal", "sound", "обычный", "звук" -> "normal"
                    "vibrate", "вибрация", "вибро" -> "vibrate"
                    "silent", "mute", "без_звука", "тихий" -> "silent"
                    else -> null
                }
                if (mode == null) {
                    Result.failure(
                        IllegalArgumentException(
                            tr(
                                "Допустимые режимы звонка: normal, vibrate, silent.",
                                "Allowed ringer modes: normal, vibrate, silent."
                            )
                        )
                    )
                } else {
                    Result.success(ParsedDeviceSetting(key = key, rawValue = mode, modeValue = mode))
                }
            }
            "brightness" -> {
                if (cleanVal == "auto" || cleanVal == "авто") {
                    Result.success(ParsedDeviceSetting(key = key, rawValue = "auto", modeValue = "auto"))
                } else {
                    val pct = cleanVal.removeSuffix("%").toIntOrNull()
                    if (pct == null || pct !in 0..100) {
                        Result.failure(
                            IllegalArgumentException(
                                tr(
                                    "Яркость должна быть от 0 до 100 или 'auto'.",
                                    "Brightness must be 0..100 or 'auto'."
                                )
                            )
                        )
                    } else {
                        Result.success(ParsedDeviceSetting(key = key, rawValue = "$pct%", percentValue = pct))
                    }
                }
            }
            "dnd", "do_not_disturb" -> {
                val mode = when (cleanVal) {
                    "off", "all", "выкл", "false", "0" -> "off"
                    "on", "priority", "вкл", "приоритет", "true", "1" -> "priority"
                    "alarms", "будильники" -> "alarms"
                    "silent", "none", "полная_тишина" -> "silent"
                    else -> null
                }
                if (mode == null) {
                    Result.failure(
                        IllegalArgumentException(
                            tr(
                                "Допустимые значения dnd: off, priority, alarms, silent.",
                                "Allowed dnd values: off, priority, alarms, silent."
                            )
                        )
                    )
                } else {
                    Result.success(ParsedDeviceSetting(key = "dnd", rawValue = mode, modeValue = mode))
                }
            }
            else -> Result.failure(
                IllegalArgumentException(
                    tr(
                        "Неподдерживаемый параметр '$setting'. Доступны: volume_media, volume_ring, volume_alarm, volume_notification, ringer_mode, brightness, dnd.",
                        "Unsupported setting '$setting'. Supported: volume_media, volume_ring, volume_alarm, volume_notification, ringer_mode, brightness, dnd."
                    )
                )
            )
        }
    }

    // --- Исполнители на Android ---

    fun setAlarm(args: JSONObject, context: Context?): String {
        if (context == null) return tr("Ошибка: контекст Android недоступен.", "Error: Android context unavailable.")
        val hour = if (args.has("hour") && !args.isNull("hour")) args.optInt("hour", -1).takeIf { it >= 0 } else null
        val minute = if (args.has("minute") && !args.isNull("minute")) args.optInt("minute", 0) else 0
        val label = args.optString("label", "")
        val skipUi = args.optBoolean("skip_ui", true)
        val rawDays = mutableListOf<String>()
        val daysArr = args.optJSONArray("days")
        if (daysArr != null) {
            for (i in 0 until daysArr.length()) {
                val item = daysArr.opt(i)?.toString()?.trim().orEmpty()
                if (item.isNotEmpty()) rawDays += item
            }
        }
        val parsed = parseAlarmArgs(hour, minute, label, rawDays, skipUi).getOrElse {
            return tr("Ошибка: ${it.message}", "Error: ${it.message}")
        }

        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, parsed.hour)
            putExtra(AlarmClock.EXTRA_MINUTES, parsed.minute)
            if (parsed.label.isNotBlank()) putExtra(AlarmClock.EXTRA_MESSAGE, parsed.label)
            if (parsed.days.isNotEmpty()) putExtra(AlarmClock.EXTRA_DAYS, parsed.days)
            putExtra(AlarmClock.EXTRA_SKIP_UI, parsed.skipUi)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return try {
            context.startActivity(intent)
            val hhmm = String.format(Locale.US, "%02d:%02d", parsed.hour, parsed.minute)
            val suffix = if (parsed.label.isNotBlank()) " («${parsed.label}»)" else ""
            tr("Будильник установлен на $hhmm$suffix.", "Alarm set for $hhmm$suffix.")
        } catch (_: ActivityNotFoundException) {
            tr("Ошибка: на устройстве не найдено приложение «Часы» для установки будильника.", "Error: no Clock app found on device.")
        } catch (e: Exception) {
            tr("Не удалось установить будильник: ${e.message}", "Failed to set alarm: ${e.message}")
        }
    }

    fun setTimer(args: JSONObject, context: Context?): String {
        if (context == null) return tr("Ошибка: контекст Android недоступен.", "Error: Android context unavailable.")
        val secondsArg = if (args.has("seconds") && !args.isNull("seconds")) args.optInt("seconds", -1).takeIf { it > 0 } else null
        val minutesArg = if (args.has("minutes") && !args.isNull("minutes")) args.optDouble("minutes", -1.0).takeIf { !it.isNaN() && it > 0.0 } else null
        val totalSeconds = resolveTimerSeconds(secondsArg, minutesArg).getOrElse {
            return tr("Ошибка: ${it.message}", "Error: ${it.message}")
        }
        val label = args.optString("label", "").trim().take(120)
        val skipUi = args.optBoolean("skip_ui", true)

        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, totalSeconds)
            if (label.isNotBlank()) putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, skipUi)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return try {
            context.startActivity(intent)
            val formatted = formatDuration(totalSeconds)
            val suffix = if (label.isNotBlank()) " («$label»)" else ""
            tr("Таймер запущен на $formatted$suffix.", "Timer started for $formatted$suffix.")
        } catch (_: ActivityNotFoundException) {
            tr("Ошибка: на устройстве не найдено приложение «Часы» для таймера.", "Error: no Clock app found for timer.")
        } catch (e: Exception) {
            tr("Не удалось запустить таймер: ${e.message}", "Failed to start timer: ${e.message}")
        }
    }

    fun calendarListEvents(args: JSONObject, context: Context?): String {
        if (context == null) return tr("Ошибка: контекст Android недоступен.", "Error: Android context unavailable.")
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            return tr(
                "Missing permission: нет доступа к календарю (READ_CALENDAR). Выдайте разрешение «Календарь» для Runner в системных настройках приложения.",
                "Missing permission: Calendar access (READ_CALENDAR) is not granted. Enable Calendar permission for Runner in Android app settings."
            )
        }

        val daysAhead = args.optInt("days_ahead", 7).coerceIn(1, 90)
        val query = args.optString("query", "").trim()
        val limit = args.optInt("limit", 20).coerceIn(1, 50)

        val now = System.currentTimeMillis()
        val end = now + daysAhead.toLong() * 86_400_000L

        val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(builder, now)
        ContentUris.appendId(builder, end)

        val projection = arrayOf(
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.DESCRIPTION
        )

        val dateTimeFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        val dateOnlyFmt = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        val items = mutableListOf<String>()

        return try {
            context.contentResolver.query(
                builder.build(),
                projection,
                null,
                null,
                "${CalendarContract.Instances.BEGIN} ASC"
            )?.use { cursor ->
                while (cursor.moveToNext() && items.size < limit) {
                    val title = cursor.getString(0).orEmpty().trim().ifBlank { tr("(без названия)", "(untitled)") }
                    val beginMs = cursor.getLong(1)
                    val endMs = cursor.getLong(2)
                    val allDay = cursor.getInt(3) == 1
                    val location = cursor.getString(4).orEmpty().trim()
                    val desc = cursor.getString(5).orEmpty().trim()

                    if (query.isNotEmpty() &&
                        !title.contains(query, ignoreCase = true) &&
                        !location.contains(query, ignoreCase = true) &&
                        !desc.contains(query, ignoreCase = true)
                    ) {
                        continue
                    }

                    val whenStr = if (allDay) {
                        "${dateOnlyFmt.format(Date(beginMs))} (${tr("весь день", "all day")})"
                    } else {
                        "${dateTimeFmt.format(Date(beginMs))} – ${dateTimeFmt.format(Date(endMs))}"
                    }
                    val line = buildString {
                        append("- ").append(whenStr).append(" · ").append(title)
                        if (location.isNotBlank()) append(" [").append(location.take(80)).append("]")
                        if (desc.isNotBlank()) append(" — ").append(desc.replace('\n', ' ').take(120))
                    }
                    items += line
                }
            }
            if (items.isEmpty()) {
                tr(
                    "Событий в календаре на ближайшие $daysAhead дн. не найдено.",
                    "No calendar events found in the next $daysAhead days."
                )
            } else {
                buildString {
                    appendLine(tr("События календаря (ближайшие $daysAhead дн., найдено ${items.size}):", "Calendar events (next $daysAhead days, found ${items.size}):"))
                    items.forEach { appendLine(it) }
                }.trimEnd()
            }
        } catch (e: SecurityException) {
            tr("Missing permission: доступ к календарю отклонён системой.", "Missing permission: calendar access denied.")
        } catch (e: Exception) {
            tr("Не удалось прочитать календарь: ${e.message}", "Failed to read calendar: ${e.message}")
        }
    }

    fun calendarCreateEvent(args: JSONObject, context: Context?): String {
        if (context == null) return tr("Ошибка: контекст Android недоступен.", "Error: Android context unavailable.")
        val title = args.optString("title", "").trim()
        if (title.isBlank()) {
            return tr("Ошибка: укажите название события (title).", "Error: specify event title.")
        }
        val startRaw = args.optString("start_time", "").trim()
        val startMs = parseDateTimeMillis(startRaw)
            ?: return tr(
                "Ошибка: не удалось разобрать start_time ('$startRaw'). Используйте формат YYYY-MM-DD HH:MM.",
                "Error: could not parse start_time ('$startRaw'). Use YYYY-MM-DD HH:MM format."
            )
        val allDay = args.optBoolean("all_day", false)
        val endRaw = args.optString("end_time", "").trim()
        val durationMin = args.optInt("duration_minutes", 60).coerceIn(5, 24 * 60)
        val endMs = if (endRaw.isNotBlank()) {
            parseDateTimeMillis(endRaw)?.takeIf { it > startMs }
                ?: return tr(
                    "Ошибка: некорректное время окончания end_time ('$endRaw').",
                    "Error: invalid end_time ('$endRaw')."
                )
        } else {
            startMs + (if (allDay) 86_400_000L else durationMin.toLong() * 60_000L)
        }

        val description = args.optString("description", "").trim().take(1000)
        val location = args.optString("location", "").trim().take(200)

        val hasRead = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
        val hasWrite = ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED

        if (hasRead && hasWrite) {
            val calendarId = findPrimaryWritableCalendarId(context)
            if (calendarId != null) {
                return try {
                    val values = ContentValues().apply {
                        put(CalendarContract.Events.CALENDAR_ID, calendarId)
                        put(CalendarContract.Events.TITLE, title)
                        put(CalendarContract.Events.DTSTART, startMs)
                        put(CalendarContract.Events.DTEND, endMs)
                        put(CalendarContract.Events.ALL_DAY, if (allDay) 1 else 0)
                        put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
                        if (description.isNotBlank()) put(CalendarContract.Events.DESCRIPTION, description)
                        if (location.isNotBlank()) put(CalendarContract.Events.EVENT_LOCATION, location)
                    }
                    val uri = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
                    val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
                    if (uri != null) {
                        tr(
                            "Событие «$title» добавлено в календарь (${fmt.format(Date(startMs))} – ${fmt.format(Date(endMs))}).",
                            "Event \"$title\" added to calendar (${fmt.format(Date(startMs))} – ${fmt.format(Date(endMs))})."
                        )
                    } else {
                        tr("Не удалось создать событие в календаре.", "Failed to insert calendar event.")
                    }
                } catch (e: Exception) {
                    tr("Не удалось создать событие: ${e.message}", "Failed to create event: ${e.message}")
                }
            }
        }

        // Без разрешения WRITE_CALENDAR открываем предзаполненный системный экран создания события.
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, title)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMs)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMs)
            putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, allDay)
            if (description.isNotBlank()) putExtra(CalendarContract.Events.DESCRIPTION, description)
            if (location.isNotBlank()) putExtra(CalendarContract.Events.EVENT_LOCATION, location)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            tr(
                "Открыл календарь с предзаполненным событием «$title» (для добавления в фоне выдайте разрешение «Календарь»).",
                "Opened Calendar with pre-filled event \"$title\" (grant Calendar permission for silent creation)."
            )
        } catch (_: ActivityNotFoundException) {
            tr("Ошибка: приложение «Календарь» не найдено на устройстве.", "Error: no Calendar app found on device.")
        } catch (e: Exception) {
            tr("Не удалось открыть календарь: ${e.message}", "Failed to open calendar: ${e.message}")
        }
    }

    private fun findPrimaryWritableCalendarId(context: Context): Long? {
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.IS_PRIMARY,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
            CalendarContract.Calendars.VISIBLE
        )
        var fallbackId: Long? = null
        return try {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                projection,
                null,
                null,
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    val isPrimary = cursor.getInt(1) == 1
                    val access = cursor.getInt(2)
                    val visible = cursor.getInt(3) == 1
                    val writable = access >= CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR
                    if (!writable) continue
                    if (isPrimary && visible) return id
                    if (fallbackId == null && visible) fallbackId = id
                    if (fallbackId == null) fallbackId = id
                }
            }
            fallbackId
        } catch (_: Exception) {
            null
        }
    }

    fun deviceStatus(context: Context?): String {
        if (context == null) return tr("Ошибка: контекст Android недоступен.", "Error: Android context unavailable.")

        val lines = mutableListOf<String>()

        // Время и часовой пояс
        val nowFmt = SimpleDateFormat("yyyy-MM-dd HH:mm (EEEE)", Locale.getDefault())
        lines += tr(
            "Время: ${nowFmt.format(Date())} · ${TimeZone.getDefault().id}",
            "Time: ${nowFmt.format(Date())} · ${TimeZone.getDefault().id}"
        )

        // Батарея
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (batteryIntent != null) {
            val level = batteryIntent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = batteryIntent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            val pct = if (level >= 0) (level * 100) / scale else -1
            val status = batteryIntent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val plugged = batteryIntent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
            val tempTenths = batteryIntent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1)
            val chargingStr = when {
                status == BatteryManager.BATTERY_STATUS_FULL -> tr("заряжена", "full")
                status == BatteryManager.BATTERY_STATUS_CHARGING -> when (plugged) {
                    BatteryManager.BATTERY_PLUGGED_AC -> tr("заряжается (сеть)", "charging (AC)")
                    BatteryManager.BATTERY_PLUGGED_USB -> tr("заряжается (USB)", "charging (USB)")
                    BatteryManager.BATTERY_PLUGGED_WIRELESS -> tr("заряжается (беспроводная)", "charging (wireless)")
                    else -> tr("заряжается", "charging")
                }
                else -> tr("от батареи", "discharging")
            }
            val tempPart = if (tempTenths > 0) String.format(Locale.US, " · %.1f°C", tempTenths / 10.0) else ""
            lines += tr("Батарея: $pct% ($chargingStr)$tempPart", "Battery: $pct% ($chargingStr)$tempPart")
        }

        // Сеть
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val netCaps = cm?.getNetworkCapabilities(cm.activeNetwork)
        val netText = when {
            netCaps == null -> tr("нет сети", "offline")
            netCaps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            netCaps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> tr("мобильная сеть", "cellular")
            netCaps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            netCaps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            else -> tr("подключена", "connected")
        }
        lines += tr("Сеть: $netText", "Network: $netText")

        // Звук и громкость
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (am != null) {
            fun streamPct(stream: Int): Int {
                val max = am.getStreamMaxVolume(stream).coerceAtLeast(1)
                return (am.getStreamVolume(stream) * 100) / max
            }
            val ringer = when (am.ringerMode) {
                AudioManager.RINGER_MODE_SILENT -> tr("без звука", "silent")
                AudioManager.RINGER_MODE_VIBRATE -> tr("вибрация", "vibrate")
                else -> tr("обычный", "normal")
            }
            lines += tr(
                "Звук ($ringer): медиа ${streamPct(AudioManager.STREAM_MUSIC)}%, звонок ${streamPct(AudioManager.STREAM_RING)}%, будильник ${streamPct(AudioManager.STREAM_ALARM)}%",
                "Audio ($ringer): media ${streamPct(AudioManager.STREAM_MUSIC)}%, ring ${streamPct(AudioManager.STREAM_RING)}%, alarm ${streamPct(AudioManager.STREAM_ALARM)}%"
            )
        }

        // Яркость
        val brightnessRaw = runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        }.getOrNull()
        val brightnessMode = runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE)
        }.getOrNull()
        if (brightnessRaw != null) {
            val pct = (brightnessRaw.coerceIn(0, 255) * 100) / 255
            val auto = if (brightnessMode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC) {
                tr(" (авто)", " (auto)")
            } else {
                ""
            }
            lines += tr("Яркость: $pct%$auto", "Brightness: $pct%$auto")
        }

        // Не беспокоить (DND)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        if (nm != null) {
            val dndText = when (nm.currentInterruptionFilter) {
                NotificationManager.INTERRUPTION_FILTER_ALL -> tr("выкл", "off")
                NotificationManager.INTERRUPTION_FILTER_PRIORITY -> tr("приоритет", "priority")
                NotificationManager.INTERRUPTION_FILTER_ALARMS -> tr("только будильники", "alarms only")
                NotificationManager.INTERRUPTION_FILTER_NONE -> tr("полная тишина", "total silence")
                else -> tr("неизвестно", "unknown")
            }
            lines += tr("Не беспокоить (DND): $dndText", "Do Not Disturb: $dndText")
        }

        return lines.joinToString("\n")
    }

    fun mediaControl(args: JSONObject, context: Context?): String {
        if (context == null) return tr("Ошибка: контекст Android недоступен.", "Error: Android context unavailable.")
        val rawAction = args.optString("action", "")
        val action = normalizeMediaAction(rawAction)
            ?: return tr(
                "Ошибка: неизвестное действие '$rawAction'. Допустимо: play, pause, toggle, next, previous, stop, volume_up, volume_down, mute, unmute.",
                "Error: unknown media action '$rawAction'. Allowed: play, pause, toggle, next, previous, stop, volume_up, volume_down, mute, unmute."
            )
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return tr("Ошибка: AudioManager недоступен.", "Error: AudioManager unavailable.")

        val steps = args.optInt("steps", 1).coerceIn(1, 10)
        return when (action) {
            "play" -> dispatchMediaKey(am, KeyEvent.KEYCODE_MEDIA_PLAY, tr("Воспроизведение запущено.", "Playback started."))
            "pause" -> dispatchMediaKey(am, KeyEvent.KEYCODE_MEDIA_PAUSE, tr("Воспроизведение на паузе.", "Playback paused."))
            "toggle" -> dispatchMediaKey(am, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, tr("Переключил воспроизведение/паузу.", "Toggled play/pause."))
            "next" -> dispatchMediaKey(am, KeyEvent.KEYCODE_MEDIA_NEXT, tr("Переключил на следующий трек.", "Skipped to next track."))
            "previous" -> dispatchMediaKey(am, KeyEvent.KEYCODE_MEDIA_PREVIOUS, tr("Переключил на предыдущий трек.", "Went to previous track."))
            "stop" -> dispatchMediaKey(am, KeyEvent.KEYCODE_MEDIA_STOP, tr("Воспроизведение остановлено.", "Playback stopped."))
            "volume_up" -> {
                repeat(steps) { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0) }
                val pct = (am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100) / am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                tr("Громкость медиа увеличена: $pct%.", "Media volume raised: $pct%.")
            }
            "volume_down" -> {
                repeat(steps) { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0) }
                val pct = (am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100) / am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                tr("Громкость медиа уменьшена: $pct%.", "Media volume lowered: $pct%.")
            }
            "mute" -> {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
                tr("Звук медиа выключен (mute).", "Media muted.")
            }
            "unmute" -> {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
                tr("Звук медиа включён (unmute).", "Media unmuted.")
            }
            else -> tr("Ошибка: неподдерживаемое действие.", "Error: unsupported action.")
        }
    }

    private fun dispatchMediaKey(am: AudioManager, keyCode: Int, okMessage: String): String {
        val now = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
        return okMessage
    }

    suspend fun setDeviceSetting(
        args: JSONObject,
        context: Context?,
        shizukuEnabled: Boolean
    ): String {
        if (context == null) return tr("Ошибка: контекст Android недоступен.", "Error: Android context unavailable.")
        val parsed = parseDeviceSettingRequest(
            setting = args.optString("setting", ""),
            value = args.optString("value", "")
        ).getOrElse {
            return tr("Ошибка: ${it.message}", "Error: ${it.message}")
        }

        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        return when (parsed.key) {
            "volume_media", "volume_ring", "volume_alarm", "volume_notification" -> {
                if (am == null) return tr("Ошибка: AudioManager недоступен.", "Error: AudioManager unavailable.")
                val stream = when (parsed.key) {
                    "volume_media" -> AudioManager.STREAM_MUSIC
                    "volume_ring" -> AudioManager.STREAM_RING
                    "volume_alarm" -> AudioManager.STREAM_ALARM
                    else -> AudioManager.STREAM_NOTIFICATION
                }
                val pct = parsed.percentValue ?: 0
                val max = am.getStreamMaxVolume(stream).coerceAtLeast(1)
                val target = ((pct * max) + 50) / 100
                try {
                    am.setStreamVolume(stream, target.coerceIn(0, max), 0)
                    tr("Параметр ${parsed.key} установлен в $pct%.", "Set ${parsed.key} to $pct%.")
                } catch (e: SecurityException) {
                    tr(
                        "Missing permission: система запретила менять громкость в режиме DND (${e.message}).",
                        "Missing permission: system blocked volume change in DND mode (${e.message})."
                    )
                }
            }

            "ringer_mode" -> {
                if (am == null) return tr("Ошибка: AudioManager недоступен.", "Error: AudioManager unavailable.")
                val modeInt = when (parsed.modeValue) {
                    "vibrate" -> AudioManager.RINGER_MODE_VIBRATE
                    "silent" -> AudioManager.RINGER_MODE_SILENT
                    else -> AudioManager.RINGER_MODE_NORMAL
                }
                try {
                    am.ringerMode = modeInt
                    tr("Режим звонка переключён на ${parsed.modeValue}.", "Ringer mode set to ${parsed.modeValue}.")
                } catch (e: SecurityException) {
                    tr(
                        "Missing permission: для включения беззвучного режима нужен доступ «Не беспокоить».",
                        "Missing permission: Do Not Disturb access is required for silent mode."
                    )
                }
            }

            "brightness" -> applyBrightness(context, parsed, shizukuEnabled)
            "dnd" -> applyDnd(context, parsed, shizukuEnabled)
            else -> tr("Ошибка: неподдерживаемый параметр.", "Error: unsupported setting.")
        }
    }

    private suspend fun applyBrightness(
        context: Context,
        parsed: ParsedDeviceSetting,
        shizukuEnabled: Boolean
    ): String {
        val canWrite = Settings.System.canWrite(context)
        if (canWrite) {
            return try {
                if (parsed.modeValue == "auto") {
                    Settings.System.putInt(
                        context.contentResolver,
                        Settings.System.SCREEN_BRIGHTNESS_MODE,
                        Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                    )
                    tr("Автояркость включена.", "Auto-brightness enabled.")
                } else {
                    val pct = parsed.percentValue ?: 50
                    val value255 = ((pct * 255) + 50) / 100
                    Settings.System.putInt(
                        context.contentResolver,
                        Settings.System.SCREEN_BRIGHTNESS_MODE,
                        Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                    )
                    Settings.System.putInt(
                        context.contentResolver,
                        Settings.System.SCREEN_BRIGHTNESS,
                        value255.coerceIn(1, 255)
                    )
                    tr("Яркость экрана установлена на $pct%.", "Screen brightness set to $pct%.")
                }
            } catch (e: Exception) {
                tr("Не удалось изменить яркость: ${e.message}", "Failed to change brightness: ${e.message}")
            }
        }

        if (shizukuEnabled && ShizukuBridge.isNativeReady(context)) {
            val cmd = if (parsed.modeValue == "auto") {
                "settings put system screen_brightness_mode 1"
            } else {
                val pct = parsed.percentValue ?: 50
                val value255 = (((pct * 255) + 50) / 100).coerceIn(1, 255)
                "settings put system screen_brightness_mode 0 && settings put system screen_brightness $value255"
            }
            val res = ShizukuBridge.runRawCommand(context, cmd, timeoutSeconds = 8)
            if (res != null && res.exitCode == 0) {
                return if (parsed.modeValue == "auto") {
                    tr("Автояркость включена (через Shizuku).", "Auto-brightness enabled (via Shizuku).")
                } else {
                    tr("Яркость экрана установлена на ${parsed.percentValue}% (через Shizuku).", "Screen brightness set to ${parsed.percentValue}% (via Shizuku).")
                }
            }
        }

        return tr(
            "Missing permission: нет разрешения на изменение системных настроек (WRITE_SETTINGS). Разрешите «Изменение системных настроек» для Runner или включите Shizuku.",
            "Missing permission: WRITE_SETTINGS is not granted. Allow \"Modify system settings\" for Runner or enable Shizuku."
        )
    }

    private suspend fun applyDnd(
        context: Context,
        parsed: ParsedDeviceSetting,
        shizukuEnabled: Boolean
    ): String {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val filter = when (parsed.modeValue) {
            "off" -> NotificationManager.INTERRUPTION_FILTER_ALL
            "alarms" -> NotificationManager.INTERRUPTION_FILTER_ALARMS
            "silent" -> NotificationManager.INTERRUPTION_FILTER_NONE
            else -> NotificationManager.INTERRUPTION_FILTER_PRIORITY
        }
        if (nm != null && nm.isNotificationPolicyAccessGranted) {
            return try {
                nm.setInterruptionFilter(filter)
                tr("Режим «Не беспокоить» установлен: ${parsed.modeValue}.", "Do Not Disturb set to: ${parsed.modeValue}.")
            } catch (e: Exception) {
                tr("Не удалось переключить DND: ${e.message}", "Failed to switch DND: ${e.message}")
            }
        }

        if (shizukuEnabled && ShizukuBridge.isNativeReady(context)) {
            val shizukuArg = when (parsed.modeValue) {
                "off" -> "off"
                "alarms" -> "alarms"
                "silent" -> "none"
                else -> "priority"
            }
            val res = ShizukuBridge.runRawCommand(context, "cmd notification set_dnd $shizukuArg", timeoutSeconds = 8)
            if (res != null && res.exitCode == 0) {
                return tr(
                    "Режим «Не беспокоить» установлен: ${parsed.modeValue} (через Shizuku).",
                    "Do Not Disturb set to: ${parsed.modeValue} (via Shizuku)."
                )
            }
        }

        return tr(
            "Missing permission: нет доступа к управлению «Не беспокоить» (ACCESS_NOTIFICATION_POLICY). Выдайте доступ Runner в настройках «Не беспокоить» или включите Shizuku.",
            "Missing permission: Do Not Disturb access is not granted. Allow Runner in Android Do Not Disturb settings or enable Shizuku."
        )
    }

    private fun formatDuration(totalSeconds: Int): String {
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        return buildList {
            if (h > 0) add(tr("$h ч", "${h}h"))
            if (m > 0) add(tr("$m мин", "${m}m"))
            if (s > 0 || isEmpty()) add(tr("$s с", "${s}s"))
        }.joinToString(" ")
    }
}
