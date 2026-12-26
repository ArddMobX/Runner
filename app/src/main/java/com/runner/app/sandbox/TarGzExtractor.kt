package com.runner.app.sandbox

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.attribute.PosixFilePermission
import java.util.zip.GZIPInputStream

/**
 * Минимальный распаковщик POSIX/USTAR/GNU/PAX .tar.gz без внешних зависимостей.
 *
 * Особенности для Android:
 * - сохраняет точные цели символических ссылок (например, /bin/busybox), чтобы PRoot
 *   разрешал их внутри гостевого корня;
 * - защищен от Tar-Slip (выхода за пределы destDir через ".." или переходы по ссылкам);
 * - заменяет hardlink копией целевого файла, так как SELinux на Android запрещает link();
 * - пропускает узлы устройств (char/block/fifo), недоступные без root;
 * - оставляет владельцу права rwx на каталоги и rw на файлы, чтобы удаление среды
 *   всегда проходило без ошибок прав доступа.
 */
object TarGzExtractor {

    private const val TAR_BLOCK_SIZE = 512

    data class ExtractStats(
        val directories: Int,
        val regularFiles: Int,
        val symlinks: Int,
        val hardlinksCopied: Int,
        val skippedSpecial: Int
    ) {
        val totalEntries: Int
            get() = directories + regularFiles + symlinks + hardlinksCopied
    }

    fun extract(
        archiveFile: File,
        destDir: File,
        onEntryExtracted: (Int) -> Unit = {}
    ): ExtractStats {
        FileInputStream(archiveFile).use { fis ->
            return extractStream(BufferedInputStream(fis, 32 * 1024), destDir, onEntryExtracted)
        }
    }

