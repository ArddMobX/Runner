package com.runner.app.data

import com.runner.app.util.SetOfMarkOverlay
import com.runner.app.util.SomVisionPolicy
import com.runner.app.util.tr
import org.json.JSONArray
import java.util.Locale

/**
 * Причина автоматического переключения на резервного провайдера.
 */
enum class FallbackTrigger {
    RATE_LIMIT,
    INSUFFICIENT_BALANCE,
    SERVER_ERROR,
    NETWORK_ERROR,
    AUTH_ERROR,
    NOT_FALLBACK_ELIGIBLE
}

/**
 * Чистая (без Android-зависимостей) политика авто-переключения на резервных провайдеров.
 *
 * Задачи:
 * 1. Определить, допустим ли автоматический переход на резерв при данной ошибке
 *    (не переключаемся, если уже отдан частичный текст ответа или провайдер вернул
 *    обычную ошибку схемы/параметров 400).
 * 2. Вычислить длительность cooldown для отказавшего провайдера, чтобы не долбить
 *    его на каждом следующем шаге задачи.
 * 3. Построить упорядоченный список доступных резервных провайдеров с учётом
 *    пользовательского приоритета, исключений, уже опробованных в этом шаге провайдеров
 *    (защита от циклов), cooldown и поддержки Vision, если в запросе есть фото.
 */
object ProviderFallbackPolicy {

    const val MIN_RATE_LIMIT_COOLDOWN_MS = 15_000L
    const val DEFAULT_RATE_LIMIT_COOLDOWN_MS = 60_000L
    const val MAX_RATE_LIMIT_COOLDOWN_MS = 10 * 60_000L
    const val INSUFFICIENT_BALANCE_COOLDOWN_MS = 15 * 60_000L
    const val AUTH_ERROR_COOLDOWN_MS = 10 * 60_000L
    const val SERVER_ERROR_COOLDOWN_MS = 45_000L
    const val NETWORK_ERROR_COOLDOWN_MS = 30_000L

    private val DURATION_PART_REGEX = Regex("""(\d+(?:\.\d+)?)(ms|s|m|h)""", RegexOption.IGNORE_CASE)

    /**
     * Классифицирует ошибку [AIResponseResult.Error] для решения об авто-fallback.
     */
    fun classifyFailure(error: AIResponseResult.Error): FallbackTrigger {
        // Частичный текст уже показан пользователю — склеивать ответ из двух моделей нельзя.
        if (error.emittedPartialOutput) return FallbackTrigger.NOT_FALLBACK_ELIGIBLE
        // Отклонённое необязательное поле OpenAIClient умеет снимать сам на том же провайдере.
        if (error.optionalField != null) return FallbackTrigger.NOT_FALLBACK_ELIGIBLE

        val code = error.httpCode
        when {
            code == 429 -> return FallbackTrigger.RATE_LIMIT
            code == 402 -> return FallbackTrigger.INSUFFICIENT_BALANCE
            code == 408 || (code != null && code in 500..599) -> return FallbackTrigger.SERVER_ERROR
            code == 401 || code == 403 -> return FallbackTrigger.AUTH_ERROR
            code == 400 -> {
                // Некоторые провайдеры отдают квоту/баланс с кодом 400.
                val lower = error.message.lowercase(Locale.ROOT)
                if (looksLikeBalanceOrQuota(lower)) return FallbackTrigger.INSUFFICIENT_BALANCE
                if (looksLikeRateLimit(lower)) return FallbackTrigger.RATE_LIMIT
                return FallbackTrigger.NOT_FALLBACK_ELIGIBLE
            }
            code == 404 -> return FallbackTrigger.NOT_FALLBACK_ELIGIBLE
        }

        if (error.isNetworkError) return FallbackTrigger.NETWORK_ERROR

        // Резервная эвристика для потоковых JSON-ошибок без HTTP-кода.
        val lower = error.message.lowercase(Locale.ROOT)
        return when {
            looksLikeRateLimit(lower) -> FallbackTrigger.RATE_LIMIT
            looksLikeBalanceOrQuota(lower) -> FallbackTrigger.INSUFFICIENT_BALANCE
            lower.contains("overloaded") ||
                lower.contains("перегруж") ||
                lower.contains("service unavailable") ||
                lower.contains("bad gateway") ||
                lower.contains("gateway timeout") ||
                lower.contains("502") ||
                lower.contains("503") ||
                lower.contains("504") -> FallbackTrigger.SERVER_ERROR
            lower.contains("timeout") ||
                lower.contains("timed out") ||
                lower.contains("таймаут") ||
                lower.contains("не отвечает") ||
                lower.contains("no response") -> FallbackTrigger.NETWORK_ERROR
            else -> FallbackTrigger.NOT_FALLBACK_ELIGIBLE
        }
    }

