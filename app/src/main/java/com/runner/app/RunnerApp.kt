package com.runner.app

import android.app.Application
import com.runner.app.data.SettingsStore
import com.runner.app.service.AutomationRuntime
import com.runner.app.tools.ShizukuBridge
import com.runner.app.util.AppLocale
import com.runner.app.util.CrashReportManager

/**
 * Ставит обработчик падений до создания Activity и ViewModel.
 * Без этого краш в MainViewModel до onCreate оставался без отчёта.
 */
class RunnerApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashReportManager.init(this)
        runCatching { AppLocale.apply(SettingsStore(this).load().appLanguage) }
        ShizukuBridge.init(this)
        runCatching { AutomationRuntime.start(this) }
    }
}