    fun extractStream(
        gzipStream: InputStream,
        destDir: File,
        onEntryExtracted: (Int) -> Unit = {}
    ): ExtractStats {
        if (!destDir.exists() && !destDir.mkdirs()) {
            throw IOException("Failed to create target directory: ${destDir.absolutePath}")
        }
        val canonicalRoot = destDir.canonicalFile
        val rootPath = canonicalRoot.toPath()

        var directories = 0
        var regularFiles = 0
        var symlinks = 0
        var hardlinksCopied = 0
        var skippedSpecial = 0
        var extractedCount = 0

        var pendingLongName: String? = null
        var pendingLongLink: String? = null
        var globalPaxHeaders: Map<String, String> = emptyMap()
        var pendingPaxHeaders: Map<String, String>? = null

        val header = ByteArray(TAR_BLOCK_SIZE)
        val deferredHardlinks = mutableListOf<Pair<String, String>>()

        GZIPInputStream(gzipStream, 32 * 1024).use { tarIn ->
            var zeroBlocks = 0
            while (true) {
                val readOk = readFullyOrEof(tarIn, header)
                if (!readOk) break
                if (isZeroBlock(header)) {
                    zeroBlocks++
                    if (zeroBlocks >= 2) break
                    continue
                }
                zeroBlocks = 0

                val typeFlag = header[156].toInt().toChar()
                val rawName = parseUstarName(header)
                val rawLinkName = parseNullTerminatedString(header, 157, 100)
                val rawMode = parseNumericField(header, 100, 8).toInt()
                val rawSize = parseNumericField(header, 124, 12)

                // GNU LongName ('L') / LongLink ('K')
                if (typeFlag == 'L' || typeFlag == 'K') {
                    val textBytes = readExactBytes(tarIn, rawSize)
                    skipTarPadding(tarIn, rawSize)
                    val decoded = decodeTrimmedNull(textBytes)
                    if (typeFlag == 'L') {
                        pendingLongName = decoded
                    } else {
                        pendingLongLink = decoded
                    }
                    continue
                }

                // PAX extended headers ('x' for next entry, 'g' global)
                if (typeFlag == 'x' || typeFlag == 'g') {
                    val paxBytes = readExactBytes(tarIn, rawSize)
                    skipTarPadding(tarIn, rawSize)
                    val parsed = parsePaxHeaders(paxBytes)
                    if (typeFlag == 'g') {
                        globalPaxHeaders = globalPaxHeaders + parsed
                    } else {
                        pendingPaxHeaders = parsed
                    }
                    continue
                }

                val mergedPax = if (pendingPaxHeaders != null) {
                    globalPaxHeaders + pendingPaxHeaders!!
                } else {
                    globalPaxHeaders
                }
                val entryName = pendingLongName ?: mergedPax["path"] ?: rawName
                val linkTarget = pendingLongLink ?: mergedPax["linkpath"] ?: rawLinkName
                val entrySize = mergedPax["size"]?.toLongOrNull() ?: rawSize

                pendingLongName = null
                pendingLongLink = null
                pendingPaxHeaders = null

                val normalized = normalizeEntryPath(entryName)
                if (normalized == null) {
                    // Корень "." или пустая запись: просто пропускаем тело.
                    skipBytesExact(tarIn, entrySize)
                    skipTarPadding(tarIn, entrySize)
                    continue
                }

                val targetPath = resolveSafePath(rootPath, normalized)

                when (typeFlag) {
                    '5' -> {
                        ensureParentDirsSafe(rootPath, targetPath)
                        if (Files.isSymbolicLink(targetPath)) {
                            Files.deleteIfExists(targetPath)
                        }
                        Files.createDirectories(targetPath)
                        applySafePermissions(targetPath, rawMode, isDirectory = true)
                        skipBytesExact(tarIn, entrySize)
                        skipTarPadding(tarIn, entrySize)
                        directories++
                        extractedCount++
                        onEntryExtracted(extractedCount)
                    }

                    '0', '\u0000' -> {
                        ensureParentDirsSafe(rootPath, targetPath)
                        if (Files.isSymbolicLink(targetPath) || Files.isRegularFile(targetPath)) {
                            Files.deleteIfExists(targetPath)
                        }
                        copyExactToFile(tarIn, targetPath.toFile(), entrySize)
                        skipTarPadding(tarIn, entrySize)
                        applySafePermissions(targetPath, rawMode, isDirectory = false)
                        regularFiles++
                        extractedCount++
                        onEntryExtracted(extractedCount)
                    }

                    '2' -> {
                        ensureParentDirsSafe(rootPath, targetPath)
                        if (Files.exists(targetPath) || Files.isSymbolicLink(targetPath)) {
                            deleteTreeSafely(targetPath.toFile())
                        }
                        if (linkTarget.isEmpty()) {
                            throw IOException("Empty symlink target for $normalized")
                        }
                        Files.createSymbolicLink(targetPath, Paths.get(linkTarget))
                        skipBytesExact(tarIn, entrySize)
                        skipTarPadding(tarIn, entrySize)
                        symlinks++
                        extractedCount++
                        onEntryExtracted(extractedCount)
                    }

                    '1' -> {
                        val normalizedLink = normalizeEntryPath(linkTarget)
                            ?: throw IOException("Invalid hardlink target '$linkTarget' for '$normalized'")
                        deferredHardlinks.add(normalized to normalizedLink)
                        skipBytesExact(tarIn, entrySize)
                        skipTarPadding(tarIn, entrySize)
                    }

                    else -> {
                        // Узлы устройств ('3', '4', '6') и неизвестные служебные записи.
                        skipBytesExact(tarIn, entrySize)
                        skipTarPadding(tarIn, entrySize)
                        skippedSpecial++
                    }
                }
            }
        }

        // Android SELinux запрещает hardlink: безопасно копируем целевой файл внутрь rootfs.
        for ((destRel, srcRel) in deferredHardlinks) {
            val dst = resolveSafePath(rootPath, destRel)
            val src = resolveSafePath(rootPath, srcRel)
            ensureParentDirsSafe(rootPath, dst)
            if (Files.exists(src) && !Files.isSymbolicLink(src) && Files.isRegularFile(src)) {
                Files.deleteIfExists(dst)
                Files.copy(src, dst)
                hardlinksCopied++
                extractedCount++
                onEntryExtracted(extractedCount)
            }
        }

        return ExtractStats(
            directories = directories,
            regularFiles = regularFiles,
            symlinks = symlinks,
            hardlinksCopied = hardlinksCopied,
            skippedSpecial = skippedSpecial
        )
    }

    /**
     * Нормализует относительный путь записи tar и отклоняет любые попытки выхода
     * за пределы rootfs ("..", NUL-байты). Для корневой записи "." возвращает null.
     */
    internal fun normalizeEntryPath(rawPath: String): String? {
        if (rawPath.contains('\u0000')) {
            throw IOException("Invalid NUL byte in tar entry path")
        }
        val cleaned = rawPath.replace('\\', '/').trimStart('/')
        val segments = cleaned.split('/').filter { it.isNotEmpty() && it != "." }
        if (segments.isEmpty()) return null
        for (segment in segments) {
            if (segment == "..") {
                throw IOException("Path traversal detected in tar entry: $rawPath")
            }
        }
        return segments.joinToString("/")
    }

