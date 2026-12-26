package com.runner.app.sandbox

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import com.runner.app.ui.components.WebPreviewSource
import com.runner.app.util.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Результат сохранения артефакта из /workspace/output/ в системную папку Загрузки.
 */
sealed interface SaveArtifactOutcome {
    data class Saved(val displayLocation: String) : SaveArtifactOutcome
    data class Error(val message: String) : SaveArtifactOutcome
}

/**
 * Действия пользователя с артефактами Python-песочницы:
 * открытие через FileProvider, шаринг, сохранение в Загрузки/Runner и сборка HTML-превью.
 */
object SandboxArtifactActions {

    private const val MAX_WEB_PREVIEW_CODE_BYTES = 256 * 1024L
    private const val DOWNLOADS_SUBFOLDER = "Runner"

    fun artifactExists(artifact: SandboxArtifact): Boolean =
        artifact.absolutePath.isNotBlank() && File(artifact.absolutePath).isFile

    /**
     * Открывает артефакт в подходящем приложении через FileProvider.
     */
    fun openArtifact(context: Context, artifact: SandboxArtifact) {
        val file = File(artifact.absolutePath)
        if (!file.isFile) {
            Toast.makeText(
                context,
                tr("Файл больше не найден в рабочей области", "File is no longer in the workspace"),
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        try {
            val uri = resolveShareableUri(context, file)
            val mime = effectiveMimeType(artifact)
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(viewIntent)
        } catch (_: Exception) {
            Toast.makeText(
                context,
                tr("Не найдено приложение для открытия этого файла", "No app found to open this file"),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    /**
     * Отправляет артефакт через системное меню «Поделиться».
     */
    fun shareArtifact(context: Context, artifact: SandboxArtifact) {
        val file = File(artifact.absolutePath)
        if (!file.isFile) {
            Toast.makeText(
                context,
                tr("Файл больше не найден в рабочей области", "File is no longer in the workspace"),
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        try {
            val uri = resolveShareableUri(context, file)
            val mime = effectiveMimeType(artifact)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, artifact.name)
                clipData = ClipData.newRawUri(artifact.name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(
                Intent.createChooser(sendIntent, tr("Поделиться файлом", "Share file"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
            Toast.makeText(
                context,
                tr("Не удалось поделиться файлом", "Couldn't share file"),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    /**
     * Копирует артефакт в общедоступную папку Download/Runner/.
     * На Android 10+ использует MediaStore.Downloads без запроса лишних разрешений.
     */
    suspend fun saveToDownloads(
        context: Context,
        artifact: SandboxArtifact
    ): SaveArtifactOutcome = withContext(Dispatchers.IO) {
        val source = File(artifact.absolutePath)
        if (!source.isFile) {
            return@withContext SaveArtifactOutcome.Error(
                tr("Файл больше не найден в рабочей области", "File is no longer in the workspace")
            )
        }
        val safeName = sanitizeExportFileName(artifact.name.ifBlank { source.name })
        val mime = effectiveMimeType(artifact)

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                saveViaMediaStore(context, source, safeName, mime)
            } else {
                saveViaLegacyDownloads(context, source, safeName, mime)
            }
        } catch (e: Exception) {
            SaveArtifactOutcome.Error(
                e.message?.takeIf { it.isNotBlank() }
                    ?: tr("Не удалось сохранить файл", "Failed to save file")
            )
        }
    }

    /**
     * Формирует WebPreviewSource для HTML или SVG файла из /workspace/output/.
     */
    fun buildWebPreviewSource(artifact: SandboxArtifact): WebPreviewSource? {
        if (SandboxArtifactCodec.classify(artifact) != SandboxArtifactKind.WEB_PREVIEW) {
            return null
        }
        val file = File(artifact.absolutePath)
        if (!file.isFile) return null
        val isSvg = artifact.name.endsWith(".svg", ignoreCase = true) ||
            artifact.mimeType.equals("image/svg+xml", ignoreCase = true)
        val rawCode = runCatching {
            if (file.length() <= MAX_WEB_PREVIEW_CODE_BYTES) {
                file.readText(Charsets.UTF_8)
            } else {
                null
            }
        }.getOrNull()
        return WebPreviewSource(
            title = artifact.name,
            filePath = file.absolutePath,
            rawCode = rawCode,
            isSvg = isSvg
        )
    }

    internal fun sanitizeExportFileName(rawName: String): String {
        val base = rawName.trim()
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("[\\u0000-\\u001F<>:\"|?*]"), "_")
            .trim('.')
            .trim()
        return if (base.isBlank()) "artifact.bin" else base.take(120)
    }

    private fun effectiveMimeType(artifact: SandboxArtifact): String =
        artifact.mimeType.trim().ifBlank { SandboxWorkspaceManager.guessMimeType(artifact.name) }

    private fun resolveShareableUri(context: Context, file: File): Uri {
        val authority = "${context.packageName}.fileprovider"
        return runCatching {
            FileProvider.getUriForFile(context, authority, file)
        }.getOrElse {
            val shareDir = File(context.cacheDir, "chat_files").apply { mkdirs() }
            val safeName = sanitizeExportFileName(file.name)
            val copy = File(shareDir, "${System.currentTimeMillis()}_$safeName")
            file.copyTo(copy, overwrite = true)
            FileProvider.getUriForFile(context, authority, copy)
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveViaMediaStore(
        context: Context,
        source: File,
        safeName: String,
        mime: String
    ): SaveArtifactOutcome {
        val resolver = context.contentResolver
        val relativeDir = "${Environment.DIRECTORY_DOWNLOADS}/$DOWNLOADS_SUBFOLDER"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, safeName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativeDir)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: return SaveArtifactOutcome.Error(
                tr("Не удалось создать файл в Загрузках", "Failed to create file in Downloads")
            )
        try {
            resolver.openOutputStream(uri)?.use { out ->
                source.inputStream().use { input ->
                    input.copyTo(out)
                }
            } ?: throw IllegalStateException("Cannot open output stream for $uri")

            val publish = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(uri, publish, null, null)
            val finalName = queryDisplayName(context, uri) ?: safeName
            return SaveArtifactOutcome.Saved("Download/$DOWNLOADS_SUBFOLDER/$finalName")
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()

    @Suppress("DEPRECATION")
    private fun saveViaLegacyDownloads(
        context: Context,
        source: File,
        safeName: String,
        mime: String
    ): SaveArtifactOutcome {
        val downloadsRoot = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val runnerDir = File(downloadsRoot, DOWNLOADS_SUBFOLDER).apply { mkdirs() }
        val dest = allocateUniqueFile(runnerDir, safeName)
        source.inputStream().use { input ->
            dest.outputStream().use { output ->
                input.copyTo(output)
            }
        }
        runCatching {
            MediaScannerConnection.scanFile(
                context,
                arrayOf(dest.absolutePath),
                arrayOf(mime),
                null
            )
        }
        return SaveArtifactOutcome.Saved("Download/$DOWNLOADS_SUBFOLDER/${dest.name}")
    }

    private fun allocateUniqueFile(dir: File, safeName: String): File {
        var candidate = File(dir, safeName)
        if (!candidate.exists()) return candidate
        val dot = safeName.lastIndexOf('.')
        val stem = if (dot > 0) safeName.substring(0, dot) else safeName
        val ext = if (dot > 0) safeName.substring(dot) else ""
        var counter = 2
        while (candidate.exists() && counter <= 999) {
            candidate = File(dir, "${stem}_$counter$ext")
            counter++
        }
        return candidate
    }
}
