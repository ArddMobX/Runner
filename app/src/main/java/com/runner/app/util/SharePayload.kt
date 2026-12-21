package com.runner.app.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.runner.app.data.SelectedFile
import java.io.File
import java.util.concurrent.atomic.AtomicLong

/**
 * Данные, пришедшие в Runner через системное меню «Поделиться» (`ACTION_SEND` / `ACTION_SEND_MULTIPLE`).
 */
data class SharedIntakePayload(
    val id: Long,
    val text: String = "",
    val imageUris: List<Uri> = emptyList(),
    val files: List<SelectedFile> = emptyList(),
    val rejectedCount: Int = 0
) {
    val isEmpty: Boolean
        get() = text.isBlank() && imageUris.isEmpty() && files.isEmpty() && rejectedCount == 0
}

/**
 * Разбор и безопасное кэширование данных из Android Share-sheet.
 *
 * Временные права на `content://` из чужих приложений (Telegram, Chrome, Галерея)
 * могут истечь после поворота экрана или переключения окна — поэтому файлы и фото
 * сразу копируются во внутренний кэш `cacheDir/shared_intake` с проверкой лимита размера.
 */
object SharePayload {

    private const val MAX_SHARED_IMAGES = 10
    private const val MAX_SHARED_FILES = 5
    private const val MAX_IMAGE_BYTES = 25L * 1024L * 1024L
    private const val EXTRA_HANDLED = "com.runner.app.EXTRA_SHARE_HANDLED"

    private val idGenerator = AtomicLong(1L)

    /**
     * Склеивает `EXTRA_SUBJECT` и `EXTRA_TEXT` (например, заголовок вкладки Chrome + URL),
     * не дублируя заголовок, если он уже входит в основной текст.
     */
    fun composeSharedText(subject: String?, body: String?): String {
        val cleanSubject = subject?.trim().orEmpty()
        val cleanBody = body?.trim().orEmpty()
        return when {
            cleanSubject.isEmpty() -> cleanBody
            cleanBody.isEmpty() -> cleanSubject
            cleanBody.contains(cleanSubject, ignoreCase = true) -> cleanBody
            else -> "$cleanSubject\n$cleanBody"
        }
    }

    /**
     * Аккуратно объединяет уже набранный черновик пользователя с пришедшим через «Поделиться» текстом.
     */
    fun mergeIntoDraft(existingDraft: String, sharedText: String): String {
        val cleanShared = sharedText.trim()
        if (cleanShared.isEmpty()) return existingDraft
        val cleanDraft = existingDraft.trim()
        if (cleanDraft.isEmpty()) return cleanShared
        if (cleanDraft.contains(cleanShared)) return existingDraft
        return "$cleanDraft\n\n$cleanShared"
    }

    /**
     * Извлекает текст, изображения и документы из `ACTION_SEND` / `ACTION_SEND_MULTIPLE`.
     * Помечает intent как обработанный, чтобы поворот экрана не вставил те же данные повторно.
     */
    fun extractFromIntent(context: Context, intent: Intent?): SharedIntakePayload? {
        if (intent == null) return null
        val action = intent.action
        if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) return null
        if (intent.getBooleanExtra(EXTRA_HANDLED, false)) return null

        val sharedText = composeSharedText(
            subject = intent.getStringExtra(Intent.EXTRA_SUBJECT),
            body = intent.getStringExtra(Intent.EXTRA_TEXT)
        )

        val streamUris = extractStreamUris(intent)
        val mimeHint = intent.type.orEmpty().lowercase()

        val images = mutableListOf<Uri>()
        val files = mutableListOf<SelectedFile>()
        var rejected = 0

        for (uri in streamUris) {
            val resolvedMime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: mimeHint
            val meta = DocumentExtractor.readMeta(context, uri)
            val displayName = meta?.name?.takeIf { it.isNotBlank() } ?: guessName(uri, resolvedMime)
            val isImage = ImageUtils.isImageFile(displayName, resolvedMime) || resolvedMime.startsWith("image/")

            if (isImage) {
                if (images.size >= MAX_SHARED_IMAGES) {
                    rejected++
                    continue
                }
                val cached = copyToShareCache(context, uri, displayName, MAX_IMAGE_BYTES)
                if (cached != null) {
                    images += Uri.fromFile(cached)
                } else {
                    rejected++
                }
            } else {
                if (files.size >= MAX_SHARED_FILES) {
                    rejected++
                    continue
                }
                val sizeOk = meta == null || meta.sizeBytes <= DocumentExtractor.MAX_FILE_BYTES
                if (!sizeOk || !DocumentExtractor.isSupported(displayName, resolvedMime)) {
                    rejected++
                    continue
                }
                val cached = copyToShareCache(context, uri, displayName, DocumentExtractor.MAX_FILE_BYTES)
                if (cached != null) {
                    files += SelectedFile(
                        uri = Uri.fromFile(cached),
                        name = displayName,
                        mime = resolvedMime,
                        sizeBytes = cached.length()
                    )
                } else {
                    rejected++
                }
            }
        }

        intent.putExtra(EXTRA_HANDLED, true)
        val payload = SharedIntakePayload(
            id = idGenerator.getAndIncrement(),
            text = sharedText,
            imageUris = images,
            files = files,
            rejectedCount = rejected
        )
        return if (payload.isEmpty) null else payload
    }

    private fun extractStreamUris(intent: Intent): List<Uri> {
        val result = LinkedHashSet<Uri>()
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val single = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
                }
                if (single != null) result.add(single)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val multiple = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                }
                if (multiple != null) result.addAll(multiple)
            }
        }
        // Некоторые приложения кладут URI только в ClipData.
        val clip = intent.clipData
        if (clip != null) {
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i)?.uri?.let { result.add(it) }
            }
        }
        return result.toList()
    }

    private fun copyToShareCache(
        context: Context,
        uri: Uri,
        displayName: String,
        maxBytes: Long
    ): File? {
        val safeName = displayName
            .replace(Regex("""[^\p{L}\p{N}._-]"""), "_")
            .takeLast(80)
            .ifBlank { "shared_file" }
        val dir = File(context.cacheDir, "shared_intake").apply { mkdirs() }
        pruneOldCacheFiles(dir)
        val target = File(dir, "${System.currentTimeMillis()}_${idGenerator.getAndIncrement()}_$safeName")
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output ->
                    val buf = ByteArray(8192)
                    var total = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > maxBytes) {
                            target.delete()
                            return null
                        }
                        output.write(buf, 0, n)
                    }
                }
            } ?: return null
            if (target.exists() && target.length() > 0L) target else {
                target.delete()
                null
            }
        } catch (_: Exception) {
            target.delete()
            null
        }
    }

    private fun pruneOldCacheFiles(dir: File) {
        val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        dir.listFiles()?.forEach { file ->
            if (file.isFile && file.lastModified() < cutoff) {
                runCatching { file.delete() }
            }
        }
    }

    private fun guessName(uri: Uri, mime: String): String {
        val last = uri.lastPathSegment?.substringAfterLast('/')?.trim().orEmpty()
        if (last.contains('.') && last.length <= 100) return last
        val ext = when {
            mime.contains("png") -> "png"
            mime.contains("webp") -> "webp"
            mime.contains("gif") -> "gif"
            mime.startsWith("image/") -> "jpg"
            mime.contains("pdf") -> "pdf"
            mime.contains("json") -> "json"
            mime.contains("csv") -> "csv"
            mime.contains("plain") -> "txt"
            else -> "bin"
        }
        return "shared.$ext"
    }
}
