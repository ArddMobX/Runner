package com.runner.app.sandbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.zip.GZIPOutputStream

class TarGzExtractorTest {

    @Test
    fun extract_preservesRegularFilesExecutableBitsSymlinksAndHardlinks() {
        val tempRoot = Files.createTempDirectory("runner_tar_test_").toFile()
        try {
            val tarGz = buildTarGz(
                listOf(
                    TarTestEntry.Dir("./bin/", mode = 0x1ED), // 0755
                    TarTestEntry.Dir("./var/empty/", mode = 0x16D), // 0555 read-only dir
                    TarTestEntry.Regular("./bin/busybox", "BUSYBOX_BIN".toByteArray(), mode = 0x1ED),
                    TarTestEntry.Symlink("./bin/sh", "/bin/busybox"),
                    TarTestEntry.Regular("./etc/alpine-release", "3.25.1\n".toByteArray(), mode = 0x1A4),
                    TarTestEntry.Hardlink("./etc/release-copy", "./etc/alpine-release")
                )
            )

            val dest = File(tempRoot, "rootfs")
            val stats = TarGzExtractor.extractStream(ByteArrayInputStream(tarGz), dest)

            assertEquals(2, stats.directories)
            assertEquals(2, stats.regularFiles)
            assertEquals(1, stats.symlinks)
            assertEquals(1, stats.hardlinksCopied)

            val busybox = File(dest, "bin/busybox")
            assertTrue(busybox.isFile)
            assertTrue("busybox should retain execute bit", busybox.canExecute())
            assertEquals("BUSYBOX_BIN", busybox.readText())

            val shLink = File(dest, "bin/sh").toPath()
            assertTrue(Files.isSymbolicLink(shLink))
            assertEquals("/bin/busybox", Files.readSymbolicLink(shLink).toString())

            val hardlinkCopy = File(dest, "etc/release-copy")
            assertTrue(hardlinkCopy.isFile)
            assertEquals("3.25.1\n", hardlinkCopy.readText())

            // Size computation should count regular files without following absolute symlink
            val expectedBytes = "BUSYBOX_BIN".length.toLong() + "3.25.1\n".length.toLong() * 2
            assertEquals(expectedBytes, TarGzExtractor.computeTreeSizeBytes(dest))

            // Safe deletion must remove read-only dirs and symlinks without touching targets
            TarGzExtractor.deleteTreeSafely(dest)
            assertFalse(dest.exists())
        } finally {
            TarGzExtractor.deleteTreeSafely(tempRoot)
        }
    }

    @Test
    fun extract_supportsGnuLongNameAndPaxHeaders() {
        val tempRoot = Files.createTempDirectory("runner_tar_long_").toFile()
        try {
            val longPath = "usr/share/" + "a".repeat(60) + "/" + "b".repeat(60) + "/file.txt"
            val paxPath = "opt/pax/" + "c".repeat(110) + ".txt"
            val tarGz = buildTarGz(
                listOf(
                    TarTestEntry.GnuLongName(longPath),
                    TarTestEntry.Regular("placeholder", "gnu-ok".toByteArray(), mode = 0x1A4),
                    TarTestEntry.Pax(mapOf("path" to paxPath)),
                    TarTestEntry.Regular("pax-placeholder", "pax-ok".toByteArray(), mode = 0x1A4)
                )
            )
            val dest = File(tempRoot, "rootfs")
            TarGzExtractor.extractStream(ByteArrayInputStream(tarGz), dest)

            assertEquals("gnu-ok", File(dest, longPath).readText())
            assertEquals("pax-ok", File(dest, paxPath).readText())
        } finally {
            TarGzExtractor.deleteTreeSafely(tempRoot)
        }
    }

    @Test
    fun extract_rejectsTarSlipPathTraversal() {
        val tempRoot = Files.createTempDirectory("runner_tar_slip_").toFile()
        try {
            val dest = File(tempRoot, "rootfs")
            val evilTar = buildTarGz(
                listOf(
                    TarTestEntry.Regular("../escaped.txt", "boom".toByteArray(), mode = 0x1A4)
                )
            )
            try {
                TarGzExtractor.extractStream(ByteArrayInputStream(evilTar), dest)
                fail("Expected IOException for path traversal")
            } catch (_: IOException) {
                // Expected
            }
            assertFalse(File(tempRoot, "escaped.txt").exists())
        } finally {
            TarGzExtractor.deleteTreeSafely(tempRoot)
        }
    }