    /**
     * Безопасно удаляет каталог, не переходя по символическим ссылкам (включая
     * абсолютные ссылки Alpine вроде /usr/bin/env -> /bin/busybox) и восстанавливая
     * право записи на защищенные каталоги вроде /var/empty.
     */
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

    /**
     * Считает фактический объем файлов в каталоге, не переходя по символическим ссылкам.
     */
    fun computeTreeSizeBytes(root: File): Long {
        val rootPath = root.toPath()
        if (!Files.exists(rootPath) || Files.isSymbolicLink(rootPath)) return 0L
        var total = 0L
        val stack = ArrayDeque<Path>()
        stack.add(rootPath)
        while (stack.isNotEmpty()) {
            val current = stack.removeLast()
            if (Files.isSymbolicLink(current)) continue
            if (Files.isDirectory(current)) {
                try {
                    Files.list(current).use { stream ->
                        stream.forEach { stack.add(it) }
                    }
                } catch (_: Exception) {
                    // Игнорируем недоступные подкаталоги
                }
            } else if (Files.isRegularFile(current)) {
                total += try {
                    Files.size(current)
                } catch (_: Exception) {
                    0L
                }
            }
        }
        return total
    }

    private fun resolveSafePath(rootPath: Path, relativeNormalized: String): Path {
        val resolved = rootPath.resolve(relativeNormalized).normalize()
        if (!resolved.startsWith(rootPath) || resolved == rootPath) {
            throw IOException("Tar entry escapes destination root: $relativeNormalized")
        }
        return resolved
    }

    private fun ensureParentDirsSafe(rootPath: Path, targetPath: Path) {
        val parent = targetPath.parent ?: return
        val relParent = rootPath.relativize(parent)
        var current = rootPath
        for (i in 0 until relParent.nameCount) {
            val part = relParent.getName(i).toString()
            if (part.isEmpty() || part == ".") continue
            current = current.resolve(part)
            if (Files.isSymbolicLink(current)) {
                throw IOException("Refusing to traverse symlink parent during extract: $current")
            }
            if (!Files.exists(current)) {
                Files.createDirectory(current)
            }
        }
    }

    private fun applySafePermissions(path: Path, rawMode: Int, isDirectory: Boolean) {
        val mode = rawMode and 0x1FF // только rwxrwxrwx, без suid/sgid/sticky
        val safeMode = if (isDirectory) {
            mode or 0x1C0 // минимум u=rwx (0700), чтобы всегда можно было читать/удалять
        } else {
            mode or 0x180 // минимум u=rw (0600), сохраняя x-бит для бинарников
        }
        val perms = mutableSetOf<PosixFilePermission>()
        if ((safeMode and 0x100) != 0) perms.add(PosixFilePermission.OWNER_READ)
        if ((safeMode and 0x080) != 0) perms.add(PosixFilePermission.OWNER_WRITE)
        if ((safeMode and 0x040) != 0) perms.add(PosixFilePermission.OWNER_EXECUTE)
        if ((safeMode and 0x020) != 0) perms.add(PosixFilePermission.GROUP_READ)
        if ((safeMode and 0x010) != 0) perms.add(PosixFilePermission.GROUP_WRITE)
        if ((safeMode and 0x008) != 0) perms.add(PosixFilePermission.GROUP_EXECUTE)
        if ((safeMode and 0x004) != 0) perms.add(PosixFilePermission.OTHERS_READ)
        if ((safeMode and 0x002) != 0) perms.add(PosixFilePermission.OTHERS_WRITE)
        if ((safeMode and 0x001) != 0) perms.add(PosixFilePermission.OTHERS_EXECUTE)

        try {
            Files.setPosixFilePermissions(path, perms)
        } catch (_: Exception) {
            val file = path.toFile()
            file.setReadable(true, false)
            file.setWritable(true, true)
            if ((safeMode and 0x049) != 0) {
                file.setExecutable(true, false)
            }
        }
    }

    private fun parseUstarName(header: ByteArray): String {
        val name = parseNullTerminatedString(header, 0, 100)
        val prefix = parseNullTerminatedString(header, 345, 155)
        return if (prefix.isNotEmpty()) "$prefix/$name" else name
    }

    private fun parseNullTerminatedString(buf: ByteArray, offset: Int, maxLen: Int): String {
        var end = offset
        val limit = (offset + maxLen).coerceAtMost(buf.size)
        while (end < limit && buf[end] != 0.toByte()) {
            end++
        }
        return String(buf, offset, end - offset, StandardCharsets.UTF_8)
    }