    private fun looksLikeRateLimit(lower: String): Boolean =
        lower.contains("429") ||
            lower.contains("rate limit") ||
            lower.contains("rate_limit") ||
            lower.contains("too many requests") ||
            lower.contains("лимит запросов")

    private fun looksLikeBalanceOrQuota(lower: String): Boolean =
        lower.contains("insufficient_quota") ||
            lower.contains("insufficient balance") ||
            lower.contains("insufficient_balance") ||
            lower.contains("insufficient credits") ||
            lower.contains("credit balance") ||
            lower.contains("billing") ||
            lower.contains("недостаточно средств") ||
            lower.contains("исчерпана квота")

    /**
     * Разбирает значения заголовков `Retry-After` (целые секунды) или
     * `x-ratelimit-reset-requests` (`45s`, `1m30s`, `500ms`, `2m`).
     */
    fun parseRetryAfterMillis(headerValue: String?): Long? {
        val raw = headerValue?.trim().orEmpty()
        if (raw.isEmpty()) return null
        raw.toLongOrNull()?.let { seconds ->
            return if (seconds > 0L) seconds * 1000L else null
        }
        val matches = DURATION_PART_REGEX.findAll(raw).toList()
        if (matches.isEmpty()) return null
        var totalMs = 0.0
        for (match in matches) {
            val amount = match.groupValues[1].toDoubleOrNull() ?: continue
            val unit = match.groupValues[2].lowercase(Locale.ROOT)
            totalMs += when (unit) {
                "ms" -> amount
                "s" -> amount * 1000.0
                "m" -> amount * 60_000.0
                "h" -> amount * 3_600_000.0
                else -> 0.0
            }
        }
        val rounded = totalMs.toLong()
        return if (rounded > 0L) rounded else null
    }

    fun cooldownMillisFor(trigger: FallbackTrigger, retryAfterMillis: Long? = null): Long =
        when (trigger) {
            FallbackTrigger.RATE_LIMIT ->
                retryAfterMillis?.coerceIn(MIN_RATE_LIMIT_COOLDOWN_MS, MAX_RATE_LIMIT_COOLDOWN_MS)
                    ?: DEFAULT_RATE_LIMIT_COOLDOWN_MS
            FallbackTrigger.INSUFFICIENT_BALANCE -> INSUFFICIENT_BALANCE_COOLDOWN_MS
            FallbackTrigger.AUTH_ERROR -> AUTH_ERROR_COOLDOWN_MS
            FallbackTrigger.SERVER_ERROR -> SERVER_ERROR_COOLDOWN_MS
            FallbackTrigger.NETWORK_ERROR -> NETWORK_ERROR_COOLDOWN_MS
            FallbackTrigger.NOT_FALLBACK_ELIGIBLE -> 0L
        }

    /**
     * Нормализует порядок провайдеров: сохраняет валидные ID из [currentOrder] и
     * дописывает в конец новые провайдеры из [allProviders].
     */
    fun normalizeOrder(allProviders: List<Provider>, currentOrder: List<String>): List<String> {
        val validIds = allProviders.map { it.id }.toSet()
        val result = ArrayList<String>(allProviders.size)
        val seen = HashSet<String>(allProviders.size)
        for (id in currentOrder) {
            if (id in validIds && seen.add(id)) {
                result.add(id)
            }
        }
        for (provider in allProviders) {
            if (seen.add(provider.id)) {
                result.add(provider.id)
            }
        }
        return result
    }

