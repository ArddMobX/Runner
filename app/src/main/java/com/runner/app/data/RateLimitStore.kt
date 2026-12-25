package com.runner.app.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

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
 * Временная пауза конкретной модели внутри провайдера.
 *
 * - Если [keyFingerprint] пуст — пауза распространяется на модель для ВСЕХ ключей провайдера
 *   (например, 503 перегрузка модели на сервере).
 * - Если [keyFingerprint] задан — пауза относится только к паре (ключ, модель)
 *   (например, 429 квота RPM/RPD конкретного ключа AI Studio на `gemini-2.5-pro`).
 */
data class ModelCooldown(
    val providerId: String,
    val modelId: String,
    val reason: String,
    val httpCode: Int? = null,
    val untilMillis: Long,
    val keyFingerprint: String = "",
    val keyMasked: String = ""
) {
    fun remainingMillis(nowMillis: Long = System.currentTimeMillis()): Long =
        (untilMillis - nowMillis).coerceAtLeast(0L)

    fun isActive(nowMillis: Long = System.currentTimeMillis()): Boolean =
        remainingMillis(nowMillis) > 0L
}

/**
 * Временная пауза конкретного API-ключа провайдера для всех его моделей
 * (например, 401/403 невалидный ключ или 402 исчерпанный баланс на этом аккаунте).
 */
