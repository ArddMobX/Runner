package com.runner.app

import com.runner.app.data.AIResponseResult
import com.runner.app.data.FallbackTrigger
import com.runner.app.data.ModelInfo
import com.runner.app.data.OpenAIClient
import com.runner.app.data.Provider
import com.runner.app.data.ProviderFallbackPolicy
import com.runner.app.data.RateLimitStore
import com.runner.app.util.SetOfMarkOverlay
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ProviderFallbackPolicyTest {

    @Before
    fun setUp() {
        RateLimitStore.clearAllCooldowns()
    }

    @After
    fun tearDown() {
        RateLimitStore.clearAllCooldowns()
    }

    private fun provider(
        id: String,
        model: String,
        apiKey: String = "sk-test",
        baseUrl: String = "https://example.com/v1"
    ) = Provider(
        id = id,
        name = id.uppercase(),
        baseUrl = baseUrl,
        apiKey = apiKey,
        models = if (model.isBlank()) emptyList() else listOf(ModelInfo(id = model)),
        selectedModel = model
    )

    @Test
    fun classifyFailureMatchesHttpAndNetworkTriggers() {
        assertEquals(
            FallbackTrigger.RATE_LIMIT,
            ProviderFallbackPolicy.classifyFailure(AIResponseResult.Error("429", httpCode = 429, retryable = true))
        )
        assertEquals(
            FallbackTrigger.INSUFFICIENT_BALANCE,
            ProviderFallbackPolicy.classifyFailure(AIResponseResult.Error("402", httpCode = 402))
        )
        assertEquals(
            FallbackTrigger.SERVER_ERROR,
            ProviderFallbackPolicy.classifyFailure(AIResponseResult.Error("503", httpCode = 503, retryable = true))
        )
        assertEquals(
            FallbackTrigger.SERVER_ERROR,
            ProviderFallbackPolicy.classifyFailure(AIResponseResult.Error("408", httpCode = 408, retryable = true))
        )
        assertEquals(
            FallbackTrigger.AUTH_ERROR,
            ProviderFallbackPolicy.classifyFailure(AIResponseResult.Error("401", httpCode = 401))
        )
        assertEquals(
            FallbackTrigger.AUTH_ERROR,
            ProviderFallbackPolicy.classifyFailure(AIResponseResult.Error("403", httpCode = 403))
        )
        assertEquals(
            FallbackTrigger.NETWORK_ERROR,
            ProviderFallbackPolicy.classifyFailure(AIResponseResult.Error("Connection reset", isNetworkError = true))
        )
    }

    @Test
    fun classifyFailureBlocksPartialOutputOptionalFieldAndRegularBadRequest() {
        // Уже отдан частичный текст: склеивать ответ из двух моделей нельзя.
        assertEquals(
            FallbackTrigger.NOT_FALLBACK_ELIGIBLE,
            ProviderFallbackPolicy.classifyFailure(
                AIResponseResult.Error("timeout", httpCode = 503, isNetworkError = true, emittedPartialOutput = true)
            )
        )
        // Неизвестное необязательное поле OpenAIClient снимает сам на текущем провайдере.
        assertEquals(
            FallbackTrigger.NOT_FALLBACK_ELIGIBLE,
            ProviderFallbackPolicy.classifyFailure(
                AIResponseResult.Error("unknown field", httpCode = 400, optionalField = "reasoning_effort")
            )
        )
        // Обычный 400 и 404 не должны молча перекидывать на другой провайдер.
        assertEquals(
            FallbackTrigger.NOT_FALLBACK_ELIGIBLE,
            ProviderFallbackPolicy.classifyFailure(
                AIResponseResult.Error("Invalid schema", httpCode = 400)
            )
        )
        assertEquals(
            FallbackTrigger.NOT_FALLBACK_ELIGIBLE,
            ProviderFallbackPolicy.classifyFailure(
                AIResponseResult.Error("Model not found", httpCode = 404)
            )
        )
        // Но 400 с явным текстом про исчерпанную квоту/баланс допускает fallback.
        assertEquals(
            FallbackTrigger.INSUFFICIENT_BALANCE,
            ProviderFallbackPolicy.classifyFailure(
                AIResponseResult.Error("Bad request (400): insufficient_quota", httpCode = 400)
            )
        )
    }

    @Test
    fun parseRetryAfterHandlesSecondsAndCompactDurations() {
        assertEquals(45_000L, ProviderFallbackPolicy.parseRetryAfterMillis("45"))
        assertEquals(90_000L, ProviderFallbackPolicy.parseRetryAfterMillis("1m30s"))
        assertEquals(500L, ProviderFallbackPolicy.parseRetryAfterMillis("500ms"))
        assertEquals(7_200_000L, ProviderFallbackPolicy.parseRetryAfterMillis("2h"))
        assertNull(ProviderFallbackPolicy.parseRetryAfterMillis("0"))
        assertNull(ProviderFallbackPolicy.parseRetryAfterMillis(""))
        assertNull(ProviderFallbackPolicy.parseRetryAfterMillis("not-a-duration"))
    }

    @Test
    fun cooldownMillisRespectsBoundsForRateLimit() {
        assertEquals(
            ProviderFallbackPolicy.MIN_RATE_LIMIT_COOLDOWN_MS,
            ProviderFallbackPolicy.cooldownMillisFor(FallbackTrigger.RATE_LIMIT, retryAfterMillis = 2_000L)
        )
        assertEquals(
            120_000L,
            ProviderFallbackPolicy.cooldownMillisFor(FallbackTrigger.RATE_LIMIT, retryAfterMillis = 120_000L)
        )
        assertEquals(
            ProviderFallbackPolicy.MAX_RATE_LIMIT_COOLDOWN_MS,
            ProviderFallbackPolicy.cooldownMillisFor(FallbackTrigger.RATE_LIMIT, retryAfterMillis = 3_600_000L)
        )
        assertEquals(
            ProviderFallbackPolicy.DEFAULT_RATE_LIMIT_COOLDOWN_MS,
            ProviderFallbackPolicy.cooldownMillisFor(FallbackTrigger.RATE_LIMIT, retryAfterMillis = null)
        )
        assertEquals(
            ProviderFallbackPolicy.INSUFFICIENT_BALANCE_COOLDOWN_MS,
            ProviderFallbackPolicy.cooldownMillisFor(FallbackTrigger.INSUFFICIENT_BALANCE)
        )
    }

    @Test
    fun orderedBackupCandidatesRespectsPriorityExclusionsCooldownsCyclesAndVision() {
        val groq = provider("groq", "llama-3.3-70b-versatile")
        val deepseek = provider("deepseek", "deepseek-chat")
        val openrouter = provider("openrouter", "gemini-2.5-flash")
        val gemini = provider("gemini", "gemini-2.5-pro")
        val unconfigured = provider("openai", "gpt-4o", apiKey = "")
        val all = listOf(groq, deepseek, openrouter, gemini, unconfigured)

        // Пользовательский порядок: deepseek -> gemini -> openrouter
        val chain = ProviderFallbackPolicy.orderedBackupCandidates(
            allProviders = all,
            fallbackOrder = listOf("deepseek", "gemini", "openrouter"),
            excludedIds = setOf("gemini"),
            triedIds = setOf("groq"),
            cooldownIds = emptySet(),
            requiresVision = false
        )
        assertEquals(listOf("deepseek", "openrouter"), chain.map { it.id })

        // При наличии пользовательских фото текстовый deepseek-chat пропускается.
        val visionChain = ProviderFallbackPolicy.orderedBackupCandidates(
            allProviders = all,
            fallbackOrder = listOf("deepseek", "openrouter", "gemini"),
            excludedIds = emptySet(),
            triedIds = setOf("groq"),
            cooldownIds = setOf("openrouter"),
            requiresVision = true
        )
        assertEquals(listOf("gemini"), visionChain.map { it.id })

        // Все уже опробованы — пустой список, без зацикливания.
        val exhausted = ProviderFallbackPolicy.orderedBackupCandidates(
            allProviders = all,
            fallbackOrder = listOf("deepseek", "openrouter", "gemini"),
            excludedIds = emptySet(),
            triedIds = setOf("groq", "deepseek", "openrouter", "gemini"),
            cooldownIds = emptySet(),
            requiresVision = false
        )
        assertTrue(exhausted.isEmpty())
    }

    @Test
    fun moveInOrderReordersVisibleReadyBackupsCleanly() {
        val active = provider("groq", "llama-3.3-70b-versatile")
        val unready = provider("openai", "gpt-4o", apiKey = "")
        val b1 = provider("openrouter", "gemini-2.5-flash")
        val b2 = provider("gemini", "gemini-2.5-pro")
        val all = listOf(active, unready, b1, b2)

        val movedUp = ProviderFallbackPolicy.moveInOrder(
            allProviders = all,
            currentOrder = listOf("groq", "openai", "openrouter", "gemini"),
            providerId = "gemini",
            delta = -1,
            activeProviderId = "groq"
        )
        val readyBackupsOrder = movedUp.filter { it == "openrouter" || it == "gemini" }
        assertEquals(listOf("gemini", "openrouter"), readyBackupsOrder)
    }

    @Test
    fun rateLimitStoreCooldownLifecycleAndExpiration() {
        val t0 = 1_000_000L
        RateLimitStore.markCooldown("groq", 30_000L, "429", httpCode = 429, nowMillis = t0)

        val active = RateLimitStore.activeCooldown("groq", nowMillis = t0 + 10_000L)
        assertNotNull(active)
        assertEquals(20_000L, active!!.remainingMillis(t0 + 10_000L))
        assertEquals(setOf("groq"), RateLimitStore.activeCooldownIds(nowMillis = t0 + 10_000L))

        // После истечения срока cooldown исчезает автоматически.
        assertNull(RateLimitStore.activeCooldown("groq", nowMillis = t0 + 30_001L))
        assertTrue(RateLimitStore.activeCooldownIds(nowMillis = t0 + 30_001L).isEmpty())
    }

    @Test
    fun isUserImageMessageDistinguishesUserPhotosFromSomScreenshots() {
        // Обычное текстовое сообщение без картинок.
        assertFalse(
            ProviderFallbackPolicy.isUserImageMessage(
                role = "user",
                textParts = listOf("Привет"),
                hasImagePart = false
            )
        )
        // Временный Set-of-Mark скриншот Live-режима (сам умеет откатываться на текст).
        assertFalse(
            ProviderFallbackPolicy.isUserImageMessage(
                role = "user",
                textParts = listOf(SetOfMarkOverlay.buildSomCaption(3)),
                hasImagePart = true
            )
        )
        // Настоящее фото, прикреплённое пользователем — требует Vision-модель.
        assertTrue(
            ProviderFallbackPolicy.isUserImageMessage(
                role = "user",
                textParts = listOf("Что на этом фото?"),
                hasImagePart = true
            )
        )
    }

    @Test
    fun openAIClientClassifyHttpErrorAttachesHttpCodeAndRetryAfter() {
        val err429 = OpenAIClient.classifyHttpError(
            code = 429,
            details = "Too many requests",
            host = "api.groq.com",
            unknownField = null,
            retryAfterMillis = 42_000L
        )
        assertEquals(429, err429.httpCode)
        assertEquals(42_000L, err429.retryAfterMillis)
        assertEquals(FallbackTrigger.RATE_LIMIT, ProviderFallbackPolicy.classifyFailure(err429))
    }
}