    internal fun parseNumericField(buf: ByteArray, offset: Int, length: Int): Long {
        if (length <= 0) return 0L
        val first = buf[offset].toInt() and 0xFF
        // GNU base-256 (старший бит выставлен)
        if ((first and 0x80) != 0) {
            var value = (first and 0x7F).toLong()
            for (i in 1 until length) {
                value = (value shl 8) or (buf[offset + i].toInt() and 0xFF).toLong()
            }
            return value
        }
        var result = 0L
        var started = false
        for (i in 0 until length) {
            val b = buf[offset + i].toInt() and 0xFF
            if (b == 0) break
            if (b == ' '.code) {
                if (started) break else continue
            }
            if (b in '0'.code..'7'.code) {
                started = true
                result = (result shl 3) + (b - '0'.code)
            }
        }
        return result
    }

    internal fun parsePaxHeaders(bytes: ByteArray): Map<String, String> {
        val map = mutableMapOf<String, String>()
        var pos = 0
        while (pos < bytes.size) {
            var space = pos
            while (space < bytes.size && bytes[space] != ' '.code.toByte()) {
                space++
            }
            if (space >= bytes.size) break
            val recLen = String(bytes, pos, space - pos, StandardCharsets.UTF_8).toIntOrNull() ?: break
            if (recLen <= 0 || pos + recLen > bytes.size) break
            val contentStart = space + 1
            val contentEnd = (pos + recLen - 1).coerceAtLeast(contentStart)
            val record = String(bytes, contentStart, contentEnd - contentStart, StandardCharsets.UTF_8)
            val eq = record.indexOf('=')
            if (eq > 0) {
                map[record.substring(0, eq)] = record.substring(eq + 1)
            }
            pos += recLen
        }
        return map
    }

    private fun decodeTrimmedNull(bytes: ByteArray): String {
        var len = bytes.size
        while (len > 0 && bytes[len - 1] == 0.toByte()) {
            len--
        }
        return String(bytes, 0, len, StandardCharsets.UTF_8)
    }

    private fun isZeroBlock(block: ByteArray): Boolean {
        for (b in block) {
            if (b != 0.toByte()) return false
        }
        return true
    }

    private fun readFullyOrEof(input: InputStream, buffer: ByteArray): Boolean {
        var offset = 0
        while (offset < buffer.size) {
            val n = input.read(buffer, offset, buffer.size - offset)
            if (n < 0) {
                return if (offset == 0) false else throw EOFException("Truncated tar header")
            }
            offset += n
        }
        return true
    }

    private fun readExactBytes(input: InputStream, size: Long): ByteArray {
        if (size <= 0L) return ByteArray(0)
        if (size > 4 * 1024 * 1024L) {
            throw IOException("Metadata tar entry too large: $size bytes")
        }
        val out = ByteArrayOutputStream(size.toInt())
        val buf = ByteArray(8192)
        var remaining = size
        while (remaining > 0L) {
            val toRead = minOf(buf.size.toLong(), remaining).toInt()
            val n = input.read(buf, 0, toRead)
            if (n < 0) throw EOFException("Unexpected EOF in tar entry")
            out.write(buf, 0, n)
            remaining -= n
        }
        return out.toByteArray()
    }

    private fun copyExactToFile(input: InputStream, outFile: File, size: Long) {
        FileOutputStream(outFile).use { fos ->
            val buf = ByteArray(16 * 1024)
            var remaining = size
            while (remaining > 0L) {
                val toRead = minOf(buf.size.toLong(), remaining).toInt()
                val n = input.read(buf, 0, toRead)
                if (n < 0) throw EOFException("Unexpected EOF while extracting ${outFile.name}")
                fos.write(buf, 0, n)
                remaining -= n
            }
        }
    }

    private fun skipBytesExact(input: InputStream, count: Long) {
        var remaining = count
        val discard = ByteArray(4096)
        while (remaining > 0L) {
            val toRead = minOf(discard.size.toLong(), remaining).toInt()
            val n = input.read(discard, 0, toRead)
            if (n < 0) throw EOFException("Unexpected EOF while skipping tar payload")
            remaining -= n
        }
    }

    private fun skipTarPadding(input: InputStream, payloadSize: Long) {
        val rem = (payloadSize % TAR_BLOCK_SIZE).toInt()
        if (rem != 0) {
            skipBytesExact(input, (TAR_BLOCK_SIZE - rem).toLong())
        }
    }
}
