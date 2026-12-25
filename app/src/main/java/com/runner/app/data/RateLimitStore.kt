package com.runner.app.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Остатки лимитов, которые провайдер прислал в заголовках последнего ответа.
 *
 * Это не баланс аккаунта. Заголовки обычно описывают текущее окно запросов
 * или токенов, поэтому в интерфейсе их нельзя называть «балансом».
 */
data class RateLimitInfo(
    val remainingRequests: Int? = null,
    val limitRequests: Int? = null,
    val resetRequests: String? = null,
    val remainingTokens: Int? = null,
    val limitTokens: Int? = null,
    val resetTokens: String? = null,
    val updatedAt: Long = 0L
) {
    val hasAny: Boolean
        get() = remainingRequests != null || remainingTokens != null ||
                limitRequests != null || limitTokens != null
}

/**
 * Временная пауза (cooldown) провайдера после сбоя (429 / 402 / 5xx / таймаут),
 * чтобы авто-переключение не обращалось к нему повторно на каждом шаге задачи.
 */
data class ProviderCooldown(
    val providerId: String,
    val reason: String,
    val httpCode: Int? = null,
    val untilMillis: Long
) {
    fun remainingMillis(nowMillis: Long = System.currentTimeMillis()): Long =
        (untilMillis - nowMillis).coerceAtLeast(0L)

    fun isActive(nowMillis: Long = System.currentTimeMillis()): Boolean =
        remainingMillis(nowMillis) > 0L
}

/**
 * Временная пауза конкретной модели внутри провайдера (например, 503/429 на
 * `gemini-4-hydrogen` в AI Studio, пока `flash`/`flash-lite` на том же ключе живы).
 */
data class ModelCooldown(
    val providerId: String,
    val modelId: String,
    val reason: String,
    val httpCode: Int? = null,
    val untilMillis: Long
) {
    fun remainingMillis(nowMillis: Long = System.currentTimeMillis()): Long =
        (untilMillis - nowMillis).coerceAtLeast(0L)

    fun isActive(nowMillis: Long = System.currentTimeMillis()): Boolean =
        remainingMillis(nowMillis) > 0L
}

object RateLimitStore {
    private val _byHost = MutableStateFlow<Map<String, RateLimitInfo>>(emptyMap())
    val byHost: StateFlow<Map<String, RateLimitInfo>> = _byHost.asStateFlow()

    private val _cooldowns = MutableStateFlow<Map<String, ProviderCooldown>>(emptyMap())
    val cooldowns: StateFlow<Map<String, ProviderCooldown>> = _cooldowns.asStateFlow()

    private val _modelCooldowns = MutableStateFlow<Map<String, ModelCooldown>>(emptyMap())
    val modelCooldowns: StateFlow<Map<String, ModelCooldown>> = _modelCooldowns.asStateFlow()

    internal fun normalizeModelId(modelId: String): String =
        modelId.removePrefix("models/").trim().lowercase(java.util.Locale.ROOT)

    internal fun modelKey(providerId: String, modelId: String): String =
        "${providerId.trim()}::${normalizeModelId(modelId)}"

    fun update(host: String, info: RateLimitInfo) {
        val normalized = extractHost(host)
        if (normalized.isBlank() || !info.hasAny) return
        val stamped = info.copy(updatedAt = System.currentTimeMillis())
        _byHost.update { current -> current + (normalized to stamped) }
    }

    fun forBaseUrl(baseUrl: String, reverseProxyUrl: String = ""): RateLimitInfo? {
        val map = _byHost.value
        val baseHost = extractHost(baseUrl)
        if (baseHost.isNotEmpty()) {
            map[baseHost]?.let { return it }
        }
        val proxyHost = extractHost(reverseProxyUrl)
        if (proxyHost.isNotEmpty()) {
            map[proxyHost]?.let { return it }
        }
        return null
    }

    fun markCooldown(
        providerId: String,
        durationMillis: Long,
        reason: String,
        httpCode: Int? = null,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        if (providerId.isBlank() || durationMillis <= 0L) return
        val entry = ProviderCooldown(
            providerId = providerId,
            reason = reason,
            httpCode = httpCode,
            untilMillis = nowMillis + durationMillis
        )
        _cooldowns.update { current -> current + (providerId to entry) }
    }

    fun clearCooldown(providerId: String) {
        if (providerId.isBlank()) return
        _cooldowns.update { current ->
            if (providerId in current) current - providerId else current
        }
    }

    fun markModelCooldown(
        providerId: String,
        modelId: String,
        durationMillis: Long,
        reason: String,
        httpCode: Int? = null,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val cleanModel = modelId.removePrefix("models/").trim()
        if (providerId.isBlank() || cleanModel.isBlank() || durationMillis <= 0L) return
        val key = modelKey(providerId, cleanModel)
        val entry = ModelCooldown(
            providerId = providerId,
            modelId = cleanModel,
            reason = reason,
            httpCode = httpCode,
            untilMillis = nowMillis + durationMillis
        )
        _modelCooldowns.update { current -> current + (key to entry) }
    }

    fun clearModelCooldown(providerId: String, modelId: String) {
        if (providerId.isBlank() || modelId.isBlank()) return
        val key = modelKey(providerId, modelId)
        _modelCooldowns.update { current ->
            if (key in current) current - key else current
        }
    }

    fun clearAllCooldowns() {
        _cooldowns.value = emptyMap()
        _modelCooldowns.value = emptyMap()
    }

    fun activeCooldown(
        providerId: String,
        nowMillis: Long = System.currentTimeMillis()
    ): ProviderCooldown? {
        val entry = _cooldowns.value[providerId] ?: return null
        if (!entry.isActive(nowMillis)) {
            clearCooldown(providerId)
            return null
        }
        return entry
    }

    fun activeModelCooldown(
        providerId: String,
        modelId: String,
        nowMillis: Long = System.currentTimeMillis()
    ): ModelCooldown? {
        if (providerId.isBlank() || modelId.isBlank()) return null
        val key = modelKey(providerId, modelId)
        val entry = _modelCooldowns.value[key] ?: return null
        if (!entry.isActive(nowMillis)) {
            clearModelCooldown(providerId, modelId)
            return null
        }
        return entry
    }

    /** Возвращает нормализованные ID моделей провайдера, которые сейчас на паузе. */
    fun activeModelCooldownIds(
        providerId: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Set<String> {
        val current = _modelCooldowns.value
        if (current.isEmpty() || providerId.isBlank()) return emptySet()
        val active = HashSet<String>()
        var hasExpired = false
        for ((_, entry) in current) {
            if (!entry.isActive(nowMillis)) {
                hasExpired = true
            } else if (entry.providerId == providerId) {
                active.add(normalizeModelId(entry.modelId))
            }
        }
        if (hasExpired) {
            _modelCooldowns.update { map -> map.filterValues { it.isActive(nowMillis) } }
        }
        return active
    }

    fun activeCooldownIds(nowMillis: Long = System.currentTimeMillis()): Set<String> {
        val current = _cooldowns.value
        if (current.isEmpty()) return emptySet()
        val active = HashSet<String>(current.size)
        var hasExpired = false
        for ((id, entry) in current) {
            if (entry.isActive(nowMillis)) {
                active.add(id)
            } else {
                hasExpired = true
            }
        }
        if (hasExpired) {
            _cooldowns.update { map -> map.filterValues { it.isActive(nowMillis) } }
        }
        return active
    }
}
