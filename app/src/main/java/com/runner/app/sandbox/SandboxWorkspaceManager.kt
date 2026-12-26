package com.runner.app.sandbox

import android.content.Context
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale

/**
 * Управляет изолированными рабочими папками сессий (/workspace) внутри filesDir/python_sandbox/.
 *
 * Структура сессии:
 * - input/  : вложения пользователя из чата (только чтение для скриптов по соглашению);
 * - work/   : текущая рабочая папка скрипта (cwd) и временные расчеты;
 * - output/ : итоговые файлы (графики PNG, Excel, PDF, HTML, ZIP), из которых формируются карточки;
 * - tmp/    : TMPDIR и кеш matplotlib (MPLCONFIGDIR).
 */
class SandboxWorkspaceManager(
    private val baseDir: File
) {
    constructor(context: Context) : this(File(context.filesDir, "python_sandbox/workspaces"))

    fun workspaceForSession(rawSessionId: String): SandboxWorkspaceLayout {
        val sessionId = sanitizeSessionId(rawSessionId)
        val rootDir = File(baseDir, sessionId)
        val inputDir = File(rootDir, "input")
        val workDir = File(rootDir, "work")
        val outputDir = File(rootDir, "output")
        val tmpDir = File(rootDir, "tmp")

        rootDir.mkdirs()
        inputDir.mkdirs()
        workDir.mkdirs()
        outputDir.mkdirs()
        tmpDir.mkdirs()

        return SandboxWorkspaceLayout(
            sessionId = sessionId,
            rootDir = rootDir,
            inputDir = inputDir,
            workDir = workDir,
            outputDir = outputDir,
            tmpDir = tmpDir
        )
    }

    /**
     * Безопасно разрешает относительный путь внутри корня конкретной сессии.
     * Блокирует "..", NUL-байты, абсолютные пути и переходы по симлинкам наружу.
     */
    fun resolveSafePath(workspace: SandboxWorkspaceLayout, relativePath: String): File {
        if (relativePath.contains('\u0000')) {
            throw IOException("Invalid NUL byte in workspace path")
        }
        val normalized = relativePath.replace('\\', '/').trim()
        if (normalized.isEmpty()) {
            throw IOException("Workspace path must not be empty")
        }
        if (normalized.startsWith("/")) {
            throw IOException("Absolute paths are not allowed; use paths relative to workspace")
        }
        val segments = normalized.split('/').filter { it.isNotEmpty() && it != "." }
        if (segments.isEmpty()) {
            throw IOException("Workspace path resolves to root")
        }
        for (segment in segments) {
            if (segment == "..") {
                throw IOException("Path traversal outside workspace is blocked: $relativePath")
            }
        }
        val canonicalRoot = workspace.rootDir.canonicalFile
        val target = File(canonicalRoot, segments.joinToString("/"))
        val canonicalTarget = target.canonicalFile
        val rootPath = canonicalRoot.toPath()
        val targetPath = canonicalTarget.toPath()
        if (!targetPath.startsWith(rootPath) || targetPath == rootPath) {
            throw IOException("Resolved path escapes workspace root: $relativePath")
        }
        return canonicalTarget
    }

    /**
     * Снимает снимок регулярных файлов в output/ (относительный путь -> (размер, время изменения))
     * для последующего определения созданных или обновленных артефактов.
     */
    fun snapshotOutput(workspace: SandboxWorkspaceLayout): Map<String, Pair<Long, Long>> {
        val outDir = workspace.outputDir
        if (!outDir.isDirectory) return emptyMap()
        val outRootPath = outDir.canonicalFile.toPath()
        val result = LinkedHashMap<String, Pair<Long, Long>>()
        walkRegularFiles(outRootPath) { filePath ->
            val rel = outRootPath.relativize(filePath).toString().replace('\\', '/')
            val size = runCatching { Files.size(filePath) }.getOrDefault(0L)
            val mtime = runCatching { Files.getLastModifiedTime(filePath).toMillis() }.getOrDefault(0L)
            result[rel] = size to mtime
        }
        return result
    }

    /**
     * Возвращает список артефактов в output/, созданных или измененных по сравнению со снимком [before].
     */
    fun diffOutput(
        workspace: SandboxWorkspaceLayout,
        before: Map<String, Pair<Long, Long>>
    ): List<SandboxArtifact> {
        val outDir = workspace.outputDir
        if (!outDir.isDirectory) return emptyList()
        val outRootPath = outDir.canonicalFile.toPath()
        val after = snapshotOutput(workspace)
        val artifacts = mutableListOf<SandboxArtifact>()
        for ((rel, meta) in after) {
            val prev = before[rel]
            if (prev == null || prev.first != meta.first || prev.second != meta.second) {
                val file = outRootPath.resolve(rel).toFile()
                artifacts.add(
                    SandboxArtifact(
                        relativePath = "output/$rel",
                        absolutePath = file.absolutePath,
                        name = file.name,
                        sizeBytes = meta.first,
                        lastModifiedMs = meta.second,
                        mimeType = guessMimeType(file.name)
                    )
                )
            }
        }
        return artifacts.sortedBy { it.relativePath }
    }

    fun listArtifacts(workspace: SandboxWorkspaceLayout): List<SandboxArtifact> {
        val outDir = workspace.outputDir
        if (!outDir.isDirectory) return emptyList()
        val outRootPath = outDir.canonicalFile.toPath()
        val artifacts = mutableListOf<SandboxArtifact>()
        walkRegularFiles(outRootPath) { filePath ->
            val rel = outRootPath.relativize(filePath).toString().replace('\\', '/')
            val file = filePath.toFile()
            val size = runCatching { Files.size(filePath) }.getOrDefault(0L)
            val mtime = runCatching { Files.getLastModifiedTime(filePath).toMillis() }.getOrDefault(0L)
            artifacts.add(
                SandboxArtifact(
                    relativePath = "output/$rel",
                    absolutePath = file.absolutePath,
                    name = file.name,
                    sizeBytes = size,
                    lastModifiedMs = mtime,
                    mimeType = guessMimeType(file.name)
                )
            )
        }
        return artifacts.sortedBy { it.relativePath }
    }

    fun listSessionIds(): List<String> {
        if (!baseDir.isDirectory) return emptyList()
        return baseDir.listFiles()
            ?.filter { it.isDirectory && !Files.isSymbolicLink(it.toPath()) }
            ?.map { it.name }
            ?.sorted()
            .orEmpty()
    }

    fun totalStorageBytes(): Long {
        if (!baseDir.isDirectory) return 0L
        var total = 0L
        walkRegularFiles(baseDir.toPath()) { path ->
            total += runCatching { Files.size(path) }.getOrDefault(0L)
        }
        return total
    }

    fun clearSession(rawSessionId: String) {
        val sessionId = sanitizeSessionId(rawSessionId)
        deleteTreeSafely(File(baseDir, sessionId))
    }

    fun clearAllWorkspaces() {
        deleteTreeSafely(baseDir)
    }

    private fun walkRegularFiles(root: Path, visitor: (Path) -> Unit) {
        if (!Files.exists(root) || Files.isSymbolicLink(root)) return
        val stack = ArrayDeque<Path>()
        stack.add(root)
        while (stack.isNotEmpty()) {
            val current = stack.removeLast()
            if (Files.isSymbolicLink(current)) continue
            if (Files.isDirectory(current)) {
                try {
                    Files.list(current).use { stream ->
                        stream.forEach { stack.add(it) }
                    }
                } catch (_: Exception) {
                    // Пропускаем недоступные каталоги
                }
            } else if (Files.isRegularFile(current)) {
                visitor(current)
            }
        }
    }

    companion object {
        private val INVALID_SESSION_CHARS = Regex("[^A-Za-z0-9_-]")

        fun sanitizeSessionId(raw: String): String {
            val cleaned = INVALID_SESSION_CHARS.replace(raw.trim(), "_")
                .trim('_')
                .take(64)
            return cleaned.ifEmpty { "default" }
        }

        fun guessMimeType(fileName: String): String {
            val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
            return when (ext) {
                "png" -> "image/png"
                "jpg", "jpeg" -> "image/jpeg"
                "webp" -> "image/webp"
                "svg" -> "image/svg+xml"
                "pdf" -> "application/pdf"
                "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                "csv" -> "text/csv"
                "json" -> "application/json"
                "html", "htm" -> "text/html"
                "txt", "md", "log", "py", "yaml", "yml", "xml" -> "text/plain"
                "zip" -> "application/zip"
                else -> "application/octet-stream"
            }
        }

        fun deleteTreeSafely(root: File) {
            val rootPath = root.toPath()
            if (!Files.exists(rootPath) && !Files.isSymbolicLink(rootPath)) return
            deletePathRecursive(rootPath)
        }

        private fun deletePathRecursive(path: Path) {
            if (Files.isSymbolicLink(path)) {
                Files.deleteIfExists(path)
                return
            }
            if (Files.isDirectory(path)) {
                path.toFile().setWritable(true)
                val children = try {
                    Files.list(path).use { stream ->
                        val list = mutableListOf<Path>()
                        stream.forEach { list.add(it) }
                        list
                    }
                } catch (_: Exception) {
                    emptyList()
                }
                for (child in children) {
                    deletePathRecursive(child)
                }
            } else {
                path.toFile().setWritable(true)
            }
            Files.deleteIfExists(path)
        }
    }
}
