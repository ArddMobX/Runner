package com.runner.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Неэкспортируемый приёмник внутренних будильников расписания автоматизаций
 * ([AutomationScheduler.ACTION_AUTOMATION_ALARM]). Внешние приложения не могут
 * подделать вызов этого ресивера.
 */
class AutomationReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != AutomationScheduler.ACTION_AUTOMATION_ALARM) return
        val ruleId = intent.getStringExtra(AutomationScheduler.EXTRA_RULE_ID).orEmpty()
        if (ruleId.isBlank()) return
        val appCtx = context.applicationContext
        val pending = goAsync()
        receiverScope.launch {
            try {
                AutomationRuntime.onScheduleAlarm(appCtx, ruleId)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}

/**
 * Системный ресивер только для защищённых broadcast-событий ОС
 * (`BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`, `TIME_SET`, `TIMEZONE_CHANGED`):
 * поднимает [AutomationRuntime] и перевыставляет будильники расписаний.
 */
class AutomationBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != Intent.ACTION_TIME_CHANGED &&
            action != Intent.ACTION_TIMEZONE_CHANGED
        ) {
            return
        }
        val appCtx = context.applicationContext
        AutomationRuntime.start(appCtx)
        AutomationScheduler.syncAll(appCtx)
    }
}
