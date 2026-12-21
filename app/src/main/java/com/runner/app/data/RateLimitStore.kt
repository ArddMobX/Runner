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

object RateLimitStore {
    private val _byHost = MutableStateFlow<Map<String, RateLimitInfo>>(emptyMap())
    val byHost: StateFlow<Map<String, RateLimitInfo>> = _byHost.asStateFlow()

    private val _cooldowns = MutableStateFlow<Map<String, ProviderCooldown>>(emptyMap())
    val cooldowns: StateFlow<Map<String, ProviderCooldown>> = _cooldowns.asStateFlow()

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

    fun clearAllCooldowns() {
        _cooldowns.value = emptyMap()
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
