package com.runner.app.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.runner.app.data.AutomationPolicy
import com.runner.app.data.AutomationRule
import com.runner.app.data.AutomationStore
import com.runner.app.data.AutomationTriggerType

/**
 * Планировщик расписания автоматизаций на базе системного [AlarmManager].
 *
 * Для каждого включённого правила с триггером [AutomationTriggerType.SCHEDULE]
 * выставляет ближайший будильник и безопасно перевыставляет следующий после
 * срабатывания, перезагрузки устройства или смены часового пояса.
 */
object AutomationScheduler {

    const val ACTION_AUTOMATION_ALARM = "com.runner.app.action.AUTOMATION_ALARM"
    const val EXTRA_RULE_ID = "extra_automation_rule_id"

    fun syncAll(context: Context) {
        val appCtx = context.applicationContext
        val rules = AutomationStore.get(appCtx).allRules()
        for (rule in rules) {
            if (rule.enabled && isTimedTrigger(rule.trigger.type)) {
                scheduleRule(appCtx, rule)
            } else {
                cancelRule(appCtx, rule.id)
            }
        }
    }

    fun scheduleRule(context: Context, rule: AutomationRule) {
        val appCtx = context.applicationContext
        if (!rule.enabled || !isTimedTrigger(rule.trigger.type)) {
            cancelRule(appCtx, rule.id)
            return
        }
        val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val nowMs = System.currentTimeMillis()
        val triggerAtMs = when (rule.trigger.type) {
            AutomationTriggerType.PERIODIC -> AutomationPolicy.nextPeriodicTriggerMillis(
                intervalMinutes = rule.trigger.intervalMinutes,
                nowEpochMs = nowMs
            )
            else -> AutomationPolicy.nextScheduleTriggerMillis(
                hour = rule.trigger.hour,
                minute = rule.trigger.minute,
                daysOfWeek = rule.trigger.daysOfWeek,
                nowEpochMs = nowMs
            )
        }
        val pendingIntent = buildPendingIntent(appCtx, rule.id)

        runCatching {
            val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pendingIntent)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pendingIntent)
            }
        }
    }

    private fun isTimedTrigger(type: AutomationTriggerType): Boolean =
        type == AutomationTriggerType.SCHEDULE || type == AutomationTriggerType.PERIODIC

    fun cancelRule(context: Context, ruleId: String) {
        val appCtx = context.applicationContext
        val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(appCtx, AutomationReceiver::class.java).apply {
            action = ACTION_AUTOMATION_ALARM
            putExtra(EXTRA_RULE_ID, ruleId)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            appCtx,
            requestCodeFor(ruleId),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
        }
    }

    private fun buildPendingIntent(context: Context, ruleId: String): PendingIntent {
        val intent = Intent(context, AutomationReceiver::class.java).apply {
            action = ACTION_AUTOMATION_ALARM
            putExtra(EXTRA_RULE_ID, ruleId)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCodeFor(ruleId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun requestCodeFor(ruleId: String): Int =
        50_000 + ((ruleId.hashCode() and 0x7FFFFFFF) % 10_000)
}
