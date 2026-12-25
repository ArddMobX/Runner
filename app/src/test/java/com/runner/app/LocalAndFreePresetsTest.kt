package com.runner.app

import com.runner.app.data.AppSettings
import com.runner.app.data.FreeApiGentlePolicy
import com.runner.app.data.KeyRotationMode
import com.runner.app.data.LocalEndpointPolicy
import com.runner.app.data.ModelInfo
import com.runner.app.data.Provider
import com.runner.app.data.ProviderStore
import com.runner.app.util.UrlSanitizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalAndFreePresetsTest {

    @Test
    fun localEndpointPolicyRecognizesLoopbackLanMdnsTailscaleAndIpv6() {
        val localUrls = listOf(
            "http://localhost:11434/v1",
            "http://127.0.0.1:8080/v1",
            "http://10.0.2.2:11434/v1",
            "http://192.168.1.42:1234/v1",
            "http://172.16.0.5:11434/v1",
            "http://172.31.255.2:8080/v1",
            "http://100.64.12.34:11434/v1",
            "http://169.254.1.10:8080/v1",
            "http://macbook.local:11434/v1",
            "http://[::1]:11434/v1",
            "http://[fd12:3456::1]:11434/v1"
        )
        localUrls.forEach { url ->
            assertTrue("Expected local/LAN: $url", LocalEndpointPolicy.isLocalOrLanUrl(url))
        }

        val publicUrls = listOf(
            "https://api.openai.com/v1",
            "https://generativelanguage.googleapis.com/v1beta/openai",
            "https://api.cerebras.ai/v1",
            "https://8.8.8.8/v1",
            "https://172.32.0.1/v1",
            "https://192.169.1.1/v1",
            "https://100.128.0.1/v1"
        )
        publicUrls.forEach { url ->
            assertFalse("Expected public: $url", LocalEndpointPolicy.isLocalOrLanUrl(url))
        }
    }

    @Test
    fun urlSanitizerDefaultsToHttpForLocalAndHttpsForPublic() {
        assertEquals("http://localhost:11434/v1", UrlSanitizer.sanitizeBaseUrl("localhost:11434/v1/"))
        assertEquals("http://127.0.0.1:8080/v1", UrlSanitizer.sanitizeBaseUrl("127.0.0.1:8080/v1"))
        assertEquals("http://192.168.1.50:1234/v1", UrlSanitizer.sanitizeBaseUrl("192.168.1.50:1234/v1"))
        assertEquals("http://[::1]:11434/v1", UrlSanitizer.sanitizeBaseUrl("[::1]:11434/v1"))
        assertEquals("https://192.168.1.50:1234/v1", UrlSanitizer.sanitizeBaseUrl("https://192.168.1.50:1234/v1"))
        assertEquals("https://api.cerebras.ai/v1", UrlSanitizer.sanitizeBaseUrl("api.cerebras.ai/v1/"))
    }

    @Test
    fun presetsIncludeLocalKeylessAndFreeCloudProviders() {
        val byId = ProviderStore.PRESETS.associateBy { it.id }

        val localIds = listOf("ollama", "lmstudio", "llamacpp")
        for (id in localIds) {
            val preset = byId[id]!!
            assertTrue("$id must be local", preset.isLocalEndpoint)
            assertTrue("$id must allow empty apiKey", preset.allowsEmptyApiKey)
            assertTrue("$id must be ready with empty apiKey", preset.copy(apiKey = "").isReady)
            assertEquals(ProviderStore.PresetCategory.LOCAL, ProviderStore.presetCategory(preset))
        }

        val freeCloudIds = listOf("cerebras", "mistral", "nvidia", "huggingface", "groq", "gemini", "openrouter")
        for (id in freeCloudIds) {
            val preset = byId[id]!!
            assertFalse("$id must not be local", preset.isLocalEndpoint)
            assertFalse("$id must require apiKey", preset.copy(apiKey = "").isReady)
            assertEquals(ProviderStore.PresetCategory.FREE_TIER, ProviderStore.presetCategory(preset))
        }
    }

    @Test
    fun freeApiGentlePolicySavesRpmAndTpmOnCloudWithoutSlowingLocalServers() {
        val cloudSingle = Provider(
            id = "gemini",
            name = "Gemini",
            baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
            apiKey = "AIzaSyTest0000000000000001",
            models = listOf(ModelInfo("gemini-3.8-flash")),
            selectedModel = "gemini-3.8-flash"
        )
        val cloudMultiRr = cloudSingle.copy(
            extraApiKeys = listOf("AIzaSyTest0000000000000002"),
            keyRotationMode = KeyRotationMode.ROUND_ROBIN
        )
        val localOllama = Provider(
            id = "ollama",
            name = "Ollama",
            baseUrl = "http://127.0.0.1:11434/v1",
            apiKey = "",
            models = listOf(ModelInfo("qwen2.5:7b")),
            selectedModel = "qwen2.5:7b"
        )

        val off = AppSettings(
            freeApiGentleMode = false,
            contextBudgetChars = 64_000,
            maxOutputTokens = 8_192,
            pruneTools = false
        )
        val on = off.copy(freeApiGentleMode = true)

        // При выключенном режиме настройки не меняются.
        assertFalse(FreeApiGentlePolicy.appliesTo(off, cloudSingle))
        assertEquals(64_000, FreeApiGentlePolicy.effectiveContextBudgetChars(off, cloudSingle))
        assertEquals(8_192, FreeApiGentlePolicy.effectiveMaxOutputTokens(off, cloudSingle))
        assertEquals(0L, FreeApiGentlePolicy.stepPacingDelayMillis(off, cloudSingle, step = 2))
        assertFalse(FreeApiGentlePolicy.shouldSkipAutoPlanning(off, cloudSingle, forcePlan = false))

        // При включённом режиме на облачном провайдере включаются лимиты и паузы.
        assertTrue(FreeApiGentlePolicy.appliesTo(on, cloudSingle))
        assertEquals(
            FreeApiGentlePolicy.GENTLE_CONTEXT_BUDGET_CHARS,
            FreeApiGentlePolicy.effectiveContextBudgetChars(on, cloudSingle)
        )
        assertEquals(
            FreeApiGentlePolicy.GENTLE_MAX_OUTPUT_TOKENS,
            FreeApiGentlePolicy.effectiveMaxOutputTokens(on, cloudSingle)
        )
        assertTrue(FreeApiGentlePolicy.shouldSkipAutoPlanning(on, cloudSingle, forcePlan = false))
        assertFalse(FreeApiGentlePolicy.shouldSkipAutoPlanning(on, cloudSingle, forcePlan = true))
        assertTrue(FreeApiGentlePolicy.effectivePruneTools(on, cloudSingle))
        assertEquals(0L, FreeApiGentlePolicy.stepPacingDelayMillis(on, cloudSingle, step = 1))
        assertEquals(
            FreeApiGentlePolicy.GENTLE_STEP_DELAY_SINGLE_KEY_MS,
            FreeApiGentlePolicy.stepPacingDelayMillis(on, cloudSingle, step = 2)
        )
        assertEquals(
            FreeApiGentlePolicy.GENTLE_STEP_DELAY_MULTI_KEY_MS,
            FreeApiGentlePolicy.stepPacingDelayMillis(on, cloudMultiRr, step = 2)
        )

        // На локальный сервер Ollama щадящий режим НЕ накладывает ограничений и задержек.
        assertFalse(FreeApiGentlePolicy.appliesTo(on, localOllama))
        assertEquals(64_000, FreeApiGentlePolicy.effectiveContextBudgetChars(on, localOllama))
        assertEquals(8_192, FreeApiGentlePolicy.effectiveMaxOutputTokens(on, localOllama))
        assertEquals(0L, FreeApiGentlePolicy.stepPacingDelayMillis(on, localOllama, step = 2))
        assertFalse(FreeApiGentlePolicy.shouldSkipAutoPlanning(on, localOllama, forcePlan = false))
    }
}
