package com.runner.app.util

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import com.runner.app.service.ScreenCaptureService
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

object ScreenCaptureManager {

    private const val TAG = "RunnerScreenCapture"

    /** Сколько всего ждём кадр, прежде чем сдаться и вернуть null. */
    private const val CAPTURE_TIMEOUT_MS = 3_000L

    fun createScreenCaptureIntent(context: Context): Intent {
        val manager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        return manager.createScreenCaptureIntent()
    }

    /**
     * Сохраняет Bitmap в кэш-директорию скриншотов и возвращает Uri.
     */
    fun saveBitmap(context: Context, bitmap: Bitmap): Uri {
        val file = File(context.cacheDir, "screenshots").apply { mkdirs() }
        val outFile = File(file, "screen_${System.currentTimeMillis()}.jpg")
        FileOutputStream(outFile).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
        }
        return Uri.fromFile(outFile)
    }

    suspend fun captureScreen(
        activity: Activity,
        resultCode: Int,
        data: Intent
    ): Uri? {
        val context = activity.applicationContext

        // Android 14+ разрешает getMediaProjection только при уже работающей
        // foreground-службе типа mediaProjection. Ждём её настоящей готовности,
        // а не фиксированную паузу: иначе на медленном старте проекция не
        // создаётся и захват молча возвращает null.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ScreenCaptureService.start(context)
            if (!ScreenCaptureService.awaitForeground()) {
                ScreenCaptureService.stop(context)
                return null
            }
        }

        return suspendCancellableCoroutine { continuation ->
            val finished = AtomicBoolean(false)
            var imageReader: ImageReader? = null
            var virtualDisplay: VirtualDisplay? = null
            var mediaProjection: MediaProjection? = null
            var projectionCallback: MediaProjection.Callback? = null
            var timeoutRunnable: Runnable? = null
            val mainHandler = Handler(Looper.getMainLooper())

            /** Освобождает ресурсы строго на main-потоке, без гонок с созданием. */
            fun cleanupResources() {
                timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
                timeoutRunnable = null
                try {
                    virtualDisplay?.release()
                } catch (_: Exception) {}
                virtualDisplay = null
                try {
                    imageReader?.close()
                } catch (_: Exception) {}
                imageReader = null
                val projection = mediaProjection
                val callback = projectionCallback
                mediaProjection = null
                projectionCallback = null
                if (projection != null && callback != null) {
                    try {
                        projection.unregisterCallback(callback)
                    } catch (_: Exception) {}
                }
                try {
                    projection?.stop()
                } catch (_: Exception) {}
                ScreenCaptureService.stop(context)
            }

            /** Единая точка выхода: освобождает всё и резюмирует ровно один раз. */
            fun finish(result: Uri?) {
                if (!finished.compareAndSet(false, true)) return
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    cleanupResources()
                } else {
                    mainHandler.post { cleanupResources() }
                }
                if (continuation.isActive) continuation.resume(result)
            }

            continuation.invokeOnCancellation {
                // Активность закрыли или повернули экран: ImageReader,
                // VirtualDisplay и проекция обязаны быть освобождены, иначе
                // они висят до смерти процесса, а служба остаётся в шторке.
                // resume при этом уже не нужен — continuation отменён.
                finish(null)
            }

            mainHandler.post {
                if (finished.get()) return@post
                try {
                    val mpManager =
                        context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                    val projection = mpManager.getMediaProjection(resultCode, data)
                    mediaProjection = projection
                    if (projection == null) {
                        finish(null)
                        return@post
                    }

                    // На Android 14+ (API 34+, targetSdk >= 34) createVirtualDisplay без
                    // предварительно зарегистрированного MediaProjection.Callback
                    // гарантированно бросает IllegalStateException.
                    val callback = object : MediaProjection.Callback() {
                        override fun onStop() {
                            finish(null)
                        }
                    }
                    projectionCallback = callback
                    projection.registerCallback(callback, mainHandler)

                    val windowManager = activity.getSystemService(Context.WINDOW_SERVICE) as WindowManager
                    val (rawWidth, rawHeight, density) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        val bounds = windowManager.maximumWindowMetrics.bounds
                        val densityDpi = context.resources.configuration.densityDpi
                        Triple(bounds.width(), bounds.height(), densityDpi)
                    } else {
                        val metrics = DisplayMetrics()
                        @Suppress("DEPRECATION")
                        windowManager.defaultDisplay.getRealMetrics(metrics)
                        Triple(metrics.widthPixels, metrics.heightPixels, metrics.densityDpi)
                    }
                    val width = rawWidth.coerceAtLeast(1)
                    val height = rawHeight.coerceAtLeast(1)

                    val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
                    imageReader = reader

                    reader.setOnImageAvailableListener({ source ->
                        if (finished.get()) return@setOnImageAvailableListener
                        var image: Image? = null
                        try {
                            image = source.acquireLatestImage() ?: return@setOnImageAvailableListener
                            val planes = image.planes
                            val buffer = planes[0].buffer
                            val pixelStride = planes[0].pixelStride.coerceAtLeast(1)
                            val rowStride = planes[0].rowStride
                            val rowPadding = (rowStride - pixelStride * width).coerceAtLeast(0)

                            val bitmap = Bitmap.createBitmap(
                                width + rowPadding / pixelStride,
                                height,
                                Bitmap.Config.ARGB_8888
                            )
                            bitmap.copyPixelsFromBuffer(buffer)
                            val cropped = Bitmap.createBitmap(bitmap, 0, 0, width, height)
                            if (cropped != bitmap) bitmap.recycle()

                            val uri = saveBitmap(context, cropped)
                            cropped.recycle()

                            finish(uri)
                        } catch (e: Exception) {
                            Log.w(TAG, "кадр не удалось разобрать", e)
                            finish(null)
                        } finally {
                            image?.close()
                        }
                    }, mainHandler)

                    virtualDisplay = projection.createVirtualDisplay(
                        "runner_screen_capture",
                        width,
                        height,
                        density,
                        DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                        reader.surface,
                        null,
                        null
                    )

                    // Страховка на случай, если кадр так и не придёт.
                    val timeout = Runnable { finish(null) }
                    timeoutRunnable = timeout
                    mainHandler.postDelayed(timeout, CAPTURE_TIMEOUT_MS)
                } catch (e: Exception) {
                    // Проекция не создалась (на Android 14+ это бывает, если
                    // foreground-служба ещё не поднялась): без лога причина
                    // выглядит как «скриншот просто не работает».
                    Log.w(TAG, "не удалось создать проекцию экрана", e)
                    finish(null)
                }
            }
        }
    }
}