    private sealed class TarTestEntry {
        data class Dir(val name: String, val mode: Int) : TarTestEntry()
        data class Regular(val name: String, val content: ByteArray, val mode: Int) : TarTestEntry()
        data class Symlink(val name: String, val target: String) : TarTestEntry()
        data class Hardlink(val name: String, val target: String) : TarTestEntry()
        data class GnuLongName(val longName: String) : TarTestEntry()
        data class Pax(val attrs: Map<String, String>) : TarTestEntry()
    }

    private fun buildTarGz(entries: List<TarTestEntry>): ByteArray {
        val tarOut = ByteArrayOutputStream()
        for (entry in entries) {
            when (entry) {
                is TarTestEntry.Dir -> writeHeader(tarOut, entry.name, entry.mode, 0L, '5', "")
                is TarTestEntry.Regular -> {
                    writeHeader(tarOut, entry.name, entry.mode, entry.content.size.toLong(), '0', "")
                    writePayload(tarOut, entry.content)
                }
                is TarTestEntry.Symlink -> writeHeader(tarOut, entry.name, 0x1FF, 0L, '2', entry.target)
                is TarTestEntry.Hardlink -> writeHeader(tarOut, entry.name, 0x1A4, 0L, '1', entry.target)
                is TarTestEntry.GnuLongName -> {
                    val data = (entry.longName + "\u0000").toByteArray(StandardCharsets.UTF_8)
                    writeHeader(tarOut, "././@LongLink", 0x1A4, data.size.toLong(), 'L', "")
                    writePayload(tarOut, data)
                }
                is TarTestEntry.Pax -> {
                    val sb = StringBuilder()
                    for ((k, v) in entry.attrs) {
                        val body = " $k=$v\n"
                        var len = body.toByteArray(StandardCharsets.UTF_8).size + 1
                        while ("$len$body".toByteArray(StandardCharsets.UTF_8).size != len) {
                            len = "$len$body".toByteArray(StandardCharsets.UTF_8).size
                        }
                        sb.append(len).append(body)
                    }
                    val data = sb.toString().toByteArray(StandardCharsets.UTF_8)
                    writeHeader(tarOut, "PaxHeaders.0/entry", 0x1A4, data.size.toLong(), 'x', "")
                    writePayload(tarOut, data)
                }
            }
        }
        // Two 512-byte zero blocks terminate the archive
        tarOut.write(ByteArray(1024))

        val gzOut = ByteArrayOutputStream()
        GZIPOutputStream(gzOut).use { it.write(tarOut.toByteArray()) }
        return gzOut.toByteArray()
    }

    private fun writeHeader(
        out: ByteArrayOutputStream,
        name: String,
        mode: Int,
        size: Long,
        typeFlag: Char,
        linkName: String
    ) {
        val hdr = ByteArray(512)
        putAscii(hdr, 0, 100, name)
        putOctal(hdr, 100, 8, mode.toLong())
        putOctal(hdr, 108, 8, 0L)
        putOctal(hdr, 116, 8, 0L)
        putOctal(hdr, 124, 12, size)
        putOctal(hdr, 136, 12, 1700000000L)
        for (i in 148 until 156) hdr[i] = ' '.code.toByte()
        hdr[156] = typeFlag.code.toByte()
        putAscii(hdr, 157, 100, linkName)
        putAscii(hdr, 257, 6, "ustar")
        putAscii(hdr, 263, 2, "00")
        var sum = 0
        for (b in hdr) sum += (b.toInt() and 0xFF)
        putOctal(hdr, 148, 7, sum.toLong())
        hdr[155] = ' '.code.toByte()
        out.write(hdr)
    }

    private fun writePayload(out: ByteArrayOutputStream, data: ByteArray) {
        out.write(data)
        val rem = data.size % 512
        if (rem != 0) {
            out.write(ByteArray(512 - rem))
        }
    }

    private fun putAscii(buf: ByteArray, offset: Int, maxLen: Int, value: String) {
        val bytes = value.toByteArray(StandardCharsets.UTF_8)
        val len = minOf(bytes.size, maxLen)
        System.arraycopy(bytes, 0, buf, offset, len)
    }

    private fun putOctal(buf: ByteArray, offset: Int, len: Int, value: Long) {
        val formatted = java.lang.Long.toOctalString(value).padStart(len - 1, '0')
        val bytes = formatted.toByteArray(StandardCharsets.US_ASCII)
        System.arraycopy(bytes, 0, buf, offset, minOf(bytes.size, len - 1))
        buf[offset + len - 1] = 0
    }
}
