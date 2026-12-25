package com.runner.app.data

/**
 * Чистая политика «Щадящего режима» для бесплатных облачных API
 * (Google AI Studio, Groq, OpenRouter :free, Cerebras, Mistral и др.).
 *
 * Снижает расход RPM и TPM без потери базовых возможностей агента:
 * 1. Пропускает лишний авто-запрос планировщика (если пользователь сам не вызвал `/plan`).
 * 2. Ужимает бюджет контекста и лимит выходных токенов до безопасных для free-tier границ.
 * 3. Включает фильтрацию ненужных схем инструментов.
 * 4. Делает короткую паузу между подряд идущими шагами инструментального цикла.
 * 5. НЕ тормозит локальные серверы ([Provider.isLocalEndpoint]).
 */
object FreeApiGentlePolicy {

    const val MIN_GENTLE_CONTEXT_BUDGET_CHARS = 8_000
    const val GENTLE_CONTEXT_BUDGET_CHARS = 24_000
    const val GENTLE_MAX_OUTPUT_TOKENS = 2_048
    const val GENTLE_STEP_DELAY_SINGLE_KEY_MS = 2_500L
    const val GENTLE_STEP_DELAY_MULTI_KEY_MS = 1_000L

    /** Режим активен только при включённой настройке и облачном (не локальном) провайдере. */
    fun appliesTo(settings: AppSettings, provider: Provider): Boolean =
        settings.freeApiGentleMode && !provider.isLocalEndpoint

    fun effectiveContextBudgetChars(settings: AppSettings, provider: Provider): Int {
        if (!appliesTo(settings, provider)) return settings.contextBudgetChars
        return minOf(settings.contextBudgetChars, GENTLE_CONTEXT_BUDGET_CHARS)
            .coerceAtLeast(MIN_GENTLE_CONTEXT_BUDGET_CHARS)
    }

    fun effectiveMaxOutputTokens(settings: AppSettings, provider: Provider): Int {
        if (!appliesTo(settings, provider)) return settings.maxOutputTokens
        return if (settings.maxOutputTokens <= 0) {
            GENTLE_MAX_OUTPUT_TOKENS
        } else {
            minOf(settings.maxOutputTokens, GENTLE_MAX_OUTPUT_TOKENS)
        }
    }

    fun shouldSkipAutoPlanning(
        settings: AppSettings,
        provider: Provider,
        forcePlan: Boolean
    ): Boolean = !forcePlan && appliesTo(settings, provider)

    fun effectivePruneTools(settings: AppSettings, provider: Provider): Boolean =
        settings.pruneTools || appliesTo(settings, provider)

    /** Пропуск необязательных фоновых LLM-вызовов (например, постобработка голосового ввода). */
    fun shouldSkipBackgroundCalls(settings: AppSettings, provider: Provider): Boolean =
        appliesTo(settings, provider)

    /**
     * Пауза перед шагом агента (`step > 1`), чтобы серия вызовов инструментов
     * не упиралась в минутный лимит RPM бесплатных API.
     */
    fun stepPacingDelayMillis(
        settings: AppSettings,
        provider: Provider,
        step: Int
    ): Long {
        if (step <= 1 || !appliesTo(settings, provider)) return 0L
        val usesMultiKeyRoundRobin =
            provider.allApiKeys.size > 1 && provider.keyRotationMode == KeyRotationMode.ROUND_ROBIN
        return if (usesMultiKeyRoundRobin) {
            GENTLE_STEP_DELAY_MULTI_KEY_MS
        } else {
            GENTLE_STEP_DELAY_SINGLE_KEY_MS
        }
    }
}
