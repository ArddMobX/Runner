package com.runner.app.ui.components

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Environment
import android.view.textclassifier.TextClassifier
import com.runner.app.util.PluralUtils
import com.runner.app.util.tr
import java.io.File

enum class LiveHintKind {
    CLIPBOARD_URL,
    DOWNLOAD_FILES
}

data class LiveEmptyHint(
    val kind: LiveHintKind,
    val title: String,
    val prompt: String
)

object ContextualSuggestions {

    private const val MIN_DOWNLOAD_FILES_FOR_HINT = 3
    private val HTTP_URL_REGEX = Regex("""https?://[^\s<>()\[\]"']+""", RegexOption.IGNORE_CASE)
    private val TRAILING_URL_PUNCTUATION = setOf('.', ',', ';', ':', '!', '?', ')', ']', '»', '"', '\'')

    /**
     * Извлекает первый валидный http/https URL из произвольного текста,
     * аккуратно обрезая закрывающую пунктуацию в конце предложения.
     */
    fun extractFirstHttpUrl(text: String): String? {
        if (text.isBlank()) return null
        val match = HTTP_URL_REGEX.find(text)?.value ?: return null
        var cleaned = match
        while (cleaned.isNotEmpty() && cleaned.last() in TRAILING_URL_PUNCTUATION) {
            cleaned = cleaned.dropLast(1)
        }
        val afterScheme = cleaned.substringAfter("://", "")
        val host = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        val validHost = host.contains('.') || host.equals("localhost", ignoreCase = true) || host.startsWith("localhost:")
        return if (validHost && host.length >= 4) cleaned else null
    }

    fun formatDownloadHintTitle(fileCount: Int): String = tr(
        "Разобрать Download (${PluralUtils.files(fileCount)})",
        "Organize Downloads ($fileCount ${if (fileCount == 1) "file" else "files"})"
    )

    fun buildClipboardUrlPrompt(url: String): String = tr(
        "Разбери и кратко перескажи страницу по ссылке: $url",
        "Analyze and summarize the page at this link: $url"
    )

    /**
     * Определяет, лежит ли в буфере обмена ссылка.
     *
     * На Android 12+ (API 31+) читаем только метаданные [ClipboardManager.getPrimaryClipDescription]
     * и результат системной классификации [TextClassifier.TYPE_URL] — это НЕ вызывает системный
     * тост «Runner вставил данные из буфера обмена» при простом открытии пустого чата.
     * Само содержимое буфера читается лишь в момент явного тапа по чипу в [resolveClipboardUrlPrompt].
     */
    fun detectClipboardUrlHint(context: Context): LiveEmptyHint? {
        return try {
            val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return null
            if (!manager.hasPrimaryClip()) return null

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val desc = manager.primaryClipDescription ?: return null
                val isUrl = desc.classificationStatus == ClipDescription.CLASSIFICATION_COMPLETE &&
                        desc.getConfidenceScore(TextClassifier.TYPE_URL) >= 0.5f
                if (isUrl) {
                    LiveEmptyHint(
                        kind = LiveHintKind.CLIPBOARD_URL,
                        title = tr("Разобрать ссылку из буфера", "Summarize clipboard link"),
                        prompt = ""
                    )
                } else {
                    null
                }
            } else {
                val clip = manager.primaryClip ?: return null
                if (clip.itemCount <= 0) return null
                val raw = clip.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                val url = extractFirstHttpUrl(raw) ?: return null
                LiveEmptyHint(
                    kind = LiveHintKind.CLIPBOARD_URL,
                    title = tr("Разобрать ссылку из буфера", "Summarize clipboard link"),
                    prompt = buildClipboardUrlPrompt(url)
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Вызывается только после явного нажатия пользователя на живой чип ссылки из буфера.
     */
    fun resolveClipboardUrlPrompt(context: Context, fallbackPrompt: String = ""): String {
        val freshUrl = try {
            val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clip = manager?.primaryClip
            if (clip != null && clip.itemCount > 0) {
                val raw = clip.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                extractFirstHttpUrl(raw)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
        return when {
            freshUrl != null -> buildClipboardUrlPrompt(freshUrl)
            fallbackPrompt.isNotBlank() -> fallbackPrompt
            else -> tr(
                "Прочитай буфер обмена и разбери его содержимое",
                "Read my clipboard and summarize its contents"
            )
        }
    }

    /**
     * Считает нескрытые файлы в папке Download, если выдано разрешение на хранилище.
     * Вызывать на фоновом потоке (Dispatchers.IO).
     */
    fun detectDownloadFilesHint(
        hasStoragePermission: Boolean,
        downloadDir: File? = null
    ): LiveEmptyHint? {
        if (!hasStoragePermission) return null
        val dir = downloadDir ?: resolveDefaultDownloadDir()
        if (!dir.isDirectory || !dir.canRead()) return null
        val count = try {
            dir.listFiles()?.count { !it.name.startsWith(".") } ?: 0
        } catch (_: Exception) {
            0
        }
        if (count < MIN_DOWNLOAD_FILES_FOR_HINT) return null
        return LiveEmptyHint(
            kind = LiveHintKind.DOWNLOAD_FILES,
            title = formatDownloadHintTitle(count),
            prompt = tr(
                "Разбери папку Download (${PluralUtils.files(count)}): покажи сводку по типам и предложи, что рассортировать или удалить",
                "Inspect my Downloads folder ($count ${if (count == 1) "file" else "files"}): summarize files by type and suggest what to organize or delete"
            )
        )
    }

    fun collectLiveEmptyHints(
        context: Context,
        hasStoragePermission: Boolean
    ): List<LiveEmptyHint> {
        val hints = mutableListOf<LiveEmptyHint>()
        detectClipboardUrlHint(context)?.let { hints += it }
        detectDownloadFilesHint(hasStoragePermission)?.let { hints += it }
        return hints
    }

    @Suppress("DEPRECATION")
    private fun resolveDefaultDownloadDir(): File {
        return try {
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        } catch (_: Exception) {
            File("/storage/emulated/0/Download")
        }
    }
}