data class KeyCooldown(
    val providerId: String,
    val keyFingerprint: String,
    val keyMasked: String = "",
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

    private val _keyCooldowns = MutableStateFlow<Map<String, KeyCooldown>>(emptyMap())
    val keyCooldowns: StateFlow<Map<String, KeyCooldown>> = _keyCooldowns.asStateFlow()

    private val roundRobinCursors = ConcurrentHashMap<String, Int>()

    internal fun normalizeModelId(modelId: String): String =
        modelId.removePrefix("models/").trim().lowercase(Locale.ROOT)

    internal fun modelKey(providerId: String, modelId: String, keyFingerprint: String = ""): String {
        val base = "${providerId.trim()}::${normalizeModelId(modelId)}"
        val fp = keyFingerprint.trim()
        return if (fp.isEmpty()) base else "$base::$fp"
    }

    internal fun keyCooldownKey(providerId: String, keyFingerprint: String): String =
        "${providerId.trim()}::${keyFingerprint.trim()}"

    fun peekRoundRobinIndex(providerId: String): Int =
        if (providerId.isBlank()) 0 else (roundRobinCursors[providerId] ?: 0)

    fun advanceRoundRobinIndex(providerId: String, selectedIndex: Int, poolSize: Int) {
        if (providerId.isBlank() || poolSize <= 0) return
        roundRobinCursors[providerId] = Math.floorMod(selectedIndex + 1, poolSize)
    }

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
        nowMillis: Long = System.currentTimeMillis(),
        keyFingerprint: String = "",
        keyMasked: String = ""
    ) {
        val cleanModel = modelId.removePrefix("models/").trim()
        if (providerId.isBlank() || cleanModel.isBlank() || durationMillis <= 0L) return
        val cleanFp = keyFingerprint.trim()
        val key = modelKey(providerId, cleanModel, cleanFp)
        val entry = ModelCooldown(
            providerId = providerId,
            modelId = cleanModel,
            reason = reason,
            httpCode = httpCode,
            untilMillis = nowMillis + durationMillis,
            keyFingerprint = cleanFp,
            keyMasked = keyMasked.trim()
        )
        _modelCooldowns.update { current -> current + (key to entry) }
    }

    fun clearModelCooldown(
        providerId: String,
        modelId: String,
        keyFingerprint: String = ""
    ) {
        if (providerId.isBlank() || modelId.isBlank()) return
        val key = modelKey(providerId, modelId, keyFingerprint)
        _modelCooldowns.update { current ->
            if (key in current) current - key else current
        }
    }

    fun markKeyCooldown(
        providerId: String,
        apiKey: String,
        durationMillis: Long,
        reason: String,
        httpCode: Int? = null,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val fp = ApiKeyPoolPolicy.fingerprint(apiKey)
        if (providerId.isBlank() || fp.isEmpty() || durationMillis <= 0L) return
        val key = keyCooldownKey(providerId, fp)
        val entry = KeyCooldown(
            providerId = providerId,
            keyFingerprint = fp,
            keyMasked = ApiKeyPoolPolicy.maskKey(apiKey),
            reason = reason,
            httpCode = httpCode,
            untilMillis = nowMillis + durationMillis
        )
        _keyCooldowns.update { current -> current + (key to entry) }
    }

    fun clearKeyCooldown(providerId: String, apiKey: String) {
        val fp = ApiKeyPoolPolicy.fingerprint(apiKey)
        if (providerId.isBlank() || fp.isEmpty()) return
        val key = keyCooldownKey(providerId, fp)
        _keyCooldowns.update { current ->
            if (key in current) current - key else current
        }
    }

    /** Сбрасывает все активные паузы (провайдера, ключей и моделей) для одного провайдера. */
    fun clearProviderCooldowns(providerId: String) {
        if (providerId.isBlank()) return
        _cooldowns.update { map -> if (providerId in map) map - providerId else map }
        _keyCooldowns.update { map -> map.filterValues { it.providerId != providerId } }
        _modelCooldowns.update { map -> map.filterValues { it.providerId != providerId } }
    }

    fun clearAllCooldowns() {
        _cooldowns.value = emptyMap()
        _modelCooldowns.value = emptyMap()
        _keyCooldowns.value = emptyMap()
        roundRobinCursors.clear()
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

    fun activeKeyCooldown(
        providerId: String,
        apiKey: String,
        nowMillis: Long = System.currentTimeMillis()
    ): KeyCooldown? {
        val fp = ApiKeyPoolPolicy.fingerprint(apiKey)
        if (providerId.isBlank() || fp.isEmpty()) return null
        val key = keyCooldownKey(providerId, fp)
        val entry = _keyCooldowns.value[key] ?: return null
        if (!entry.isActive(nowMillis)) {
            clearKeyCooldown(providerId, apiKey)
            return null
        }
        return entry
    }

    /** Возвращает отпечатки ключей провайдера, находящихся на паузе для всех моделей (401/403/402). */
    fun activeKeyCooldownFingerprints(
        providerId: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Set<String> {
        val current = _keyCooldowns.value
        if (current.isEmpty() || providerId.isBlank()) return emptySet()
        val active = HashSet<String>()
        var hasExpired = false
        for ((_, entry) in current) {
            if (!entry.isActive(nowMillis)) {
                hasExpired = true
            } else if (entry.providerId == providerId) {
                active.add(entry.keyFingerprint)
            }
        }
        if (hasExpired) {
            _keyCooldowns.update { map -> map.filterValues { it.isActive(nowMillis) } }
        }
        return active
    }

    fun hasGlobalModelCooldown(
        providerId: String,
        modelId: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean = activeModelCooldown(providerId, modelId, nowMillis, keyFingerprint = "") != null

    /**
     * Проверяет активную паузу модели:
     * - всегда учитывает общепровайдерную паузу модели ([keyFingerprint] == "");
     * - если передан непустой [keyFingerprint], дополнительно проверяет паузу пары (ключ, модель).
     */
    fun activeModelCooldown(
        providerId: String,
        modelId: String,
        nowMillis: Long = System.currentTimeMillis(),
        keyFingerprint: String = ""
    ): ModelCooldown? {
        if (providerId.isBlank() || modelId.isBlank()) return null
        val map = _modelCooldowns.value
        val globalKey = modelKey(providerId, modelId, "")
        val globalEntry = map[globalKey]?.let { entry ->
            if (entry.isActive(nowMillis)) entry else {
                clearModelCooldown(providerId, modelId, "")
                null
            }
        }
        val cleanFp = keyFingerprint.trim()
        val scopedEntry = if (cleanFp.isNotEmpty()) {
            val scopedKey = modelKey(providerId, modelId, cleanFp)
            map[scopedKey]?.let { entry ->
                if (entry.isActive(nowMillis)) entry else {
                    clearModelCooldown(providerId, modelId, cleanFp)
                    null
                }
            }
        } else {
            null
        }
        return when {
            globalEntry == null -> scopedEntry
            scopedEntry == null -> globalEntry
            scopedEntry.untilMillis > globalEntry.untilMillis -> scopedEntry
            else -> globalEntry
        }
    }

    /** Возвращает отпечатки ключей, которые сейчас на паузе именно для этой модели (429). */
    fun activeModelCooldownKeyFingerprints(
        providerId: String,
        modelId: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Set<String> {
        val current = _modelCooldowns.value
        if (current.isEmpty() || providerId.isBlank() || modelId.isBlank()) return emptySet()
        val normModel = normalizeModelId(modelId)
        val active = HashSet<String>()
        var hasExpired = false
        for ((_, entry) in current) {
            if (!entry.isActive(nowMillis)) {
                hasExpired = true
            } else if (
                entry.providerId == providerId &&
                entry.keyFingerprint.isNotEmpty() &&
                normalizeModelId(entry.modelId) == normModel
            ) {
                active.add(entry.keyFingerprint)
            }
        }
        if (hasExpired) {
            _modelCooldowns.update { map -> map.filterValues { it.isActive(nowMillis) } }
        }
        return active
    }

    /** Возвращает нормализованные ID моделей провайдера, которые глобально (для всех ключей) на паузе. */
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
            } else if (entry.providerId == providerId && entry.keyFingerprint.isEmpty()) {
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
