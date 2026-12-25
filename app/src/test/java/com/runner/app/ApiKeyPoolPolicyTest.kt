package com.runner.app

import com.runner.app.data.ApiKeyPoolPolicy
import com.runner.app.data.FallbackTrigger
import com.runner.app.data.KeyRotationMode
import com.runner.app.data.ModelInfo
import com.runner.app.data.Provider
import com.runner.app.data.RateLimitStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ApiKeyPoolPolicyTest {

    @Before
    fun setUp() {
        RateLimitStore.clearAllCooldowns()
    }

    @After
    fun tearDown() {
        RateLimitStore.clearAllCooldowns()
    }

    @Test
    fun fingerprintIsDeterministicTrimmedAndDoesNotLeakSecret() {
        val raw = "AIzaSyD-secretKeyExample1234567890"
        val fp1 = ApiKeyPoolPolicy.fingerprint(raw)
        val fp2 = ApiKeyPoolPolicy.fingerprint("  $raw \n")
        val fpOther = ApiKeyPoolPolicy.fingerprint("AIzaSyD-otherKeyExample0987654321")

        assertEquals(12, fp1.length)
        assertEquals(fp1, fp2)
        assertNotEquals(fp1, fpOther)
        assertFalse(fp1.contains("AIza", ignoreCase = true))
        assertFalse(fp1.contains("secret", ignoreCase = true))
        assertEquals("", ApiKeyPoolPolicy.fingerprint("   "))
    }

    @Test
    fun maskKeyHidesMiddleCharactersSafely() {
        assertEquals("", ApiKeyPoolPolicy.maskKey("   "))
        assertEquals("••••", ApiKeyPoolPolicy.maskKey("short"))
        assertEquals("••••", ApiKeyPoolPolicy.maskKey("12345678"))
        assertEquals("sk-…901", ApiKeyPoolPolicy.maskKey("sk-123456901"))
        assertEquals("AIza…7890", ApiKeyPoolPolicy.maskKey("AIzaSyD-secretMiddle1234567890"))
    }

    @Test
    fun parseBulkKeysHandlesNewlinesCommasBearerQuotesAndDeduplicates() {
        val raw = """
            "AIzaSyKeyOne0000000000001"
            Bearer AIzaSyKeyTwo0000000000002, 'AIzaSyKeyThree00000000003';
            AIzaSyKeyOne0000000000001
            AIzaSyKeyFour000000000004   AIzaSyKeyTwo0000000000002
        """.trimIndent()

        val parsed = ApiKeyPoolPolicy.parseBulkKeys(raw)
        assertEquals(
            listOf(
                "AIzaSyKeyOne0000000000001",
                "AIzaSyKeyTwo0000000000002",
                "AIzaSyKeyThree00000000003",
                "AIzaSyKeyFour000000000004"
            ),
            parsed
        )
    }

    @Test
    fun pickHealthyKeyFailoverAlwaysPrefersFirstHealthyKey() {
        val keys = listOf("key-1-alpha", "key-2-beta", "key-3-gamma")
        val fp1 = ApiKeyPoolPolicy.fingerprint(keys[0])
        val fp2 = ApiKeyPoolPolicy.fingerprint(keys[1])

        // Все живы — всегда берём ключ #1 независимо от startIndex.
        assertEquals(
            keys[0] to 0,
            ApiKeyPoolPolicy.pickHealthyKey(keys, KeyRotationMode.FAILOVER, startIndex = 2)
        )
        // Ключ #1 заблокирован — берём ключ #2.
        assertEquals(
            keys[1] to 1,
            ApiKeyPoolPolicy.pickHealthyKey(keys, KeyRotationMode.FAILOVER, blockedKeyFingerprints = setOf(fp1))
        )
        // Ключи #1 и #2 заблокированы — берём ключ #3.
        assertEquals(
            keys[2] to 2,
            ApiKeyPoolPolicy.pickHealthyKey(keys, KeyRotationMode.FAILOVER, blockedKeyFingerprints = setOf(fp1, fp2))
        )
        // Все ключи на паузе — null.
        assertNull(
            ApiKeyPoolPolicy.pickHealthyKey(
                keys,
                KeyRotationMode.FAILOVER,
                blockedKeyFingerprints = keys.map { ApiKeyPoolPolicy.fingerprint(it) }.toSet()
            )
        )
    }

    @Test
    fun pickHealthyKeyRoundRobinRotatesCyclicallyAndSkipsBlockedKeys() {
        val keys = listOf("key-1-alpha", "key-2-beta", "key-3-gamma")
        val fp2 = ApiKeyPoolPolicy.fingerprint(keys[1])

        // Старт с 0 -> 0, затем 1 -> 1, затем 2 -> 2, затем 3 -> 0.
        assertEquals(keys[0] to 0, ApiKeyPoolPolicy.pickHealthyKey(keys, KeyRotationMode.ROUND_ROBIN, startIndex = 0))
        assertEquals(keys[1] to 1, ApiKeyPoolPolicy.pickHealthyKey(keys, KeyRotationMode.ROUND_ROBIN, startIndex = 1))
        assertEquals(keys[2] to 2, ApiKeyPoolPolicy.pickHealthyKey(keys, KeyRotationMode.ROUND_ROBIN, startIndex = 2))
        assertEquals(keys[0] to 0, ApiKeyPoolPolicy.pickHealthyKey(keys, KeyRotationMode.ROUND_ROBIN, startIndex = 3))

        // Если индекс указывает на заблокированный ключ #2 — перепрыгиваем на #3.
        assertEquals(
            keys[2] to 2,
            ApiKeyPoolPolicy.pickHealthyKey(
                keys,
                KeyRotationMode.ROUND_ROBIN,
                startIndex = 1,
                blockedKeyFingerprints = setOf(fp2)
            )
        )
    }

    @Test
    fun rateLimitStoreIsolatesKeyCooldownsAndKeyScopedModelCooldowns() {
        val t0 = 5_000_000L
        val k1 = "AIzaSyFirstKey000000000001"
        val k2 = "AIzaSySecondKey00000000002"
        val fp1 = ApiKeyPoolPolicy.fingerprint(k1)
        val fp2 = ApiKeyPoolPolicy.fingerprint(k2)

        // 1. 429 на (k1, gemini-2.5-pro) ставит на паузу ТОЛЬКО пару (k1, pro).
        RateLimitStore.markModelCooldown(
            providerId = "gemini",
            modelId = "gemini-2.5-pro",
            durationMillis = 60_000L,
            reason = "429",
            httpCode = 429,
            nowMillis = t0,
            keyFingerprint = fp1,
            keyMasked = ApiKeyPoolPolicy.maskKey(k1)
        )
        assertNotNull(RateLimitStore.activeModelCooldown("gemini", "gemini-2.5-pro", nowMillis = t0 + 1_000L, keyFingerprint = fp1))
        assertNull(RateLimitStore.activeModelCooldown("gemini", "gemini-2.5-pro", nowMillis = t0 + 1_000L, keyFingerprint = fp2))
        assertNull(RateLimitStore.activeModelCooldown("gemini", "gemini-2.5-flash", nowMillis = t0 + 1_000L, keyFingerprint = fp1))
        assertFalse(RateLimitStore.hasGlobalModelCooldown("gemini", "gemini-2.5-pro", nowMillis = t0 + 1_000L))
        assertEquals(setOf(fp1), RateLimitStore.activeModelCooldownKeyFingerprints("gemini", "gemini-2.5-pro", nowMillis = t0 + 1_000L))

        // 2. 503 глобально на модели блокирует её для ВСЕХ ключей провайдера.
        RateLimitStore.markModelCooldown(
            providerId = "gemini",
            modelId = "gemini-2.5-pro",
            durationMillis = 45_000L,
            reason = "503",
            httpCode = 503,
            nowMillis = t0
        )
        assertTrue(RateLimitStore.hasGlobalModelCooldown("gemini", "gemini-2.5-pro", nowMillis = t0 + 1_000L))
        assertNotNull(RateLimitStore.activeModelCooldown("gemini", "gemini-2.5-pro", nowMillis = t0 + 1_000L, keyFingerprint = fp2))
        assertEquals(setOf("gemini-2.5-pro"), RateLimitStore.activeModelCooldownIds("gemini", nowMillis = t0 + 1_000L))

        // 3. 402 на k1 блокирует k1 целиком, оставляя k2 и провайдер открытыми.
        RateLimitStore.markKeyCooldown("gemini", k1, 600_000L, "402", httpCode = 402, nowMillis = t0)
        assertNotNull(RateLimitStore.activeKeyCooldown("gemini", k1, nowMillis = t0 + 1_000L))
        assertNull(RateLimitStore.activeKeyCooldown("gemini", k2, nowMillis = t0 + 1_000L))
        assertEquals(setOf(fp1), RateLimitStore.activeKeyCooldownFingerprints("gemini", nowMillis = t0 + 1_000L))

        // 4. clearProviderCooldowns чистит только указанный провайдер, не трогая остальные.
        RateLimitStore.markKeyCooldown("openrouter", "sk-or-test-key-000001", 60_000L, "402", nowMillis = t0)
        RateLimitStore.clearProviderCooldowns("gemini")
        assertTrue(RateLimitStore.activeKeyCooldownFingerprints("gemini", nowMillis = t0 + 1_000L).isEmpty())
        assertTrue(RateLimitStore.activeModelCooldownIds("gemini", nowMillis = t0 + 1_000L).isEmpty())
        assertTrue(RateLimitStore.activeModelCooldownKeyFingerprints("gemini", "gemini-2.5-pro", nowMillis = t0 + 1_000L).isEmpty())
        assertEquals(1, RateLimitStore.activeKeyCooldownFingerprints("openrouter", nowMillis = t0 + 1_000L).size)

        // 5. Round-robin курсор циклически продвигается и сбрасывается через clearAllCooldowns.
        assertEquals(0, RateLimitStore.peekRoundRobinIndex("gemini"))
        RateLimitStore.advanceRoundRobinIndex("gemini", selectedIndex = 0, poolSize = 3)
        assertEquals(1, RateLimitStore.peekRoundRobinIndex("gemini"))
        RateLimitStore.advanceRoundRobinIndex("gemini", selectedIndex = 2, poolSize = 3)
        assertEquals(0, RateLimitStore.peekRoundRobinIndex("gemini"))
        RateLimitStore.advanceRoundRobinIndex("gemini", selectedIndex = 1, poolSize = 3)
        RateLimitStore.clearAllCooldowns()
        assertEquals(0, RateLimitStore.peekRoundRobinIndex("gemini"))
    }

    @Test
    fun providerAllApiKeysDeduplicatesAndComputesSlotNumbers() {
        val provider = Provider(
            id = "gemini",
            name = "Google Gemini",
            baseUrl = "https://generativelanguage.googleapis.com/v1beta",
            apiKey = "AIzaSyFirstKey000000000001",
            models = listOf(ModelInfo(id = "gemini-2.5-flash")),
            selectedModel = "gemini-2.5-flash",
            extraApiKeys = listOf(
                "AIzaSyFirstKey000000000001",
                "  AIzaSySecondKey00000000002 ",
                "",
                "AIzaSyThirdKey000000000003"
            )
        )

        assertTrue(provider.isReady)
        assertEquals(
            listOf(
                "AIzaSyFirstKey000000000001",
                "AIzaSySecondKey00000000002",
                "AIzaSyThirdKey000000000003"
            ),
            provider.allApiKeys
        )
        assertEquals(1, provider.keySlotNumber("AIzaSyFirstKey000000000001"))
        assertEquals(2, provider.keySlotNumber("AIzaSySecondKey00000000002"))
        assertEquals(3, provider.keySlotNumber("AIzaSyThirdKey000000000003"))
        assertEquals("#2 (AIza…0002)", ApiKeyPoolPolicy.slotLabel(provider, "AIzaSySecondKey00000000002"))
    }

    @Test
    fun failureClassificationDistinguishesKeyWideAndKeyRotatableTriggers() {
        assertTrue(ApiKeyPoolPolicy.isKeyWideFailure(FallbackTrigger.AUTH_ERROR))
        assertTrue(ApiKeyPoolPolicy.isKeyWideFailure(FallbackTrigger.INSUFFICIENT_BALANCE))
        assertFalse(ApiKeyPoolPolicy.isKeyWideFailure(FallbackTrigger.RATE_LIMIT))
        assertFalse(ApiKeyPoolPolicy.isKeyWideFailure(FallbackTrigger.SERVER_ERROR))

        assertTrue(ApiKeyPoolPolicy.isKeyRotatableFailure(FallbackTrigger.RATE_LIMIT))
        assertTrue(ApiKeyPoolPolicy.isKeyRotatableFailure(FallbackTrigger.AUTH_ERROR))
        assertTrue(ApiKeyPoolPolicy.isKeyRotatableFailure(FallbackTrigger.INSUFFICIENT_BALANCE))
        assertFalse(ApiKeyPoolPolicy.isKeyRotatableFailure(FallbackTrigger.SERVER_ERROR))
        assertFalse(ApiKeyPoolPolicy.isKeyRotatableFailure(FallbackTrigger.NETWORK_ERROR))
        assertFalse(ApiKeyPoolPolicy.isKeyRotatableFailure(FallbackTrigger.NOT_FALLBACK_ELIGIBLE))
    }
}
