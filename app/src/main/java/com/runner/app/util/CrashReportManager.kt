package com.runner.app.util

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.runner.app.data.ProviderStore
import com.runner.app.service.RunnerAccessibilityService
import com.runner.app.ui.LiveAgentManager
import java.io.PrintWriter
import java.io.StringWriter
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Менеджер сбора и копирования отчётов о сбоях, ошибках агента и системных неполадках.
 * Сохраняет последние события в кольцевой буфер, перехватывает необработанные исключения
 * и формирует безопасный текстовый отчёт для передачи разработчикам.
 */
object CrashReportManager {
    private const val TAG = "CrashReportManager"
    private const val PREFS_NAME = "runner_crash_reports"
    private const val KEY_LAST_CRASH = "last_uncaught_crash"
    private const val KEY_LAST_CRASH_TIME = "last_uncaught_crash_time"
    private const val MAX_LOG_EVENTS = 50

    private val logEvents = ConcurrentLinkedQueue<String>()
    // DateTimeFormatter, в отличие от SimpleDateFormat, потокобезопасен:
    // log() зовут и UI, и фоновые потоки инструментов.
    private val timeFormat = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.getDefault())
    private val fullDateFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

    @Volatile
    private var lastActivePackage: String = ""

    @Volatile
    private var lastErrorDetail: String = ""

    private var initialized = false

    fun init(context: Context) {
        if (initialized) return
        initialized = true

        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                recordCrash(context.applicationContext, thread, throwable)
            } catch (e: Exception) {
                Log.e(TAG, "не удалось записать краш-дамп", e)
            } finally {
                defaultHandler?.uncaughtException(thread, throwable)
            }
        }
    }

    fun log(tag: String, message: String) {
        val sanitized = sanitize(message)
        val time = LocalTime.now().format(timeFormat)
        val entry = "[$time] $tag: $sanitized"
        logEvents.add(entry)
        while (logEvents.size > MAX_LOG_EVENTS) {
            logEvents.poll()
        }
    }

    fun setLastActivePackage(packageName: String) {
        if (packageName.isNotBlank()) {
            lastActivePackage = packageName
        }
    }

    fun setLastError(error: String) {
        lastErrorDetail = sanitize(error)
        log("Error", error)
    }

    private fun recordCrash(appContext: Context, thread: Thread, throwable: Throwable) {
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        val stackTrace = sw.toString()

        val report = buildReport(
            context = appContext,
            title = tr("Аварийное завершение приложения (Crash)", "Application Crash"),
            customContext = tr(
                "Поток: ${thread.name}\nИсключение: ${throwable.javaClass.name}: ${throwable.message}",
                "Thread: ${thread.name}\nException: ${throwable.javaClass.name}: ${throwable.message}"
            ),
            stackTrace = stackTrace
        )

        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_CRASH, report)
            .putLong(KEY_LAST_CRASH_TIME, System.currentTimeMillis())
            .commit()
    }

    fun hasPendingCrashReport(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return !prefs.getString(KEY_LAST_CRASH, null).isNullOrBlank()
    }

    fun getPendingCrashReport(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_LAST_CRASH, null)?.let { sanitize(it) }
    }

    fun clearPendingCrashReport(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_LAST_CRASH)
            .remove(KEY_LAST_CRASH_TIME)
            .apply()
    }

    fun buildReport(
        context: Context,
        title: String = tr("Отчёт о сбое и неполадках", "Crash & Diagnostics Report"),
        customContext: String? = null,
        stackTrace: String? = null
    ): String {
        val packageInfo = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
        } catch (_: Exception) {
            null
        }

        val versionName = packageInfo?.versionName ?: "unknown"
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            packageInfo?.longVersionCode?.toString() ?: "unknown"
        } else {
            @Suppress("DEPRECATION")
            packageInfo?.versionCode?.toString() ?: "unknown"
        }

        val hasAccessibility = RunnerAccessibilityService.isEnabled(context)
        val hasOverlay = Settings.canDrawOverlays(context)
        val hasStorage = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
        val hasAudio = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

        // Провайдер и модель без утечки API-ключа
        val activeProvider = try {
            ProviderStore(context).activeProvider()
        } catch (_: Exception) {
            null
        }
        val providerInfo = if (activeProvider != null) {
            tr(
                "${activeProvider.name} (${activeProvider.kind}) · Модель: ${activeProvider.activeModel}",
                "${activeProvider.name} (${activeProvider.kind}) · Model: ${activeProvider.activeModel}"
            )
        } else {
            tr("Провайдер не выбран", "No provider selected")
        }

        val liveState = LiveAgentManager.stateFlow.value
        val safeStepDescription = sanitize(liveState.stepDescription).ifEmpty { tr("нет", "none") }
        val liveStatus = if (liveState.isExecuting) {
            tr(
                "Выполняется (шаг ${liveState.stepIndex}/${liveState.totalSteps})",
                "Running (step ${liveState.stepIndex}/${liveState.totalSteps})"
            )
        } else {
            tr(
                "Статус: ${liveState.status}, описание: $safeStepDescription",
                "Status: ${liveState.status}, description: $safeStepDescription"
            )
        }

        val runtime = Runtime.getRuntime()
        val usedMemMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)
        val maxMemMb = runtime.maxMemory() / (1024 * 1024)
        val onLabel = tr("ВКЛ", "ON")
        val offLabel = tr("ВЫКЛ", "OFF")

        val sb = StringBuilder()
        sb.append(title).append(" - Runner v").append(versionName).append(" (").append(versionCode).append(")\n\n")
        sb.append(tr("Дата и время: ", "Date & time: ")).append(LocalDateTime.now().format(fullDateFormat)).append("\n")
        sb.append(tr("Устройство: ", "Device: ")).append(Build.MANUFACTURER.replaceFirstChar { it.uppercase() }).append(" ").append(Build.MODEL)
            .append(" (").append(Build.DEVICE).append(", Android ").append(Build.VERSION.RELEASE)
            .append(", API ").append(Build.VERSION.SDK_INT).append(")\n")
        sb.append(tr("Память: ", "Memory: ")).append(usedMemMb).append(tr(" МБ / ", " MB / ")).append(maxMemMb).append(tr(" МБ\n", " MB\n"))
        sb.append(tr("Провайдер: ", "Provider: ")).append(providerInfo).append("\n")
        sb.append(tr("Live-режим: ", "Live mode: ")).append(liveStatus).append("\n")
        if (lastActivePackage.isNotBlank()) {
            sb.append(tr("Активное приложение на экране: ", "Active foreground app: ")).append(lastActivePackage).append("\n")
        }
        sb.append(tr("Разрешения: ", "Permissions: "))
            .append("Accessibility: ").append(if (hasAccessibility) onLabel else offLabel).append(", ")
            .append("Overlay: ").append(if (hasOverlay) onLabel else offLabel).append(", ")
            .append("Storage: ").append(if (hasStorage) onLabel else offLabel).append(", ")
            .append("Audio: ").append(if (hasAudio) onLabel else offLabel).append("\n")

        val effectiveContext = customContext ?: lastErrorDetail
        if (effectiveContext.isNotBlank()) {
            sb.append(tr("\nКонтекст проблемы:\n", "\nIssue context:\n"))
            sb.append(sanitize(effectiveContext).trim()).append("\n")
        }

        if (!stackTrace.isNullOrBlank()) {
            sb.append(tr("\nСтек ошибки:\n", "\nStack trace:\n"))
            sb.append(sanitize(stackTrace).trim()).append("\n")
        }

        val recentLogs = logEvents.toList()
        if (recentLogs.isNotEmpty()) {
            sb.append(tr("\nПоследние события (LogBuffer):\n", "\nRecent events (LogBuffer):\n"))
            for (log in recentLogs.takeLast(30)) {
                sb.append(SecretRedactor.redact(log)).append("\n")
            }
        }

        return sanitize(sb.toString())
    }

    fun copyReport(context: Context, customContext: String? = null, exception: Throwable? = null): Boolean {
        val stackTrace = exception?.let {
            val sw = StringWriter()
            it.printStackTrace(PrintWriter(sw))
            sw.toString()
        }
        val report = buildReport(context, customContext = customContext, stackTrace = stackTrace)

        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        if (clipboard != null) {
            val clip = ClipData.newPlainText(tr("Отчёт о сбое Runner", "Runner Crash Report"), report)
            clipboard.setPrimaryClip(clip)
            Toast.makeText(
                context,
                tr("Отчёт о сбое скопирован в буфер", "Crash report copied to clipboard"),
                Toast.LENGTH_SHORT
            ).show()
            try {
                HapticManager(context).testVibration(2)
            } catch (_: Exception) {}
            return true
        }
        return false
    }

    private fun sanitize(input: String): String {
        return SecretRedactor.redact(input)
    }
}