    /**
     * Сдвигает [providerId] внутри списка готовых резервных провайдеров на [delta] (-1 вверх, +1 вниз).
     * Возвращает обновлённый полный список [fallbackProviderOrder].
     */
    fun moveInOrder(
        allProviders: List<Provider>,
        currentOrder: List<String>,
        providerId: String,
        delta: Int,
        activeProviderId: String? = null
    ): List<String> {
        if (delta == 0) return normalizeOrder(allProviders, currentOrder)
        val normalized = normalizeOrder(allProviders, currentOrder).toMutableList()
        val byId = allProviders.associateBy { it.id }
        // Переставляем только среди видимых готовых резервных кандидатов,
        // чтобы один клик по стрелке всегда давал заметный сдвиг в UI.
        val visibleIds = normalized.filter { id ->
            val p = byId[id]
            p != null && p.isReady && p.activeModel.isNotBlank() && id != activeProviderId
        }
        val pos = visibleIds.indexOf(providerId)
        val targetPos = pos + delta
        if (pos < 0 || targetPos !in visibleIds.indices) return normalized

        val otherId = visibleIds[targetPos]
        val idxA = normalized.indexOf(providerId)
        val idxB = normalized.indexOf(otherId)
        if (idxA >= 0 && idxB >= 0) {
            normalized[idxA] = otherId
            normalized[idxB] = providerId
        }
        return normalized
    }

    /**
     * Возвращает упорядоченный список доступных резервных провайдеров.
     *
     * Исключает:
     * - неготовых провайдеров (без ключа, URL или выбранной модели);
     * - провайдеров из [excludedIds];
     * - уже опробованных в текущем шаге ([triedIds]) — гарантирует отсутствие циклов;
     * - провайдеров на активном cooldown ([cooldownIds]);
     * - заведомо текстовые модели, если в запросе есть прикреплённые пользователем фото ([requiresVision]).
     */
    fun orderedBackupCandidates(
        allProviders: List<Provider>,
        fallbackOrder: List<String>,
        excludedIds: Set<String>,
        triedIds: Set<String>,
        cooldownIds: Set<String>,
        requiresVision: Boolean
    ): List<Provider> {
        val byId = allProviders.associateBy { it.id }
        val orderedIds = normalizeOrder(allProviders, fallbackOrder)
        val candidates = ArrayList<Provider>()
        for (id in orderedIds) {
            if (id in triedIds || id in excludedIds || id in cooldownIds) continue
            val provider = byId[id] ?: continue
            if (!provider.isReady || provider.activeModel.isBlank()) continue
            if (requiresVision && !SomVisionPolicy.likelySupportsVision(provider.activeModel)) continue
            candidates.add(provider)
        }
        return candidates
    }

    const val MAX_MODEL_FALLBACK_CANDIDATES = 3
    const val MAX_CUSTOM_FALLBACK_MODELS = 4

    /**
     * Сбой относится к конкретной модели (429 лимит / 503 перегрузка / 5xx),
     * а не ко всему провайдеру целиком (401 ключ / 402 баланс / сбой сети).
     * Для таких сбоев имеет смысл сначала переключиться на запасную модель
     * на том же ключе провайдера.
     */
    fun isModelScopedFailure(trigger: FallbackTrigger): Boolean =
        trigger == FallbackTrigger.RATE_LIMIT || trigger == FallbackTrigger.SERVER_ERROR

