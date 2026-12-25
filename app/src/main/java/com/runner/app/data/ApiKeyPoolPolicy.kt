package com.runner.app.data

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale

/**
 * Режим выбора API-ключа из пула провайдера.
 */
enum class KeyRotationMode(val apiValue: String) {
    /** Держим первый живой ключ (выгодно для prompt cache и предсказуемого биллинга), переключаемся при 429/401/402. */
    FAILOVER("failover"),

    /** Равномерно распределяем запросы по кругу между всеми живыми ключами, кратно повышая RPM. */
    ROUND_ROBIN("round_robin");

    companion object {
        fun fromApiValue(raw: String?): KeyRotationMode = when (raw?.trim()?.lowercase(Locale.ROOT)) {
            "round_robin", "round-robin", "roundrobin" -> ROUND_ROBIN
            else -> FAILOVER
        }
    }
}

/**
 * Чистая (без Android-зависимостей) политика работы с пулом API-ключей провайдера.
 *
 * Задачи:
 * 1. Безопасная идентификация ключей в cooldown-таблицах через необратимый SHA-256 отпечаток
 *    и маскирование для UI/логов — сырой ключ нигде не утекает.
 * 2. Удобный парсинг массовой вставки ключей (по строкам, запятым, пробелам, с очисткой `Bearer `).
 * 3. Выбор следующего живого ключа в режиме [KeyRotationMode.FAILOVER] или [KeyRotationMode.ROUND_ROBIN]
 *    с учётом пер-ключевых пауз, пауз (ключ, модель) и уже опробованных в текущем шаге ключей.
 */
object ApiKeyPoolPolicy {

    /** Максимум дополнительных ключей сверх основного (итого до 10 ключей на провайдер). */
    const val MAX_EXTRA_KEYS = 9

    private val LINE_OR_DELIM_SPLIT = Regex("""[\r\n,;]+""")
    private val WHITESPACE_SPLIT = Regex("""\s+""")

    /**
     * Необратимый короткий отпечаток ключа (12 hex-символов SHA-256).
     * Используется как ключ в [RateLimitStore], чтобы сырые API-ключи не попадали в ключи мап и логи.
     */
    fun fingerprint(apiKey: String): String {
        val clean = apiKey.trim()
        if (clean.isEmpty()) return ""
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(clean.toByteArray(StandardCharsets.UTF_8))
        val sb = StringBuilder(12)
        for (i in 0 until 6) {
            sb.append(String.format(Locale.ROOT, "%02x", digest[i].toInt() and 0xFF))
        }
        return sb.toString()
    }

    /**
     * Безопасная маска ключа для отображения пользователю (`AIza…x9K2`).
     * Никогда не показывает середину секрета.
     */
    fun maskKey(apiKey: String): String {
        val clean = apiKey.trim()
        if (clean.isEmpty()) return ""
        return when {
            clean.length <= 8 -> "••••"
            clean.length <= 14 -> "${clean.take(3)}…${clean.takeLast(3)}"
            else -> "${clean.take(4)}…${clean.takeLast(4)}"
        }
    }

    /**
     * Разбирает ввод пользователя (один ключ или список ключей через перенос строки / запятую / пробел).
     * Аккуратно убирает кавычки и случайный префикс `Bearer `, сохраняет порядок и удаляет дубликаты.
     */
    fun parseBulkKeys(rawInput: String): List<String> {
        if (rawInput.isBlank()) return emptyList()
        val result = LinkedHashSet<String>()
        for (chunk in LINE_OR_DELIM_SPLIT.split(rawInput)) {
            val cleanedChunk = chunk.trim()
                .trim('"', '\'')
                .let { item ->
                    if (item.startsWith("Bearer ", ignoreCase = true)) {
                        item.substring(7).trim()
                    } else {
                        item
                    }
                }
            if (cleanedChunk.isEmpty()) continue
            for (token in WHITESPACE_SPLIT.split(cleanedChunk)) {
                val key = token.trim().trim('"', '\'')
                if (key.isNotEmpty() && !key.equals("Bearer", ignoreCase = true)) {
                    result.add(key)
                }
            }
        }
        return result.toList()
    }

    /**
     * Сбой делает конкретный ключ непригодным для ВСЕХ моделей этого провайдера
     * (401/403 невалидный ключ или 402 исчерпан баланс/биллинг на этом аккаунте).
     */
    fun isKeyWideFailure(trigger: FallbackTrigger): Boolean =
        trigger == FallbackTrigger.AUTH_ERROR || trigger == FallbackTrigger.INSUFFICIENT_BALANCE

    /**
     * Сбой, при котором имеет смысл сразу переключиться на другой ключ того же провайдера
     * и повторить запрос на ТОЙ ЖЕ модели (429 лимит ключа, 402 баланс, 401/403 доступ).
     */
    fun isKeyRotatableFailure(trigger: FallbackTrigger): Boolean =
        trigger == FallbackTrigger.RATE_LIMIT || isKeyWideFailure(trigger)

    /**
     * Подбирает первый живой ключ из [keys] с учётом [mode], стартового индекса [startIndex]
     * (используется только для [KeyRotationMode.ROUND_ROBIN]) и множества заблокированных
     * отпечатков [blockedKeyFingerprints].
     *
     * Возвращает пару `(ключ, индекс_в_списке)` либо `null`, если все ключи на паузе / уже опробованы.
     */
    fun pickHealthyKey(
        keys: List<String>,
        mode: KeyRotationMode,
        startIndex: Int = 0,
        blockedKeyFingerprints: Set<String> = emptySet()
    ): Pair<String, Int>? {
        if (keys.isEmpty()) return null
        val offset = if (mode == KeyRotationMode.ROUND_ROBIN) {
            Math.floorMod(startIndex, keys.size)
        } else {
            0
        }
        for (i in keys.indices) {
            val idx = (offset + i) % keys.size
            val candidate = keys[idx].trim()
            if (candidate.isEmpty()) continue
            val fp = fingerprint(candidate)
            if (fp !in blockedKeyFingerprints) {
                return candidate to idx
            }
        }
        return null
    }

    /**
     * Человекочитаемая метка ключа для системных сообщений (`#2 (AIza…x9K2)`),
     * либо пустая строка, если у провайдера всего один ключ.
     */
    fun slotLabel(provider: Provider, apiKey: String): String {
        val keys = provider.allApiKeys
        if (keys.size <= 1) return ""
        val slot = provider.keySlotNumber(apiKey)
        val masked = maskKey(apiKey)
        return if (masked.isNotEmpty()) "#$slot ($masked)" else "#$slot"
    }
}
