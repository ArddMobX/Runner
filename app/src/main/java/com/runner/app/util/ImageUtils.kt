package com.runner.app.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.Base64
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.Locale
import java.util.UUID

object ImageUtils {

    private const val TAG = "ImageUtils"

    private val IMAGE_EXTENSIONS = setOf(
        "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif"
    )

    /**
     * Определяет, является ли выбранный пользователем файл изображением
     * (чтобы фото, приложенное через «Файл», попадало в Vision-конвейер, а не отбрасывалось).
     */
    fun isImageFile(name: String, mime: String = ""): Boolean {
        if (mime.lowercase(Locale.ROOT).startsWith("image/")) return true
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in IMAGE_EXTENSIONS
    }

    /**
     * Надёжно открывает InputStream для пути к файлу или content:// URI.
     * Для локальных файлов в cacheDir читает напрямую через File.inputStream(),
     * избегая проблем ContentResolver с file:// URI на современных версиях Android.
     */
    private fun openStream(context: Context, uriString: String): InputStream? {
        return try {
            if (uriString.startsWith("content://")) {
                context.contentResolver.openInputStream(Uri.parse(uriString))
            } else {
                val filePath = if (uriString.startsWith("file://")) {
                    Uri.parse(uriString).path.orEmpty()
                } else {
                    uriString
                }
                val file = File(filePath)
                if (file.exists() && file.length() > 0) {
                    file.inputStream()
                } else {
                    context.contentResolver.openInputStream(Uri.parse(uriString))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Не удалось открыть поток для $uriString", e)
            null
        }
    }

    /**
     * Декодирует изображение для отображения в UI с даунсэмплингом и учётом EXIF-ориентации
     * (чтобы фотографии с камеры не отображались повёрнутыми на 90°).
     */
    fun decodeOrientedBitmap(
        context: Context,
        uriOrPath: String,
        maxDimension: Int
    ): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openStream(context, uriOrPath)?.use { input ->
                BitmapFactory.decodeStream(input, null, bounds)
            }

            val origWidth = bounds.outWidth
            val origHeight = bounds.outHeight
            if (origWidth <= 0 || origHeight <= 0) {
                return decodeWithImageDecoder(context, uriOrPath, maxDimension)
            }

            var sampleSize = 1
            while (origWidth / (sampleSize * 2) >= maxDimension &&
                origHeight / (sampleSize * 2) >= maxDimension
            ) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
            }
            val sampled = openStream(context, uriOrPath)?.use { input ->
                BitmapFactory.decodeStream(input, null, decodeOpts)
            } ?: return decodeWithImageDecoder(context, uriOrPath, maxDimension)

            val rotation = getExifRotation(context, uriOrPath)
            if (rotation != 0) {
                val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
                Bitmap.createBitmap(sampled, 0, 0, sampled.width, sampled.height, matrix, true).also {
                    if (it !== sampled) sampled.recycle()
                }
            } else {
                sampled
            }
        } catch (e: Exception) {
            Log.w(TAG, "Не удалось декодировать изображение $uriOrPath", e)
            null
        }
    }

    /**
     * Сжимает изображение, выравнивает ориентацию по EXIF, подкладывает белый фон
     * под прозрачный альфа-канал (PNG/WebP) и кодирует в Base64 data:image/jpeg;base64,...
     * для отправки в OpenAI/Gemini Vision API.
     */
    fun compressAndEncodeImage(
        context: Context,
        uriString: String,
        maxDimension: Int = 1280,
        quality: Int = 80
    ): String? {
        return try {
            // 1. Читаем границы изображения; при неудаче (HEIC/HEIF/AVIF/цвет.профиль) пробуем ImageDecoder (API 28+).
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openStream(context, uriString)?.use { input ->
                BitmapFactory.decodeStream(input, null, options)
            }

            val origWidth = options.outWidth
            val origHeight = options.outHeight
            val rotatedBitmap: Bitmap = if (origWidth > 0 && origHeight > 0) {
                var sampleSize = 1
                while ((origWidth / sampleSize) > maxDimension * 2 || (origHeight / sampleSize) > maxDimension * 2) {
                    sampleSize *= 2
                }

                options.inJustDecodeBounds = false
                options.inSampleSize = sampleSize
                options.inPreferredConfig = Bitmap.Config.ARGB_8888

                val sampledBitmap = openStream(context, uriString)?.use { input ->
                    BitmapFactory.decodeStream(input, null, options)
                } ?: decodeWithImageDecoder(context, uriString, maxDimension)
                    ?: run {
                        Log.e(TAG, "Не удалось декодировать изображение: $uriString")
                        return null
                    }

                val rotation = getExifRotation(context, uriString)
                if (rotation != 0) {
                    val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
                    Bitmap.createBitmap(sampledBitmap, 0, 0, sampledBitmap.width, sampledBitmap.height, matrix, true).also {
                        if (it !== sampledBitmap) sampledBitmap.recycle()
                    }
                } else {
                    sampledBitmap
                }
            } else {
                decodeWithImageDecoder(context, uriString, maxDimension) ?: run {
                    Log.e(TAG, "Некорректный размер или неподдерживаемый формат ($origWidth x $origHeight): $uriString")
                    return null
                }
            }

            // 2. Финальное пропорциональное масштабирование до maxDimension
            val scaledBitmap = if (rotatedBitmap.width > maxDimension || rotatedBitmap.height > maxDimension) {
                val ratio = minOf(
                    maxDimension.toFloat() / rotatedBitmap.width,
                    maxDimension.toFloat() / rotatedBitmap.height
                )
                val targetW = (rotatedBitmap.width * ratio).toInt().coerceAtLeast(1)
                val targetH = (rotatedBitmap.height * ratio).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(rotatedBitmap, targetW, targetH, true).also {
                    if (it !== rotatedBitmap) rotatedBitmap.recycle()
                }
            } else {
                rotatedBitmap
            }

            // 3. Для PNG/WebP с прозрачностью кладём белый фон: JPEG не поддерживает альфу
            // и иначе превращает прозрачный фон в сплошной чёрный.
            val finalBitmap = if (scaledBitmap.hasAlpha()) {
                val opaque = Bitmap.createBitmap(scaledBitmap.width, scaledBitmap.height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(opaque)
                canvas.drawColor(Color.WHITE)
                canvas.drawBitmap(scaledBitmap, 0f, 0f, null)
                scaledBitmap.recycle()
                opaque
            } else {
                scaledBitmap
            }

            // 4. Сжатие в JPEG и base64
            val outWidth = finalBitmap.width
            val outHeight = finalBitmap.height
            val outputStream = ByteArrayOutputStream()
            finalBitmap.compress(Bitmap.CompressFormat.JPEG, quality, outputStream)
            val bytes = outputStream.toByteArray()
            finalBitmap.recycle()

            val base64 = "data:image/jpeg;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
            Log.i(TAG, "Изображение успешно закодировано в base64 (${bytes.size} байт, ${outWidth}x${outHeight}): $uriString")
            base64
        } catch (e: OutOfMemoryError) {
            Log.e(TAG, "Недостаточно памяти для обработки изображения $uriString", e)
            null
        } catch (e: Exception) {
            Log.e(TAG, "Ошибка при обработке изображения $uriString", e)
            null
        }
    }

    private fun decodeWithImageDecoder(
        context: Context,
        uriString: String,
        maxDimension: Int
    ): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        return try {
            val source = if (uriString.startsWith("content://")) {
                ImageDecoder.createSource(context.contentResolver, Uri.parse(uriString))
            } else {
                val path = if (uriString.startsWith("file://")) Uri.parse(uriString).path.orEmpty() else uriString
                val file = File(path)
                if (!file.exists()) return null
                ImageDecoder.createSource(file)
            }
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                if (w > maxDimension || h > maxDimension) {
                    val ratio = minOf(maxDimension.toFloat() / w, maxDimension.toFloat() / h)
                    decoder.setTargetSize(
                        (w * ratio).toInt().coerceAtLeast(1),
                        (h * ratio).toInt().coerceAtLeast(1)
                    )
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "ImageDecoder не смог открыть $uriString", e)
            null
        }
    }

    /**
     * Копирует изображение во внутренний кэш приложения, чтобы в истории чатов
     * оставалась стабильная локальная копия.
     */
    fun copyToInternalCache(context: Context, sourceUri: Uri): String? {
        return try {
            val dir = File(context.cacheDir, "chat_images").apply { mkdirs() }
            val fileName = "img_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg"
            val targetFile = File(dir, fileName)

            val bytesCopied = openStream(context, sourceUri.toString())?.use { input ->
                targetFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: 0L

            if (bytesCopied > 0L && targetFile.exists() && targetFile.length() > 0L) {
                deleteOwnedTempSource(context, sourceUri)
                targetFile.absolutePath
            } else {
                runCatching { targetFile.delete() }
                sourceUri.toString()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Ошибка копирования в кэш $sourceUri", e)
            sourceUri.toString()
        }
    }

    /**
     * Удаляет исходник, если он из нашего же временного кэша (скриншот или
     * фото с камеры, включая FileProvider content:// URI). Чужие content:// из галереи не трогаем.
     */
    private fun deleteOwnedTempSource(context: Context, sourceUri: Uri) {
        val screenshotsDir = File(context.cacheDir, "screenshots")
        val cameraDir = File(context.cacheDir, "camera")

        when (sourceUri.scheme) {
            "file" -> {
                val path = sourceUri.path ?: return
                val tempRoots = listOf(screenshotsDir.absolutePath, cameraDir.absolutePath)
                if (tempRoots.none { path.startsWith("$it/") }) return
                runCatching { File(path).delete() }
            }
            "content" -> {
                val ownAuthority = "${context.packageName}.fileprovider"
                if (sourceUri.authority != ownAuthority) return
                val segments = sourceUri.pathSegments ?: return
                if (segments.size < 2) return
                val fileName = segments.last().takeIf { it.isNotBlank() && '/' !in it && it != ".." } ?: return
                val targetDir = when (segments.first()) {
                    "camera_photos" -> cameraDir
                    "screenshots" -> screenshotsDir
                    else -> return
                }
                val candidate = File(targetDir, fileName)
                val canonicalDir = runCatching { targetDir.canonicalPath }.getOrNull() ?: return
                val canonicalFile = runCatching { candidate.canonicalPath }.getOrNull() ?: return
                if (canonicalFile.startsWith("$canonicalDir/")) {
                    runCatching { candidate.delete() }
                }
            }
        }
    }

    /**
     * Убирает старые файлы из временных каталогов приложения.
     *
     * Файлы в `chat_images`, на которые ссылаются сохранённые чаты ([protectedPaths]),
     * никогда не удаляются — чистятся только осиротевшие копии и временные снимки.
     */
    fun purgeCacheOlderThan(
        context: Context,
        maxAgeMs: Long = 7L * 24 * 60 * 60 * 1000,
        protectedPaths: Set<String> = emptySet()
    ) {
        val cutoff = System.currentTimeMillis() - maxAgeMs
        val protectedCanonical = protectedPaths.mapTo(HashSet()) { raw ->
            runCatching { File(raw).canonicalPath }.getOrDefault(raw)
        }
        for (dirName in listOf("chat_images", "screenshots", "camera")) {
            val dir = File(context.cacheDir, dirName)
            val files = dir.listFiles() ?: continue
            for (file in files) {
                if (!file.isFile || file.lastModified() >= cutoff) continue
                if (dirName == "chat_images") {
                    val canonical = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
                    if (file.absolutePath in protectedPaths || canonical in protectedCanonical) {
                        continue
                    }
                }
                runCatching { file.delete() }
            }
        }
    }

    private fun getExifRotation(context: Context, uriString: String): Int {
        var input: InputStream? = null
        return try {
            if (!uriString.startsWith("content://")) {
                val filePath = if (uriString.startsWith("file://")) Uri.parse(uriString).path.orEmpty() else uriString
                val file = File(filePath)
                if (file.exists()) {
                    val exif = ExifInterface(file.absolutePath)
                    return when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> 90
                        ExifInterface.ORIENTATION_ROTATE_180 -> 180
                        ExifInterface.ORIENTATION_ROTATE_270 -> 270
                        else -> 0
                    }
                }
            }
            input = context.contentResolver.openInputStream(Uri.parse(uriString)) ?: return 0
            val exif = ExifInterface(input)
            when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        } catch (e: Exception) {
            0
        } finally {
            try { input?.close() } catch (_: Exception) {}
        }
    }
}
