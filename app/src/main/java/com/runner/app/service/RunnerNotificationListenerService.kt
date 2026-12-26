package com.runner.app.service

import android.app.Notification
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import com.runner.app.data.AutomationPolicy
import com.runner.app.data.AutomationStore
import com.runner.app.data.AutomationTriggerType
import java.util.concurrent.ConcurrentHashMap

/**
 * Служба чтения входящих уведомлений для триггера [AutomationTriggerType.NOTIFICATION_RECEIVED].
 *
 * Включается пользователем вручную в системных настройках Android («Доступ к уведомлениям»).
 * Защита от петель и спама:
 * - всегда игнорирует собственные уведомления Runner;
 * - игнорирует постоянные фоновые уведомления (`isOngoing`) и групповые сводки;
 * - дедуплицирует одинаковые уведомления в окне 5 секунд;
 * - при отсутствии активных правил по уведомлениям сразу выходит без разбора текста.
 */
class RunnerNotificationListenerService : NotificationListenerService() {

    private val recentFingerprints = ConcurrentHashMap<String, Long>()

    override fun onListenerConnected() {
        super.onListenerConnected()
        AutomationRuntime.start(applicationContext)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName?.trim().orEmpty()
        if (pkg.isEmpty() || pkg == packageName) return
        if (sbn.isOngoing) return

        val notification = sbn.notification ?: return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val appCtx = applicationContext
        val hasNotifRules = AutomationStore.get(appCtx).allRules().any {
            it.enabled && it.trigger.type == AutomationTriggerType.NOTIFICATION_RECEIVED
        }
        if (!hasNotifRules) return

        val extras = notification.extras ?: return
        val rawTitle = (
            extras.getCharSequence(Notification.EXTRA_TITLE)
                ?: extras.getCharSequence(Notification.EXTRA_TITLE_BIG)
            )?.toString().orEmpty()
        val rawText = (
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
                ?: extras.getCharSequence(Notification.EXTRA_TEXT)
                ?: extras.getCharSequence(Notification.EXTRA_SUB_TEXT)
            )?.toString().orEmpty()

        val title = AutomationPolicy.sanitizeNotificationText(rawTitle, AutomationPolicy.MAX_NOTIF_TITLE_CHARS)
        val text = AutomationPolicy.sanitizeNotificationText(rawText, AutomationPolicy.MAX_NOTIF_TEXT_CHARS)
        if (title.isEmpty() && text.isEmpty()) return

        val now = System.currentTimeMillis()
        val fingerprint = "$pkg|$title|${text.take(120)}"
        val prevAt = recentFingerprints[fingerprint]
        if (prevAt != null && (now - prevAt) < DEDUP_WINDOW_MS) return
        recentFingerprints[fingerprint] = now
        if (recentFingerprints.size > MAX_TRACKED_FINGERPRINTS) {
            pruneOldFingerprints(now)
        }

        AutomationRuntime.onNotificationPosted(
            context = appCtx,
            packageName = pkg,
            title = title,
            text = text
        )
    }

    private fun pruneOldFingerprints(nowMs: Long) {
        val it = recentFingerprints.entries.iterator()
        while (it.hasNext()) {
            val entry = it.next()
            if (nowMs - entry.value > DEDUP_WINDOW_MS * 4L) {
                it.remove()
            }
        }
    }

    companion object {
        private const val DEDUP_WINDOW_MS = 5_000L
        private const val MAX_TRACKED_FINGERPRINTS = 64

        fun isEnabled(context: Context): Boolean = runCatching {
            NotificationManagerCompat.getEnabledListenerPackages(context)
                .contains(context.packageName)
        }.getOrDefault(false)

        fun openSettings(context: Context) {
            val primary = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val launched = runCatching {
                context.startActivity(primary)
                true
            }.getOrDefault(false)
            if (!launched) {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", context.packageName, null)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    )
                }
            }
        }
    }
}
