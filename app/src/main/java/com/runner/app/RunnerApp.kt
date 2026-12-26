package com.runner.app

import android.app.Application
import android.os.Build
import com.runner.app.data.SettingsStore
import com.runner.app.service.AutomationRuntime
import com.runner.app.tools.ShizukuBridge
import com.runner.app.util.AppLocale
import com.runner.app.util.CrashReportManager
import java.io.File

/**
 * Ставит обработчик падений до создания Activity и ViewModel.
 * Без этого краш в MainViewModel до onCreate оставался без отчёта.
 */
class RunnerApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Изолированный процесс :sandbox отвечает только за исполнение Python-кода.
        // Не поднимаем в нём автоматизации, Shizuku и прочие сервисы главного процесса.
        if (isSandboxProcess()) return

        CrashReportManager.init(this)
        runCatching { AppLocale.apply(SettingsStore(this).load().appLanguage) }
        ShizukuBridge.init(this)
        runCatching { AutomationRuntime.start(this) }
    }

    private fun isSandboxProcess(): Boolean {
        val processName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Application.getProcessName()
        } else {
            runCatching {
                File("/proc/self/cmdline").readText().substringBefore('\u0000').trim()
            }.getOrDefault("")
        }
        return processName.endsWith(":sandbox")
    }
}
