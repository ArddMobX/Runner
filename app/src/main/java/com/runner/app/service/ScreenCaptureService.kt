package com.runner.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Фоновая служба переднего плана (Foreground Service) с типом mediaProjection,
 * обязательная в Android 14+ (API 34+) для использования MediaProjection API.
 */
class ScreenCaptureService : Service() {

    companion object {
        private const val TAG = "RunnerScreenCaptureSvc"
        const val CHANNEL_ID = "runner_screen_capture"
        const val NOTIFICATION_ID = 1001

        /**
         * Сигнал «служба уже в foreground».
         *
         * Начиная с Android 14 проекцию нельзя запрашивать, пока foreground-служба
         * нужного типа не работает. Раньше здесь стояла пауза 150 мс «на глазок»:
         * на медленном старте проекция не создавалась, и захват молча возвращал
         * null. Теперь ждём настоящего события (true — служба в foreground, false — сбой).
         */
        @Volatile
        private var readySignal = CompletableDeferred<Boolean>()

        fun start(context: Context): CompletableDeferred<Boolean> {
            val signal = CompletableDeferred<Boolean>()
            readySignal = signal
            try {
                val intent = Intent(context, ScreenCaptureService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: Exception) {
                // Служба не поднялась: немедленно сигнализируем об ошибке, чтобы
                // вызывающий не пытался создавать проекцию и не ждал таймаут.
                Log.w(TAG, "не удалось запустить службу захвата экрана", e)
                signal.complete(false)
            }
            return signal
        }

        /** Ждёт, пока служба войдёт в foreground. false — не успела или упала при старте. */
        suspend fun awaitForeground(timeoutMs: Long = 3_000L): Boolean =
            withTimeoutOrNull(timeoutMs) {
                readySignal.await()
            } ?: false

        fun stop(context: Context) {
            context.stopService(Intent(context, ScreenCaptureService::class.java))
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Переводим в foreground именно в onStartCommand, а не только в onCreate:
        // при повторном запуске уже живой службы onCreate не вызывается, и без этого
        // readySignal зависал бы до таймаута (и рисковал ForegroundServiceDidNotStartInTimeException).
        val notification = createNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            // Только после startForeground: до этого система ещё не считает
            // службу foreground, и проекция не создастся.
            readySignal.complete(true)
        } catch (e: Exception) {
            Log.w(TAG, "не удалось перевести службу захвата в foreground", e)
            readySignal.complete(false)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        readySignal.complete(false)
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Захват экрана",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Используется для снимка экрана"
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    private fun createNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Runner")
            .setContentText("Снимок экрана…")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }
}
