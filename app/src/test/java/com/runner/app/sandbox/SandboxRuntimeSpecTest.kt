package com.runner.app.sandbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class SandboxRuntimeSpecTest {

    @Test
    fun detectFromElfHeader_identifiesAllSupportedMachines() {
        fun makeElf(machine: Int, elfClass: Int = 2, data: Int = 1): ByteArray {
            val buf = ByteArray(20)
            buf[0] = 0x7F
            buf[1] = 'E'.code.toByte()
            buf[2] = 'L'.code.toByte()
            buf[3] = 'F'.code.toByte()
            buf[4] = elfClass.toByte()
            buf[5] = data.toByte()
            buf[18] = (machine and 0xFF).toByte()
            buf[19] = ((machine shr 8) and 0xFF).toByte()
            return buf
        }

        assertEquals(SandboxArch.AARCH64, SandboxArch.detectFromElfHeader(makeElf(0x00B7)))
        assertEquals(SandboxArch.X86_64, SandboxArch.detectFromElfHeader(makeElf(0x003E)))
        assertEquals(SandboxArch.ARMV7, SandboxArch.detectFromElfHeader(makeElf(0x0028, elfClass = 1)))
        assertNull(SandboxArch.detectFromElfHeader(makeElf(0x9999)))
        assertNull(SandboxArch.detectFromElfHeader(ByteArray(10)))
        assertNull(SandboxArch.detectFromElfHeader("not an elf header 12345".toByteArray()))
    }

    @Test
    fun alpineReleaseSpec_hasValidChecksumsAndHttpsMirrors() {
        val hexRegex = Regex("^[0-9a-f]{64}$")
        for (arch in SandboxArch.values()) {
            val spec = AlpineReleaseSpec.forArch(arch)
            assertEquals(arch, spec.arch)
            assertTrue("Expected valid SHA-256 for $arch", hexRegex.matches(spec.sha256))
            assertTrue("Expected >1MB size for $arch", spec.expectedSizeBytes > 1_000_000L)
            assertTrue("Expected at least 2 mirrors for $arch", spec.mirrorUrls.size >= 2)
            assertTrue(spec.mirrorUrls.all { it.startsWith("https://") && it.endsWith(spec.fileName) })
        }
    }

    @Test
    fun bundledJniLibs_existMatchArchAndRespect16KbAlignment() {
        val jniLibsDir = locateJniLibsDir()
        assertNotNull("Could not locate app/src/main/jniLibs", jniLibsDir)
        val root = jniLibsDir!!

        val requiredFiles = listOf(
            "libproot.so",
            "libproot-loader.so",
            "libtalloc.so",
            "libandroid-shmem.so"
        )

        for (arch in SandboxArch.values()) {
            val abiDir = File(root, arch.androidAbi)
            assertTrue("Missing ABI dir: ${abiDir.absolutePath}", abiDir.isDirectory)

            for (fileName in requiredFiles) {
                val bin = File(abiDir, fileName)
                assertTrue("Missing native binary: ${bin.absolutePath}", bin.isFile && bin.length() > 1024)
                val bytes = bin.readBytes()

                // Verify ELF magic and architecture match for proot/libs
                val detected = SandboxArch.detectFromElfHeader(bytes)
                assertEquals("Arch mismatch for ${arch.androidAbi}/$fileName", arch, detected)

                // Verify 64-bit ABIs have 16 KB (0x4000) PT_LOAD alignment for Android 15/16
                if (arch == SandboxArch.AARCH64 || arch == SandboxArch.X86_64) {
                    val alignments = readElf64PtLoadAlignments(bytes)
                    assertTrue("No PT_LOAD segments in ${arch.androidAbi}/$fileName", alignments.isNotEmpty())
                    for (align in alignments) {
                        assertTrue(
                            "PT_LOAD align $align < 16384 in ${arch.androidAbi}/$fileName",
                            align >= 0x4000L
                        )
                    }
                }

                // Verify Termux RUNPATH and versioned SONAME libtalloc.so.2 were patched out in .dynstr
                // (use trailing NUL so "/.../usr/libexec/proot/loader" in .rodata does not false-match ".../usr/lib").
                val ascii = String(bytes, Charsets.ISO_8859_1)
                assertFalse(
                    "Unpatched Termux RUNPATH found in ${arch.androidAbi}/$fileName",
                    ascii.contains("/data/data/com.termux/files/usr/lib\u0000")
                )
                assertFalse(
                    "Unpatched libtalloc.so.2 found in ${arch.androidAbi}/$fileName",
                    ascii.contains("libtalloc.so.2\u0000")
                )
                if (fileName == "libproot.so") {
                    assertTrue(
                        "Missing \$ORIGIN RUNPATH in ${arch.androidAbi}/$fileName",
                        ascii.contains("\$ORIGIN\u0000")
                    )
                    assertTrue(
                        "Missing libtalloc.so NEEDED in ${arch.androidAbi}/$fileName",
                        ascii.contains("libtalloc.so\u0000")
                    )
                }
            }
        }
    }

    private fun locateJniLibsDir(): File? {
        val candidates = listOf(
            File("src/main/jniLibs"),
            File("app/src/main/jniLibs")
        )
        return candidates.firstOrNull { it.isDirectory }
    }

    private fun readElf64PtLoadAlignments(elf: ByteArray): List<Long> {
        val bb = ByteBuffer.wrap(elf).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(2, elf[4].toInt()) // ELFCLASS64
        val phoff = bb.getLong(32).toInt()
        val phentsize = bb.getShort(54).toInt() and 0xFFFF
        val phnum = bb.getShort(56).toInt() and 0xFFFF
        val result = mutableListOf<Long>()
        for (i in 0 until phnum) {
            val off = phoff + i * phentsize
            val pType = bb.getInt(off)
            if (pType == 1) { // PT_LOAD
                val pAlign = bb.getLong(off + 48)
                result.add(pAlign)
            }
        }
        return result
    }
}
