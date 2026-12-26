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

    data class StagedInputFile(
        val relativePath: String,
        val name: String,
        val sizeBytes: Long,
        val mimeType: String
    )

    data class WorkspaceFileEntry(
        val section: String,
        val relativePath: String,
        val name: String,
        val sizeBytes: Long,
        val mimeType: String,
        val absolutePath: String = "",
        val lastModifiedMs: Long = 0L
    ) {
        fun toSandboxArtifact(): SandboxArtifact = SandboxArtifact(
            relativePath = relativePath,
            absolutePath = absolutePath,
            name = name,
            sizeBytes = sizeBytes,
            lastModifiedMs = lastModifiedMs,
            mimeType = mimeType
        )
    }

    /**
     * Снимок файлов рабочей области /workspace одной сессии для мини-проводника.
     */
    data class WorkspaceSessionSnapshot(
        val sessionId: String,
        val outputFiles: List<WorkspaceFileEntry> = emptyList(),
        val inputFiles: List<WorkspaceFileEntry> = emptyList(),
        val workFiles: List<WorkspaceFileEntry> = emptyList()
    ) {
        val allFiles: List<WorkspaceFileEntry>
            get() = outputFiles + inputFiles + workFiles

        val totalFiles: Int
            get() = outputFiles.size + inputFiles.size + workFiles.size

        val totalBytes: Long
            get() = outputFiles.sumOf { it.sizeBytes } +
                inputFiles.sumOf { it.sizeBytes } +
                workFiles.sumOf { it.sizeBytes }
    }

    sealed class ReadFileOutcome {
        data class Text(
            val relativePath: String,
            val content: String,
            val totalChars: Int,
            val truncated: Boolean,
            val sizeBytes: Long
        ) : ReadFileOutcome()

        data class Binary(
            val relativePath: String,
            val sizeBytes: Long,
            val mimeType: String
        ) : ReadFileOutcome()

        data class Error(val message: String) : ReadFileOutcome()
    }

    sealed class WriteFileOutcome {
        data class Written(
            val relativePath: String,
            val sizeBytes: Long,
            val appended: Boolean
        ) : WriteFileOutcome()

        data class Error(val message: String) : WriteFileOutcome()
    }

    /**
     * Копирует локальный файл вложения пользователя в /workspace/input/ с защитой от
     * коллизий имен и ограничением размера.
     */
    fun stageLocalFile(
        workspace: SandboxWorkspaceLayout,
        sourceFile: File,
        preferredName: String,
        maxFileBytes: Long = MAX_STAGED_FILE_BYTES
    ): StagedInputFile? {
        if (!sourceFile.isFile || !sourceFile.canRead()) return null
        val size = sourceFile.length()
        if (size <= 0L || size > maxFileBytes) return null
        val safeName = sanitizeFileName(preferredName.ifBlank { sourceFile.name })
        val target = resolveUniqueInputFile(workspace.inputDir, safeName, sourceFile)
        if (!target.exists()) {
            sourceFile.inputStream().use { input ->
                target.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 16 * 1024)
                }
            }
        }
        return StagedInputFile(
            relativePath = "input/${target.name}",
            name = target.name,
            sizeBytes = target.length(),
            mimeType = guessMimeType(target.name)
        )
    }

    /**
     * Копирует поток вложения (например, из content:// URI) в /workspace/input/ с лимитом размера.
     */
    fun stageStream(
        workspace: SandboxWorkspaceLayout,
        inputStream: java.io.InputStream,
        preferredName: String,
        maxFileBytes: Long = MAX_STAGED_FILE_BYTES
    ): StagedInputFile? {
        val safeName = sanitizeFileName(preferredName)
        val tempFile = File(workspace.tmpDir, "stage_${System.nanoTime()}.part")
        try {
            var total = 0L
            val buf = ByteArray(16 * 1024)
            tempFile.outputStream().use { out ->
                while (true) {
                    val n = inputStream.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > maxFileBytes) {
                        return null
                    }
                    out.write(buf, 0, n)
                }
            }
            if (total <= 0L) return null
            val target = resolveUniqueInputFile(workspace.inputDir, safeName, tempFile)
            if (!target.exists()) {
                if (!tempFile.renameTo(target)) {
                    tempFile.copyTo(target, overwrite = true)
                }
            }
            return StagedInputFile(
                relativePath = "input/${target.name}",
                name = target.name,
                sizeBytes = target.length(),
                mimeType = guessMimeType(target.name)
            )
        } finally {
            if (tempFile.exists()) {
                tempFile.delete()
            }
        }
    }

    /**
     * Безопасно читает текстовый файл внутри /workspace (input/, work/, output/).
     */
    fun readTextFile(
        workspace: SandboxWorkspaceLayout,
        relativePath: String,
        maxChars: Int = DEFAULT_READ_MAX_CHARS
    ): ReadFileOutcome {
        val target = try {
            resolveSafePath(workspace, relativePath)
        } catch (e: IOException) {
            return ReadFileOutcome.Error(e.message ?: "Invalid workspace path")
        }
        if (!target.exists()) {
            return ReadFileOutcome.Error("File not found in workspace: $relativePath")
        }
        if (target.isDirectory) {
            return ReadFileOutcome.Error("Path is a directory, use sandbox_list_files: $relativePath")
        }
        val relNormalized = workspace.rootDir.canonicalFile.toPath()
            .relativize(target.canonicalFile.toPath())
            .toString()
            .replace('\\', '/')
        val sizeBytes = target.length()
        if (looksBinary(target)) {
            return ReadFileOutcome.Binary(
                relativePath = relNormalized,
                sizeBytes = sizeBytes,
                mimeType = guessMimeType(target.name)
            )
        }
        val limit = maxChars.coerceIn(512, MAX_READ_CHARS)
        val sb = StringBuilder()
        var totalChars = 0
        var truncated = false
        target.bufferedReader(Charsets.UTF_8).use { reader ->
            val buf = CharArray(4096)
            while (true) {
                val n = reader.read(buf)
                if (n < 0) break
                totalChars += n
                val remaining = limit - sb.length
                if (remaining > 0) {
                    val take = minOf(n, remaining)
                    sb.append(buf, 0, take)
                    if (take < n) truncated = true
                } else {
                    truncated = true
                }
            }
        }
        return ReadFileOutcome.Text(
            relativePath = relNormalized,
            content = sb.toString(),
            totalChars = totalChars,
            truncated = truncated,
            sizeBytes = sizeBytes
        )
    }

    /**
     * Безопасно записывает текстовый файл в work/ или output/.
     * Папка input/ защищена от записи (в ней лежат исходные вложения пользователя),
     * а пути без префикса автоматически кладутся в work/.
     */
    fun writeTextFile(
        workspace: SandboxWorkspaceLayout,
        relativePath: String,
        content: String,
        append: Boolean = false,
        maxBytes: Int = MAX_WRITE_BYTES
    ): WriteFileOutcome {
        val rawBytes = content.toByteArray(Charsets.UTF_8)
        if (rawBytes.size > maxBytes) {
            return WriteFileOutcome.Error(
                "Content size (${rawBytes.size} bytes) exceeds sandbox_write_file limit ($maxBytes bytes)"
            )
        }
        val clean = relativePath.replace('\\', '/').trim()
        if (clean.isEmpty() || clean.startsWith("/") || clean.contains('\u0000')) {
            return WriteFileOutcome.Error("Use a relative path under work/ or output/ (for example, work/script.py or output/report.html)")
        }
        val firstSegment = clean.substringBefore('/')
        if (firstSegment == "input" || firstSegment == "tmp") {
            return WriteFileOutcome.Error("Directory '$firstSegment/' is read-only for sandbox_write_file; write to work/ or output/")
        }
        val effectiveRel = if (firstSegment == "work" || firstSegment == "output") {
            clean
        } else {
            "work/$clean"
        }
        val target = try {
            resolveSafePath(workspace, effectiveRel)
        } catch (e: IOException) {
            return WriteFileOutcome.Error(e.message ?: "Invalid workspace path")
        }
        val parent = target.parentFile
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            return WriteFileOutcome.Error("Failed to create parent directory for $effectiveRel")
        }
        if (target.isDirectory) {
            return WriteFileOutcome.Error("Cannot overwrite directory: $effectiveRel")
        }
        try {
            if (append && target.exists()) {
                if (target.length() + rawBytes.size > maxBytes) {
                    return WriteFileOutcome.Error("Resulting file size exceeds $maxBytes bytes limit")
                }
                target.appendBytes(rawBytes)
            } else {
                target.writeBytes(rawBytes)
            }
        } catch (e: Exception) {
            return WriteFileOutcome.Error("Write failed: ${e.message}")
        }
        val relNormalized = workspace.rootDir.canonicalFile.toPath()
            .relativize(target.canonicalFile.toPath())
            .toString()
            .replace('\\', '/')
        return WriteFileOutcome.Written(
            relativePath = relNormalized,
            sizeBytes = target.length(),
            appended = append
        )
    }

    /**
     * Список файлов в /workspace по секциям input, work, output (без служебной tmp).
     */
    fun listWorkspaceFiles(
        workspace: SandboxWorkspaceLayout,
        subdir: String = "all",
        limit: Int = 100
    ): List<WorkspaceFileEntry> {
        val sections = when (subdir.trim().lowercase(Locale.US)) {
            "input" -> listOf("input" to workspace.inputDir)
            "work" -> listOf("work" to workspace.workDir)
            "output" -> listOf("output" to workspace.outputDir)
            else -> listOf(
                "input" to workspace.inputDir,
                "work" to workspace.workDir,
                "output" to workspace.outputDir
            )
        }
        val entries = mutableListOf<WorkspaceFileEntry>()
        val maxItems = limit.coerceIn(1, 300)
        for ((sectionName, dir) in sections) {
            if (!dir.isDirectory) continue
            val sectionRoot = dir.canonicalFile.toPath()
            val sectionFiles = mutableListOf<WorkspaceFileEntry>()
            walkRegularFiles(sectionRoot) { path ->
                val rel = sectionRoot.relativize(path).toString().replace('\\', '/')
                val file = path.toFile()
                val size = runCatching { Files.size(path) }.getOrDefault(0L)
                sectionFiles.add(
                    WorkspaceFileEntry(
                        section = sectionName,
                        relativePath = "$sectionName/$rel",
                        name = file.name,
                        sizeBytes = size,
                        mimeType = guessMimeType(file.name),
                        absolutePath = file.absolutePath,
                        lastModifiedMs = file.lastModified()
                    )
                )
            }
            sectionFiles.sortBy { it.relativePath }
            for (item in sectionFiles) {
                if (entries.size >= maxItems) return entries
                entries.add(item)
            }
        }
        return entries
    }

    /**
     * Немутирующий снимок /workspace для сессии: если папки еще нет, ничего не создает на диске.
     * Файлы output/ сортируются по свежести (новые сверху), input/ и work/ по имени.
     */
    fun inspectSessionWorkspace(rawSessionId: String, limitPerSection: Int = 200): WorkspaceSessionSnapshot {
        val sessionId = sanitizeSessionId(rawSessionId)
        val rootDir = File(baseDir, sessionId)
        if (!rootDir.isDirectory) {
            return WorkspaceSessionSnapshot(sessionId = sessionId)
        }
        val layout = SandboxWorkspaceLayout(
            sessionId = sessionId,
            rootDir = rootDir,
            inputDir = File(rootDir, "input"),
            workDir = File(rootDir, "work"),
            outputDir = File(rootDir, "output"),
            tmpDir = File(rootDir, "tmp")
        )
        val output = listWorkspaceFiles(layout, subdir = "output", limit = limitPerSection)
            .sortedWith(compareByDescending<WorkspaceFileEntry> { it.lastModifiedMs }.thenBy { it.relativePath })
        val input = listWorkspaceFiles(layout, subdir = "input", limit = limitPerSection)
        val work = listWorkspaceFiles(layout, subdir = "work", limit = limitPerSection)
        return WorkspaceSessionSnapshot(
            sessionId = sessionId,
            outputFiles = output,
            inputFiles = input,
            workFiles = work
        )
    }

    /**
     * Быстрый подсчет файлов в /workspace сессии (input + work + output) без создания папок.
     */
    fun countSessionFiles(rawSessionId: String): Int =
        inspectSessionWorkspace(rawSessionId).totalFiles

    /**
     * Безопасно удаляет один регулярный файл внутри input/, work/ или output/ и подчищает пустые подпапки.
     */
    fun deleteWorkspaceFile(workspace: SandboxWorkspaceLayout, relativePath: String): Boolean {
        val normalized = relativePath.replace('\\', '/').trim().trimStart('/')
        val section = normalized.substringBefore('/', "")
        val sectionRoot = when (section) {
            "input" -> workspace.inputDir
            "work" -> workspace.workDir
            "output" -> workspace.outputDir
            else -> return false
        }
        val target = runCatching { resolveSafePath(workspace, normalized) }.getOrNull() ?: return false
        val canonicalSection = sectionRoot.canonicalFile
        if (!target.isFile) return false
        if (!target.canonicalFile.toPath().startsWith(canonicalSection.toPath())) return false
        val deleted = target.delete()
        if (deleted) {
            var parent = target.parentFile?.canonicalFile
            while (parent != null && parent != canonicalSection && parent.toPath().startsWith(canonicalSection.toPath())) {
                val children = parent.listFiles()
                if (children == null || children.isNotEmpty()) break
                if (!parent.delete()) break
                parent = parent.parentFile?.canonicalFile
            }
        }
        return deleted
    }

    /**
     * Очищает содержимое одной секции (input, work или output), сохраняя саму папку секции.
     */
    fun clearWorkspaceSection(workspace: SandboxWorkspaceLayout, section: String): Int {
        val dir = when (section.trim().lowercase(Locale.US)) {
            "input" -> workspace.inputDir
            "work" -> workspace.workDir
            "output" -> workspace.outputDir
            else -> return 0
        }
        if (!dir.isDirectory) return 0
        var removed = 0
        dir.listFiles()?.forEach { child ->
            if (child.isFile) {
                if (child.delete()) removed++
            } else if (child.isDirectory) {
                removed += countRegularFilesRecursive(child)
                child.deleteRecursively()
            }
        }
        return removed
    }

    private fun countRegularFilesRecursive(dir: File): Int {
        var count = 0
        dir.listFiles()?.forEach { child ->
            count += if (child.isDirectory) countRegularFilesRecursive(child) else 1
        }
        return count
    }

    private fun resolveUniqueInputFile(inputDir: File, safeName: String, sourceFile: File): File {
        val dot = safeName.lastIndexOf('.')
        val stem = if (dot > 0) safeName.substring(0, dot) else safeName
        val ext = if (dot > 0) safeName.substring(dot) else ""

        var candidate = File(inputDir, safeName)
        var suffix = 2
        while (candidate.exists()) {
            if (candidate.isFile && filesIdentical(candidate, sourceFile)) {
                return candidate
            }
            candidate = File(inputDir, "${stem}_${suffix}$ext")
            suffix++
            if (suffix > 99) break
        }
        return candidate
    }

    private fun filesIdentical(a: File, b: File): Boolean {
        if (a.length() != b.length()) return false
        val len = a.length()
        if (len > 4 * 1024 * 1024L) {
            // Для крупных файлов сверяем размер + первые/последние 4 КБ.
            return sampleHeadTailEqual(a, b)
        }
        a.inputStream().buffered().use { ia ->
            b.inputStream().buffered().use { ib ->
                val ba = ByteArray(8192)
                val bb = ByteArray(8192)
                while (true) {
                    val na = ia.read(ba)
                    val nb = ib.read(bb)
                    if (na != nb) return false
                    if (na < 0) return true
                    for (i in 0 until na) {
                        if (ba[i] != bb[i]) return false
                    }
                }
            }
        }
    }

    private fun sampleHeadTailEqual(a: File, b: File): Boolean {
        val sample = 4096
        val headA = ByteArray(sample)
        val headB = ByteArray(sample)
        val tailA = ByteArray(sample)
        val tailB = ByteArray(sample)
        java.io.RandomAccessFile(a, "r").use { ra ->
            ra.readFully(headA)
            ra.seek((a.length() - sample).coerceAtLeast(0L))
            ra.readFully(tailA)
        }
        java.io.RandomAccessFile(b, "r").use { rb ->
            rb.readFully(headB)
            rb.seek((b.length() - sample).coerceAtLeast(0L))
            rb.readFully(tailB)
        }
        return headA.contentEquals(headB) && tailA.contentEquals(tailB)
    }

    private fun looksBinary(file: File): Boolean {
        val probeSize = minOf(file.length(), 4096L).toInt()
        if (probeSize <= 0) return false
        val buf = ByteArray(probeSize)
        val read = file.inputStream().use { it.read(buf) }
        if (read <= 0) return false
        for (i in 0 until read) {
            if (buf[i] == 0.toByte()) return true
        }
        return false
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
        const val MAX_STAGED_FILE_BYTES = 25L * 1024L * 1024L
        const val DEFAULT_READ_MAX_CHARS = 16_000
        const val MAX_READ_CHARS = 64_000
        const val MAX_WRITE_BYTES = 512 * 1024

        private val INVALID_SESSION_CHARS = Regex("[^A-Za-z0-9_-]")
        private val INVALID_FILENAME_CHARS = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")

        fun sanitizeSessionId(raw: String): String {
            val cleaned = INVALID_SESSION_CHARS.replace(raw.trim(), "_")
                .trim('_')
                .take(64)
            return cleaned.ifEmpty { "default" }
        }

        fun sanitizeFileName(raw: String): String {
            val base = raw.replace('\\', '/').substringAfterLast('/').trim()
            val cleaned = INVALID_FILENAME_CHARS.replace(base, "_")
                .replace("..", "_")
                .trim('.', ' ')
            if (cleaned.isEmpty()) return "file.bin"
            if (cleaned.length <= 80) return cleaned
            val dot = cleaned.lastIndexOf('.')
            return if (dot > 0 && cleaned.length - dot <= 12) {
                val ext = cleaned.substring(dot)
                cleaned.substring(0, 80 - ext.length) + ext
            } else {
                cleaned.take(80)
            }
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
