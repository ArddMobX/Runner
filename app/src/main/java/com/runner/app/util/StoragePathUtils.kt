package com.runner.app.util

import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import java.io.File

object StoragePathUtils {

    /**
     * Преобразует DocumentTree Uri из системного SAF-пикера в абсолютный путь файловой системы.
     *
     * Поддерживает форматы docId:
     * - `primary:...` — основная память (`/storage/emulated/0/...`)
     * - `home:...` — папка «Документы» (`/storage/emulated/0/Documents/...`)
     * - `raw:...` — уже готовый абсолютный путь (`/storage/...`)
     * - `<volumeId>:...` — внешняя SD-карта (`/storage/<volumeId>/...`), если том существует.
     */
    fun uriToStoragePath(uri: Uri): String? {
        return try {
            val treeDocId = DocumentsContract.getTreeDocumentId(uri)
            val extRoot = Environment.getExternalStorageDirectory().canonicalPath
            when {
                treeDocId.startsWith("primary:") -> {
                    val subPath = treeDocId.removePrefix("primary:").trimStart('/')
                    if (subPath.isEmpty()) extRoot else "$extRoot/$subPath"
                }
                treeDocId.startsWith("home:") -> {
                    val subPath = treeDocId.removePrefix("home:").trimStart('/')
                    val docsRoot = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
                        .canonicalPath
                    if (subPath.isEmpty()) docsRoot else "$docsRoot/$subPath"
                }
                treeDocId.startsWith("raw:") -> {
                    val rawPath = treeDocId.removePrefix("raw:").trim()
                    if (rawPath.startsWith("/")) rawPath else null
                }
                treeDocId.contains(":") -> {
                    val parts = treeDocId.split(":", limit = 2)
                    val storageId = parts[0]
                    val subPath = parts.getOrNull(1)?.trimStart('/').orEmpty()
                    val volumeDir = File("/storage/$storageId")
                    if (!volumeDir.exists()) {
                        null
                    } else {
                        val basePath = volumeDir.canonicalPath
                        if (subPath.isEmpty()) basePath else "$basePath/$subPath"
                    }
                }
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Возвращает короткое имя папки для компактного отображения в UI без полного длинного пути.
     */
    fun getFolderDisplayName(path: String): String {
        if (path.isBlank()) return "Вся память"
        val trimmed = path.trimEnd('/', '\\')
        val name = trimmed.substringAfterLast('/').substringAfterLast('\\')
        return if (name.isNotBlank()) name else trimmed
    }
}
