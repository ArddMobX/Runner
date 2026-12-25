package com.runner.app.util

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.runner.app.MainActivity
import com.runner.app.R
import com.runner.app.data.SettingsStore

object TaskNotificationManager {

    const val CHANNEL_ID = "runner_task_notifications"

    // 3001+, чтобы не пересекаться с foreground-уведомлениями служб:
    // ScreenCaptureService занимает 1001, AgentExecutionService — 2001.
    private const val NOTIFICATION_ID_COMPLETED = 3001
    private const val NOTIFICATION_ID_CONFIRMATION = 3002
    private const val NOTIFICATION_ID_FAILED = 3003

    fun createNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = tr("Уведомления о задачах", "Task notifications")
            val descriptionText = tr(
                "Уведомления о завершении работы агента и запросах подтверждения",
                "Alerts for completed tasks and approval requests"
            )
            val importance = NotificationManager.IMPORTANCE_HIGH
            val channel = NotificationChannel(CHANNEL_ID, name, importance).apply {
                description = descriptionText
                enableVibration(true)
            }
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun canPostNotifications(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun hidePreviews(context: Context): Boolean = try {
        SettingsStore(context).load().hideNotificationPreviews
    } catch (_: Exception) {
        false
    }

    fun notifyTaskCompleted(
        context: Context,
        sessionId: String? = null,
        sessionTitle: String? = null,
        previewText: String? = null
    ) {
        if (!canPostNotifications(context)) return
        createNotificationChannel(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (sessionId != null) {
                putExtra("SESSION_ID", sessionId)
            }
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID_COMPLETED,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val privateMode = hidePreviews(context)
        val safeSessionTitle = sessionTitle?.let { SecretRedactor.redact(it) }
        val safePreview = previewText?.let { SecretRedactor.redact(it) }
        val title = if (privateMode) {
            tr("Задача выполнена", "Task completed")
        } else if (!safeSessionTitle.isNullOrBlank()) {
            tr("Задача выполнена: $safeSessionTitle", "Task completed: $safeSessionTitle")
        } else {
            tr("Задача выполнена", "Task completed")
        }
        val body = if (privateMode) {
            tr("Откройте Runner, чтобы посмотреть результат.", "Open Runner to view the result.")
        } else if (!safePreview.isNullOrBlank()) {
            safePreview.take(150)
        } else {
            tr("Откройте Runner, чтобы посмотреть результат.", "Open Runner to view the result.")
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_qs_runner)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    if (privateMode) body else safePreview?.takeIf { it.isNotBlank() } ?: body
                )
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(NOTIFICATION_ID_COMPLETED, notification)
    }

    /**
     * Задача завершилась ошибкой. Отдельный заголовок и ID: иначе в фоне
     * приходило «Задача выполнена» с последним текстом ассистента, хотя
     * запрос упал с 401/429/500.
     */
    fun notifyTaskFailed(
        context: Context,
        sessionId: String? = null,
        sessionTitle: String? = null,
        errorText: String? = null
    ) {
        if (!canPostNotifications(context)) return
        createNotificationChannel(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (sessionId != null) {
                putExtra("SESSION_ID", sessionId)
            }
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID_FAILED,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val privateMode = hidePreviews(context)
        val safeSessionTitle = sessionTitle?.let { SecretRedactor.redact(it) }
        val safeError = errorText?.let { SecretRedactor.redact(it) }
        val title = if (privateMode) {
            tr("Задача завершилась с ошибкой", "Task failed")
        } else if (!safeSessionTitle.isNullOrBlank()) {
            tr("Ошибка: $safeSessionTitle", "Failed: $safeSessionTitle")
        } else {
            tr("Задача завершилась с ошибкой", "Task failed")
        }
        val details = if (privateMode) {
            tr("Откройте Runner и посмотрите историю.", "Open Runner to inspect the history.")
        } else {
            safeError?.take(300)?.takeIf { it.isNotBlank() }
                ?: tr(
                    "Агент не смог завершить задачу. Откройте Runner и посмотрите историю.",
                    "The agent couldn't finish the task. Open Runner to inspect the history."
                )
        }
        val body = if (privateMode) {
            tr("Откройте Runner и посмотрите историю.", "Open Runner to inspect the history.")
        } else {
            safeError?.take(150)?.takeIf { it.isNotBlank() }
                ?: tr("Агент не смог завершить задачу.", "The agent couldn't finish the task.")
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_qs_runner)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(details))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(NOTIFICATION_ID_FAILED, notification)
    }

    fun notifyConfirmationRequired(
        context: Context,
        sessionId: String? = null,
        actionTitle: String
    ) {
        if (!canPostNotifications(context)) return
        createNotificationChannel(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (sessionId != null) {
                putExtra("SESSION_ID", sessionId)
            }
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID_CONFIRMATION,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val privateMode = hidePreviews(context)
        val safeActionTitle = SecretRedactor.redact(actionTitle)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_qs_runner)
            .setContentTitle(tr("Требуется подтверждение", "Confirmation required"))
            .setContentText(
                if (privateMode) {
                    tr("Агент ждёт подтверждения операции", "Agent is waiting for approval")
                } else {
                    safeActionTitle.ifBlank { tr("Агент ждёт подтверждения операции", "Agent is waiting for approval") }
                }
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(NOTIFICATION_ID_CONFIRMATION, notification)
    }

    fun cancelAll(context: Context) {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.cancel(NOTIFICATION_ID_COMPLETED)
        notificationManager.cancel(NOTIFICATION_ID_CONFIRMATION)
        notificationManager.cancel(NOTIFICATION_ID_FAILED)
    }

    private const val CHANNEL_AUTOMATIONS = "runner_automations"

    fun notifyAutomation(
        context: Context,
        ruleId: String,
        title: String,
        body: String,
        sessionId: String? = null
    ): Boolean {
        if (!canPostNotifications(context)) return false
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_AUTOMATIONS,
                tr("Автоматизации", "Automations"),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = tr(
                    "Уведомления от настроенных правил автоматизации Runner",
                    "Notifications sent by your Runner automation rules"
                )
            }
            notificationManager.createNotificationChannel(channel)
        }

        val notifId = 4000 + ((ruleId.hashCode() and 0x7FFFFFFF) % 900)
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (!sessionId.isNullOrBlank()) {
                putExtra("SESSION_ID", sessionId)
            }
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notifId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val privateMode = hidePreviews(context)
        val safeTitle = if (privateMode) {
            tr("Автоматизация Runner", "Runner automation")
        } else {
            SecretRedactor.redact(title).trim().ifBlank { tr("Автоматизация Runner", "Runner automation") }
        }
        val safeBody = if (privateMode) {
            tr("Правило выполнено", "Automation rule executed")
        } else {
            SecretRedactor.redact(body).trim().ifBlank { tr("Правило выполнено", "Automation rule executed") }
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_AUTOMATIONS)
            .setSmallIcon(R.drawable.ic_qs_runner)
            .setContentTitle(safeTitle)
            .setContentText(safeBody.take(150))
            .setStyle(NotificationCompat.BigTextStyle().bigText(safeBody.take(1000)))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        notificationManager.notify(notifId, notification)
        return true
    }
}