    /**
     * Возвращает упорядоченный список запасных моделей ВНУТРИ одного провайдера.
     *
     * Логика приоритета:
     * 1. Если пользователь явно задал [Provider.fallbackModels], используются они
     *    в точном порядке приоритета.
     * 2. Если [Provider.fallbackModels] пуст (режим «Авто»), цепочка строится из
     *    реально известных моделей [Provider.models]:
     *    - для Gemini (AI Studio) первыми идут более «лёгкие» и живучие `flash` / `flash-lite`
     *      модели (у них выше RPM и меньше 503, чем у pro/флагманов);
     *    - для OpenRouter, если текущая модель бесплатная (`:free` / `openrouter/free`),
     *      авто-подбор НИКОГДА не переключит на платную модель — только на другие `:free`;
     *    - для остальных провайдеров приоритет отдаётся рекомендованным и быстрым моделям.
     */
    fun orderedBackupModelsForProvider(
        provider: Provider,
        currentModel: String,
        triedModels: Set<String> = emptySet(),
        cooldownModels: Set<String> = emptySet(),
        requiresVision: Boolean = false,
        maxCandidates: Int = MAX_MODEL_FALLBACK_CANDIDATES
    ): List<String> {
        val currentNorm = normalizeModelId(currentModel)
        val blocked = HashSet<String>().apply {
            if (currentNorm.isNotEmpty()) add(currentNorm)
            triedModels.forEach { add(normalizeModelId(it)) }
            cooldownModels.forEach { add(normalizeModelId(it)) }
        }

        val result = ArrayList<String>(maxCandidates)
        val seen = HashSet<String>(blocked)

        fun tryAdd(rawId: String): Boolean {
            val clean = rawId.removePrefix("models/").trim()
            val norm = clean.lowercase(Locale.ROOT)
            if (clean.isEmpty() || norm in seen) return false
            if (requiresVision && !SomVisionPolicy.likelySupportsVision(clean)) return false
            seen.add(norm)
            result.add(clean)
            return result.size >= maxCandidates
        }

        // 1. Явно заданные пользователем запасные модели имеют абсолютный приоритет.
        if (provider.fallbackModels.isNotEmpty()) {
            for (custom in provider.fallbackModels) {
                if (tryAdd(custom)) return result
            }
            return result
        }

        // 2. Автоподбор только из чат/тул-моделей, реально присутствующих в каталоге провайдера.
        val available = provider.models
            .filter { model ->
                val norm = normalizeModelId(model.id)
                norm.isNotEmpty() &&
                    norm !in blocked &&
                    ModelCatalog.isChatAndToolModel(model.id, model.name) &&
                    (!requiresVision || SomVisionPolicy.likelySupportsVision(model.id))
            }
            .map { it.id }
        if (available.isEmpty()) return emptyList()

        val host = extractHost(provider.baseUrl)
        val isOpenRouter = provider.id == "openrouter" || host == "openrouter.ai" || host.endsWith(".openrouter.ai")
        val currentIsOpenRouterFree = isOpenRouter && isFreeOpenRouterModel(currentNorm)

        // Защита кошелька на OpenRouter: бесплатную модель авто-фолбэк меняет только на бесплатную.
        val pool = if (currentIsOpenRouterFree) {
            available.filter { isFreeOpenRouterModel(normalizeModelId(it)) }
        } else {
            available
        }
        if (pool.isEmpty()) return emptyList()

        val recommendedIndex = ModelRecommendations.forProvider(provider.id)
            .mapIndexed { index, id -> normalizeModelId(id) to index }
            .toMap()

        val ranked = pool.sortedWith(
            compareBy<String> { modelId ->
                autoFallbackTier(
                    provider = provider,
                    modelId = modelId,
                    currentModelNorm = currentNorm,
                    isOpenRouter = isOpenRouter,
                    recommendedIndex = recommendedIndex
                )
            }.thenBy { modelId ->
                recommendedIndex[normalizeModelId(modelId)] ?: Int.MAX_VALUE
            }.thenBy { it.lowercase(Locale.ROOT) }
        )

        for (candidate in ranked) {
            if (tryAdd(candidate)) break
        }
        return result
    }

    /**
     * Проверяет, есть ли у провайдера хотя бы одна здоровая модель (основная или резервная),
     * пригодная для текущего запроса.
     */
    fun bestAvailableModelForProvider(
        provider: Provider,
        triedModels: Set<String> = emptySet(),
        cooldownModels: Set<String> = emptySet(),
        requiresVision: Boolean = false
    ): String? {
        val primary = provider.activeModel
        val primaryNorm = normalizeModelId(primary)
        val normalizedTried = triedModels.map { normalizeModelId(it) }.toSet()
        val normalizedCooldowns = cooldownModels.map { normalizeModelId(it) }.toSet()
        val primaryOk = primaryNorm.isNotEmpty() &&
            primaryNorm !in normalizedTried &&
            primaryNorm !in normalizedCooldowns &&
            (!requiresVision || SomVisionPolicy.likelySupportsVision(primary))
        if (primaryOk) return primary

        return orderedBackupModelsForProvider(
            provider = provider,
            currentModel = primary,
            triedModels = triedModels,
            cooldownModels = cooldownModels,
            requiresVision = requiresVision,
            maxCandidates = 1
        ).firstOrNull()
    }

