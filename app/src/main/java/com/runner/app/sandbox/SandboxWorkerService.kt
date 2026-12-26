package com.runner.app.sandbox

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.os.Process
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import org.json.JSONObject

/**
 * Изолированный сервис выполнения Python-кода (работает в отдельном процессе :sandbox).
 *
 * Благодаря выделенному процессу зависший скрипт или нехватка памяти (OOM) никогда
 * не роняют и не замораживают главный UI-процесс Runner: основной процесс просто
 * принудительно завершает PID воркера и при следующем вызове получает чистый экземпляр.
 */
class SandboxWorkerService : Service() {

    private val pythonLock = Any()

    private val binder = object : ISandboxWorker.Stub() {
        override fun getPid(): Int = Process.myPid()

        override fun getRuntimeInfoJson(): String = synchronized(pythonLock) {
            try {
                val py = ensurePythonStarted()
                val mod = py.getModule("runner_sandbox")
                mod.callAttr("get_runtime_info").toString()
            } catch (t: Throwable) {
                JSONObject().apply {
                    put("error", "${t.javaClass.simpleName}: ${t.message}")
                    put("pid", Process.myPid())
                }.toString()
            }
        }

        override fun executeJson(requestJson: String): String = synchronized(pythonLock) {
            try {
                val py = ensurePythonStarted()
                val mod = py.getModule("runner_sandbox")
                mod.callAttr("execute_script", requestJson).toString()
            } catch (t: Throwable) {
                JSONObject().apply {
                    put("exitCode", -1)
                    put("stdout", "")
                    put("stderr", "")
                    put("truncated", false)
                    put("error", "Sandbox worker error: ${t.javaClass.simpleName}: ${t.message}")
                    put("durationMs", 0L)
                }.toString()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    private fun ensurePythonStarted(): Python {
        if (!Python.isStarted()) {
            Python.start(AndroidPlatform(applicationContext))
        }
        return Python.getInstance()
    }
}
