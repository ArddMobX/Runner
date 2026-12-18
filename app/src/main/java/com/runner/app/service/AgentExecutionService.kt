package com.runner.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.runner.app.MainActivity
import com.runner.app.R

/**
 * Фоновая служба переднего плана (Foreground Service) с типом dataSync.
 * Удерживает Partial WakeLock и WifiLock во время выполнения задач агента,
 * предотвращая засыпание процессора и обрыв сокетов OkHttp при сворачивании приложения.
 */
class AgentExecutionService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var currentStatusText: String = "Выполняется…"

    private val renewHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val renewRunnable = object : Runnable {
        override fun run() {
            acquireLocks()
            renewHandler.postDelayed(this, LOCK_RENEW_INTERVAL_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        when (action) {
            ACTION_STOP -> {
                // «Стоп» из уведомления останавливает ВСЕ задачи: у чата и у
                // плавающего ассистента свои ViewModel, и раньше здесь лежал
                // один колбэк, который перезаписывался при открытии оверлея —
                // кнопка попадала в уже уничтоженную ViewModel и не делала
                // ничего, а настоящая задача продолжала жечь лимит.
                fireStopHandlers()
                activeTasks.set(0)
                stopForegroundAndSelf()
                return START_NOT_STICKY
            }
            ACTION_RELEASE -> {
                // Задача завершилась сама. Гасим службу, но НЕ трогаем
                // обработчики «Стоп»: это обычное завершение, а не остановка
                // пользователем. Раньше здесь вызывался тот же колбэк, что и
                // у кнопки, и завершение задачи обрывало озвучку ответа,
                // которую только что запустил авто-speak.
                activeTasks.set(0)
                stopForegroundAndSelf()
                return START_NOT_STICKY
            }
            ACTION_UPDATE_STATUS -> {
                val status = intent.getStringExtra(EXTRA_STATUS)
                if (!status.isNullOrBlank()) {
                    currentStatusText = status
                    val manager = getSystemService(NotificationManager::class.java)
                    manager?.notify(NOTIFICATION_ID, createNotification(currentStatusText))
                }
            }
            ACTION_START -> {
                val status = intent.getStringExtra(EXTRA_STATUS)
                if (!status.isNullOrBlank()) {
                    currentStatusText = status
                }
                // Если прежний экземпляр службы уничтожался в момент старта новой задачи
                // и onDestroy обнулил счётчик, восстанавливаем его минимум до 1.
                activeTasks.updateAndGet { current -> if (current <= 0) 1 else current }
                acquireLocks()
                // Продление на случай задачи длиннее таймаута блокировки.
                scheduleLockRenewal()
                enterForeground(createNotification(currentStatusText))
            }
            else -> {
                if (wakeLock == null) {
                    acquireLocks()
                    scheduleLockRenewal()
                    enterForeground(createNotification(currentStatusText))
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun enterForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15 (API 35) ограничивает dataSync foreground-службы 6 часами за 24ч
        // и вызывает onTimeout: без немедленной остановки система роняет процесс
        // с RemoteServiceException.
        Log.w(TAG, "достигнут системный таймаут foreground-службы (type=$fgsType), останавливаемся")
        activeTasks.set(0)
        stopForegroundAndSelf()
    }

    private fun acquireLocks() {
        try {
            if (wakeLock == null) {
                val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
                wakeLock = powerManager?.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "Runner:AgentExecutionWakeLock"
                )?.apply {
                    setReferenceCounted(false)
                }
            }
            // Продлеваем, а не берём один раз на 15 минут: задача может идти
            // дольше, и раньше блокировка тихо отпускалась посреди работы —
            // телефон засыпал и сеть рвалась ровно у длинной задачи. Срок
            // остаётся коротким намеренно: если процесс убьют, блокировка
            // не переживёт его надолго.
            wakeLock?.acquire(LOCK_TIMEOUT_MS)
        } catch (e: Exception) {
            Log.w(TAG, "wake-lock не взят", e)
        }

        try {
            if (wifiLock == null) {
                val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                wifiLock = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    wifiManager?.createWifiLock(
                        WifiManager.WIFI_MODE_FULL_LOW_LATENCY,
                        "Runner:AgentExecutionWifiLock"
                    )
                } else {
                    @Suppress("DEPRECATION")
                    wifiManager?.createWifiLock(
                        WifiManager.WIFI_MODE_FULL,
                        "Runner:AgentExecutionWifiLock"
                    )
                }?.apply {
                    setReferenceCounted(false)
                }
            }
            if (wifiLock?.isHeld != true) {
                wifiLock?.acquire()
            }
        } catch (e: Exception) {
            Log.w(TAG, "wifi-lock не взят", e)
        }
    }

    /**
     * Держит блокировки, пока идёт задача.
     *
     * Wake-lock выдаётся с таймаутом, поэтому его надо продлевать: без этого
     * длинная задача оставалась без защиты от сна через [LOCK_TIMEOUT_MS].
     */
    private fun scheduleLockRenewal() {
        renewHandler.removeCallbacks(renewRunnable)
        renewHandler.postDelayed(renewRunnable, LOCK_RENEW_INTERVAL_MS)
    }

    private fun cancelLockRenewal() {
        renewHandler.removeCallbacks(renewRunnable)
    }

    private fun releaseLocks() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (_: Exception) {
            // Уборка: если система уже сняла блокировку, отпускать нечего.
        }
        wakeLock = null

        try {
            if (wifiLock?.isHeld == true) {
                wifiLock?.release()
            }
        } catch (_: Exception) {
            // Уборка.
        }
        wifiLock = null
    }

    private fun stopForegroundAndSelf() {
        cancelLockRenewal()
        releaseLocks()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    override fun onDestroy() {
        cancelLockRenewal()
        releaseLocks()
        // Если система уничтожила службу извне, сбрасываем счётчик активных задач,
        // иначе будущие вызовы release() не совпадут с previous == 1 и FGS/WakeLock
        // останутся зажатыми навсегда.
        activeTasks.set(0)
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Выполнение задач агента",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Показывает статус задачи, пока Runner работает в фоне"
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    private fun createNotification(statusText: String): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingOpenApp = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, AgentExecutionService::class.java).apply {
            action = ACTION_STOP
        }
        val pendingStop = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Runner выполняет задачу…")
            .setContentText(statusText)
            .setSubText("Runner")
            .setSmallIcon(R.drawable.ic_qs_runner)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pendingOpenApp)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Остановить",
                pendingStop
            )
            .build()
    }

    companion object {
        const val CHANNEL_ID = "runner_execution_channel"
        const val NOTIFICATION_ID = 2001

        /**
         * Срок одной блокировки и шаг её продления.
         *
         * Срок короткий намеренно: если процесс убьют, блокировка не будет
         * держать телефон часами. Продление идёт чаще срока, чтобы между
         * двумя acquire не было окна, в котором блокировки нет.
         */
        private const val LOCK_TIMEOUT_MS = 10 * 60 * 1000L
        private const val LOCK_RENEW_INTERVAL_MS = 8 * 60 * 1000L

        private const val TAG = "RunnerExecService"

        const val ACTION_START = "com.runner.app.action.START_EXECUTION"
        const val ACTION_STOP = "com.runner.app.action.STOP_EXECUTION"
        const val ACTION_RELEASE = "com.runner.app.action.RELEASE_EXECUTION"
        const val ACTION_UPDATE_STATUS = "com.runner.app.action.UPDATE_STATUS"
        const val EXTRA_STATUS = "extra_status"

        /**
         * Сколько задач сейчас выполняется.
         *
         * Служба одна на приложение, а задач может быть две: обычный чат и
         * плавающий ассистент (OverlayActivity со своей ViewModel). Раньше
         * каждый, кто заканчивал первым, гасил службу целиком — вторая задача
         * оставалась без foreground-режима и без wake-lock.
         */
        private val activeTasks = java.util.concurrent.atomic.AtomicInteger(0)

        /**
         * Обработчики «Стоп» по владельцу.
         *
         * Ключ — идентификатор ViewModel, а не одна переменная: у чата и
         * оверлея свои экземпляры, и общий колбэк перезаписывался тем, кто
         * создан позже. Владелец обязан снимать обработчик в onCleared,
         * иначе статическая карта держала бы уничтоженную ViewModel.
         */
        private val stopHandlers =
            java.util.concurrent.ConcurrentHashMap<String, () -> Unit>()

        fun registerStopHandler(ownerId: String, handler: () -> Unit) {
            stopHandlers[ownerId] = handler
        }

        fun unregisterStopHandler(ownerId: String) {
            stopHandlers.remove(ownerId)
        }

        /** Вызывается в службе на ACTION_STOP: останавливаем всех. */
        private fun fireStopHandlers() {
            // Копия: обработчик может снять себя прямо во время вызова.
            stopHandlers.values.toList().forEach { handler ->
                try {
                    handler()
                } catch (e: Exception) {
                    Log.w(TAG, "обработчик «Стоп» упал", e)
                }
            }
        }

        fun start(context: Context, status: String = "Выполняется…") {
            activeTasks.incrementAndGet()
            try {
                val intent = Intent(context, AgentExecutionService::class.java).apply {
                    action = ACTION_START
                    putExtra(EXTRA_STATUS, status)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: Exception) {
                activeTasks.decrementAndGet()
                // Молчать нельзя: без foreground-службы задача останется без
                // wake-lock, и это выглядит как «телефон сам уснул».
                Log.w(TAG, "не удалось запустить службу выполнения задач", e)
            }
        }

        fun updateStatus(context: Context, status: String) {
            // Нечего показывать, если задач нет: иначе после завершения
            // последней в уведомлении остаётся чужой статус.
            if (activeTasks.get() <= 0) return
            try {
                val intent = Intent(context, AgentExecutionService::class.java).apply {
                    action = ACTION_UPDATE_STATUS
                    putExtra(EXTRA_STATUS, status)
                }
                context.startService(intent)
            } catch (_: Exception) {
                // Здесь отказ ожидаем и безобиден: статус обновляется часто,
                // а служба может быть уже остановлена. Логировать каждый шаг
                // значило бы утопить logcat в шуме.
            }
        }

        /**
         * Одна задача завершилась. Служба гасится только когда не осталось
         * ни одной — иначе завершение задачи в оверлее обрывало бы основную.
         */
        fun release(context: Context) {
            val previous = activeTasks.getAndUpdate { current -> if (current > 0) current - 1 else 0 }
            // Только последняя задача гасит службу. Если задач не осталось
            // (принудительная остановка уже была) — новый интент не нужен:
            // служба создалась бы ради немедленной остановки.
            if (previous != 1) return
            try {
                val intent = Intent(context, AgentExecutionService::class.java).apply {
                    action = ACTION_RELEASE
                }
                context.startService(intent)
            } catch (e: Exception) {
                Log.w(TAG, "не удалось погасить службу после завершения задачи", e)
            }
        }

        /** Принудительная остановка: все задачи считаются прерванными. */
        fun stop(context: Context) {
            activeTasks.set(0)
            try {
                val intent = Intent(context, AgentExecutionService::class.java).apply {
                    action = ACTION_STOP
                }
                context.startService(intent)
            } catch (e: Exception) {
                Log.w(TAG, "не удалось остановить службу выполнения задач", e)
            }
        }
    }
}