    private fun normalizeModelId(modelId: String): String =
        modelId.removePrefix("models/").trim().lowercase(Locale.ROOT)

    private fun isFreeOpenRouterModel(normalizedId: String): Boolean =
        normalizedId == "openrouter/free" || normalizedId.endsWith(":free")

    private fun autoFallbackTier(
        provider: Provider,
        modelId: String,
        currentModelNorm: String,
        isOpenRouter: Boolean,
        recommendedIndex: Map<String, Int>
    ): Int {
        val norm = normalizeModelId(modelId)
        val isRec = norm in recommendedIndex

        if (provider.kind == ProviderKind.GEMINI) {
            val isLite = norm.contains("flash-lite") || norm.contains("-lite")
            val isFlash = norm.contains("flash")
            val currentIsFlashNonLite = currentModelNorm.contains("flash") && !currentModelNorm.contains("lite")
            return when {
                // Если упал обычный flash — сначала пробуем flash-lite (отдельная высокая квота)
                currentIsFlashNonLite && isLite && isRec -> 0
                currentIsFlashNonLite && isLite -> 1
                // Если упал флагман/pro — сначала обычный flash, потом flash-lite
                !currentIsFlashNonLite && isFlash && !isLite && isRec -> 0
                isLite && isRec -> 1
                isFlash && !isLite -> 2
                isLite -> 3
                isRec -> 4
                else -> 5
            }
        }

        if (isOpenRouter) {
            return when {
                norm == "openrouter/free" -> 0
                isFreeOpenRouterModel(norm) && isRec -> 1
                isFreeOpenRouterModel(norm) -> 2
                isRec -> 3
                norm.contains("flash") || norm.contains("mini") || norm.contains("nano") -> 4
                else -> 5
            }
        }

        return when {
            isRec -> 0
            norm.contains("flash") || norm.contains("mini") || norm.contains("instant") ||
                norm.contains("fast") || norm.contains("lite") || norm.contains("versatile") -> 1
            else -> 2
        }
    }

    /**
     * Чистая проверка одного сообщения: содержит ли оно пользовательскую картинку,
     * а не временный Set-of-Mark скриншот Live-режима.
     */
    fun isUserImageMessage(
        role: String,
        textParts: List<String>,
        hasImagePart: Boolean
    ): Boolean = hasImagePart && !SetOfMarkOverlay.isSomTaggedMessage(role, textParts, hasImagePart)

    /**
     * Проверяет, содержит ли история реальные пользовательские изображения (а не
     * временные Set-of-Mark скриншоты Live-режима, которые умеют сами откатываться на текст).
     */
    fun conversationHasUserImages(conversation: JSONArray): Boolean {
        for (i in 0 until conversation.length()) {
            val msg = conversation.optJSONObject(i) ?: continue
            val role = msg.optString("role")
            val content = msg.opt("content") as? JSONArray ?: continue
            val textParts = mutableListOf<String>()
            var hasImagePart = false
            for (j in 0 until content.length()) {
                val part = content.optJSONObject(j) ?: continue
                when (part.optString("type")) {
                    "text" -> textParts += part.optString("text")
                    "image_url" -> hasImagePart = true
                }
            }
            if (isUserImageMessage(role, textParts, hasImagePart)) {
                return true
            }
        }
        return false
    }

    fun shortReasonLabel(trigger: FallbackTrigger, httpCode: Int?): String = when (trigger) {
        FallbackTrigger.RATE_LIMIT -> tr("429 (лимит)", "429 (rate limit)")
        FallbackTrigger.INSUFFICIENT_BALANCE -> tr("402 (баланс/квота)", "402 (balance/quota)")
        FallbackTrigger.AUTH_ERROR -> {
            val code = httpCode?.toString() ?: "401"
            tr("$code (доступ/ключ)", "$code (auth/key)")
        }
        FallbackTrigger.SERVER_ERROR -> {
            val code = httpCode?.toString() ?: "5xx"
            tr("$code (сбой сервера)", "$code (server error)")
        }
        FallbackTrigger.NETWORK_ERROR -> tr("сбой сети/таймаут", "network/timeout")
        FallbackTrigger.NOT_FALLBACK_ELIGIBLE -> tr("ошибка", "error")
    }
}
