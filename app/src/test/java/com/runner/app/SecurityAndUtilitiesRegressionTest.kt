package com.runner.app

import com.runner.app.tools.TermuxBridge
import com.runner.app.tools.ToolDispatcher
import com.runner.app.tools.WebPageParser
import com.runner.app.util.ImageUtils
import com.runner.app.util.UrlSanitizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

/**
 * Регрессионные тесты безопасности и утилит, закрывающие баги этапов 1–5:
 * SSRF (CGNAT, IPv4-mapped/NAT64/6to4/Teredo), санитизация URL и ключей,
 * парсинг версий Termux F-Droid/beta и классификация рискованных Live-действий.
 */
class SecurityAndUtilitiesRegressionTest {

    @Test
    fun ssrfBlocksLoopbackPrivateCgnatAndTunneledAddresses() {
        val blockedIps = listOf(
            "127.0.0.1",
            "10.0.0.1",
            "172.16.0.1",
            "192.168.1.10",
            "169.254.169.254",
            "100.64.0.1",
            "100.100.100.100",
            "::1",
            "fe80::1",
            "fc00::1",
            "::ffff:127.0.0.1",
            "::ffff:10.0.0.1",
            "::ffff:100.64.0.1",
            "64:ff9b::127.0.0.1",
            "2002:7f00:0001::1",
            "2001:0000:4136:e378::1"
        )
        for (ip in blockedIps) {
            val addr = InetAddress.getByName(ip)
            assertTrue("Expected $ip to be treated as private/internal", WebPageParser.isPrivateAddress(addr))
        }
    }

    @Test
    fun ssrfAllowsPublicInternetAddresses() {
        val publicIps = listOf(
            "1.1.1.1",
            "8.8.8.8",
            "93.184.216.34",
            "2606:4700:4700::1111"
        )
        for (ip in publicIps) {
            val addr = InetAddress.getByName(ip)
            assertFalse("Expected $ip to be public", WebPageParser.isPrivateAddress(addr))
        }
    }

    @Test
    fun urlSanitizerAddsSchemeAndStripsInvisibleUnicode() {
        assertEquals("https://api.openai.com/v1", UrlSanitizer.sanitizeBaseUrl("api.openai.com/v1/"))
        assertEquals(
            "https://api.example.com/v1",
            UrlSanitizer.sanitizeBaseUrl("\uFEFFhttps:\\api.example.com/v1/\\\u200B")
        )
        assertEquals(
            "sk-clean-key-123",
            UrlSanitizer.sanitizeHeaderValue("\uFEFF\u200B sk-clean-key-123\u00A0")
        )
    }

    @Test
    fun termuxVersionCheckAcceptsFdroidAndBetaSuffixes() {
        assertTrue(TermuxBridge.supportsResultCallback("0.118+fdroid"))
        assertTrue(TermuxBridge.supportsResultCallback("0.118-beta.1"))
        assertTrue(TermuxBridge.supportsResultCallback("0.109"))
        assertTrue(TermuxBridge.supportsResultCallback("1.0.0"))
        assertFalse(TermuxBridge.supportsResultCallback("0.108"))
        assertFalse(TermuxBridge.supportsResultCallback("0.108+fdroid"))
    }

    @Test
    fun liveRiskyActionDetectsPaymentsPermissionsAndDeletion() {
        assertTrue(ToolDispatcher.isRiskyAction("Оплатить 1500 ₽"))
        assertTrue(ToolDispatcher.isRiskyAction("Разрешить доступ"))
        assertTrue(ToolDispatcher.isRiskyAction("Подтвердить перевод"))
        assertTrue(ToolDispatcher.isRiskyAction("Delete account"))
        assertTrue(ToolDispatcher.isRiskyAction("Buy now"))
        assertFalse(ToolDispatcher.isRiskyAction("Поиск"))
        assertFalse(ToolDispatcher.isRiskyAction("Назад"))
    }

    @Test
    fun imageFileDetectionMatchesCommonFormatsAndMimeTypes() {
        assertTrue(ImageUtils.isImageFile("IMG_2026.HEIC", ""))
        assertTrue(ImageUtils.isImageFile("screenshot.png", "image/png"))
        assertTrue(ImageUtils.isImageFile("photo.webp", "application/octet-stream"))
        assertTrue(ImageUtils.isImageFile("unnamed", "image/jpeg"))
        assertFalse(ImageUtils.isImageFile("report.pdf", "application/pdf"))
        assertFalse(ImageUtils.isImageFile("notes.txt", "text/plain"))
    }
}
