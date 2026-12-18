package com.runner.app.data

import com.runner.app.tools.ToolDispatcher
import com.runner.app.util.CrashReportManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

data class ToolCall(
    val id: String,
    val name: String,
    val arguments: String,
    val thoughtSignature: String? = null,
    val extraContent: JSONObject? = null
)

data class ConnectionTestResult(
    val isSuccess: Boolean,
    val isReachable: Boolean,
    val statusCode: Int?,
    val latencyMs: Long,
    val message: String,
    val targetEndpoint: String
)

/**
 * Парсит строку кастомных заголовков.
 * Поддерживает два формата:
 * 1. JSON: { "Header-Name": "Value", ... }
 * 2. Построчный: Header-Name: Value
 */
fun parseCustomHeaders(raw: String): Map<String, String> {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return emptyMap()

    // 1. Попытка разобрать как JSON
    if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
        try {
            val json = JSONObject(trimmed)
            val result = LinkedHashMap<String, String>()
            val keys = json.keys()
            while (keys.hasNext()) {
                val key = keys.next().trim()
                if (key.isNotEmpty()) {
                    result[key] = json.optString(key, "")
                }
            }
            if (result.isNotEmpty()) return result
        } catch (_: Exception) {
            // Игнорируем ошибку и пробуем построчный разбор
        }
    }

    // 2. Построчный формат: "Header-Name: Value"
    val result = LinkedHashMap<String, String>()
    trimmed.lineSequence().forEach { line ->
        val lineTrimmed = line.trim()
        if (lineTrimmed.isEmpty() || lineTrimmed.startsWith("#") || lineTrimmed.startsWith("//")) {
            return@forEach
        }
        val colonIndex = lineTrimmed.indexOf(':')
        if (colonIndex > 0) {
            val name = lineTrimmed.substring(0, colonIndex).trim()
            val value = lineTrimmed.substring(colonIndex + 1).trim()
            if (name.isNotEmpty()) {
                result[name] = value
            }
        }
    }
    return result
}

sealed class AIResponseResult {
    data class TextResult(val text: String) : AIResponseResult()
    data class ToolCallsResult(
        val assistantMessageJson: JSONObject,
        val toolCalls: List<ToolCall>
    ) : AIResponseResult()

    /** retryable = true, если запрос можно безопасно повторить (ничего не успели показать). */
    /**
     * [optionalField] заполняется, когда провайдер пожаловался на неизвестное поле
     * запроса. Цикл отправки убирает это поле и повторяет запрос без него.
     */
    data class Error(
        val message: String,
        val retryable: Boolean = false,
        val optionalField: String? = null
    ) : AIResponseResult()

    /** Пользователь нажал «Стоп». Это не ошибка, показывать красным не нужно. */
    object Cancelled : AIResponseResult()
}

/**
 * Метрики одного обращения к модели. Живёт от начала запроса до его конца,
 * читается вызывающей стороной после возврата.
 */
class GenerationMetrics {

    @Volatile
    var promptTokens: Int? = null

    @Volatile
    var completionTokens: Int? = null

    @Volatile
    var reasoningText: String = ""

    @Volatile
    var reasoningMillis: Long = 0L

    @Volatile
    var finishReason: String? = null

    private var reasoningStartedAt = 0L
    private var reasoningEndedAt = 0L
    private val reasoningBuffer = StringBuilder()

    private var firstTokenAt = 0L
    private var lastTokenAt = 0L

    fun noteReasoning(delta: String, now: Long) {
        if (reasoningStartedAt == 0L) reasoningStartedAt = now
        reasoningEndedAt = now
        // completionTokens включает reasoning-токены, поэтому окно скорости генерации
        // должно начинаться с первого токена вывода (размышления или текста).
        if (firstTokenAt == 0L) firstTokenAt = now
        lastTokenAt = now
        reasoningBuffer.append(delta)
    }

    fun noteContent(now: Long) {
        if (firstTokenAt == 0L) firstTokenAt = now
        lastTokenAt = now
    }

    /** Вызывается по завершении запроса — фиксирует размышления и их длительность. */
    fun finish() {
        reasoningText = reasoningBuffer.toString()
        reasoningMillis = if (reasoningStartedAt > 0L && reasoningEndedAt >= reasoningStartedAt) {
            reasoningEndedAt - reasoningStartedAt
        } else {
            0L
        }
    }

    /** Скорость генерации: выходные токены за время после первого токена. */
    val tokensPerSecond: Double?
        get() {
            val tokens = completionTokens ?: return null
            if (firstTokenAt == 0L || lastTokenAt <= firstTokenAt) return null
            val seconds = (lastTokenAt - firstTokenAt) / 1000.0
            if (seconds < 0.15) return null
            return tokens / seconds
        }
}

class OpenAIClient {

    /** Колбэки для живого вывода. Все методы необязательные. */
    interface StreamListener {
        fun onTextDelta(delta: String) {}
        fun onToolCallStarted(name: String) {}
        fun onRetry(message: String, delayMillis: Long) {}

        /**
         * Кусок размышлений thinking-модели. UI показывает его живьём,
         * чтобы долгое «думание» не выглядело как зависание.
         */
        fun onReasoningDelta(delta: String) {}
    }

    /**
     * Поддерживает ли эндпоинт stream_options.include_usage.
     *
     * У известных хостов это проверено один раз. У незнакомых (свои прокси и
     * шлюзы) выясняем опытом: пока попытки не исчерпаны, поле отправляется,
     * а после двух жалоб на неизвестный параметр больше не шлётся. Отдельный
     * «пробный» запрос для этого не нужен и ничего не доказывает: он ушёл бы
     * с несуществующей моделью и упал бы по другой причине.
     */
    private fun streamUsageSupported(endpoint: String): Boolean {
        if (endpoint.isBlank()) return false
        if (KNOWN_STREAM_USAGE_HOSTS.any { endpoint.contains(it) }) return true
        return (streamUsageFailures[endpoint] ?: 0) < STREAM_USAGE_PROBE_ATTEMPTS
    }

    /** Провайдер отказался от stream_options: считаем отказы по эндпоинту. */
    private fun noteStreamUsageRejected(endpoint: String) {
        if (endpoint.isNotBlank()) {
            streamUsageFailures[endpoint] = (streamUsageFailures[endpoint] ?: 0) + 1
        }
    }

    /**
     * Модель понимает reasoning_effort. Проверка по имени, а не по провайдеру:
     * один и тот же GPT-приходит и с OpenAI, и через прокси/агрегаторы.
     */
    private fun supportsReasoningEffort(model: String): Boolean {
        val name = model.substringAfterLast('/').lowercase()
        return name.startsWith("gpt-5") ||
                name.startsWith("gpt-6") ||
                name.startsWith("o1") ||
                name.startsWith("o3") ||
                name.startsWith("o4")
    }

    /**
     * Модель через OpenRouter умеет reasoning. Список по именам, а не по
     * провайдеру: OpenRouter отдаёт десятки чужих моделей. Нужен, чтобы
     * не слать reasoning тем моделям, которые его не понимают, и не
     * тратить лишний запрос на отказ.
     */
    private fun supportsOpenRouterReasoning(model: String): Boolean {
        val name = model.substringAfterLast('/').lowercase()
        return name.startsWith("deepseek") ||
                name.startsWith("gpt-5") ||
                name.startsWith("gpt-6") ||
                name.startsWith("o1") ||
                name.startsWith("o3") ||
                name.startsWith("o4") ||
                name.startsWith("gemini-3") ||
                name.startsWith("claude") ||
                name.startsWith("grok")
    }

    /**
     * Достаёт текст размышлений в разных форматах:
     * reasoning_content у DeepSeek, reasoning у OpenRouter, reasoning_details
     * у прокси, которые отдают структурированные блоки. Если есть простой
     * reasoning, структурированные блоки не дублируем.
     */
    private fun extractReasoningText(source: JSONObject): String? {
        (source.opt("reasoning_content") as? String)
            ?.takeIf { it.isNotEmpty() }
            ?.let { return it }
        (source.opt("reasoning") as? String)
            ?.takeIf { it.isNotEmpty() }
            ?.let { return it }

        val details = source.optJSONArray("reasoning_details") ?: return null
        val parts = mutableListOf<String>()
        for (index in 0 until details.length()) {
            val item = details.optJSONObject(index) ?: continue
            (item.opt("text") as? String)
                ?.takeIf { it.isNotEmpty() }
                ?.let { parts += it }
            (item.opt("summary") as? String)
                ?.takeIf { it.isNotEmpty() }
                ?.let { parts += it }
            val content = item.optJSONArray("content") ?: continue
            for (partIndex in 0 until content.length()) {
                val part = content.optJSONObject(partIndex) ?: continue
                (part.opt("text") as? String)
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { parts += it }
            }
        }
        return parts.joinToString("").takeIf { it.isNotEmpty() }
    }

    private val client = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private fun clientWithTimeout(
        connectTimeoutSeconds: Int = 15,
        responseTimeoutSeconds: Int = 60
    ): OkHttpClient {
        val connectSec = connectTimeoutSeconds.coerceIn(5, 60).toLong()
        val readSec = responseTimeoutSeconds.coerceIn(10, 300).toLong()
        return client.newBuilder()
            .connectTimeout(connectSec, TimeUnit.SECONDS)
            .readTimeout(readSec, TimeUnit.SECONDS)
            .writeTimeout(connectSec.coerceAtLeast(30), TimeUnit.SECONDS)
            .build()
    }

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    @Volatile
    private var activeCall: Call? = null

    /** Сколько раз эндпоинт отказался от stream_options. Живёт в памяти. */
    private val streamUsageFailures = ConcurrentHashMap<String, Int>()

    /** Обрывает текущий запрос. Стриминг прекращается сразу. */
    fun cancelActive() {
        activeCall?.cancel()
        activeCall = null
    }

    suspend fun sendChatCompletion(
        baseUrl: String,
        apiKey: String,
        modelName: String,
        messages: JSONArray,
        reverseProxyUrl: String = "",
        timeoutSeconds: Int = 60,
        connectTimeoutSeconds: Int = 15,
        responseTimeoutSeconds: Int = timeoutSeconds,
        customHeaders: String = "",
        temperature: Double = 0.2,
        maxTokens: Int = 0,
        streaming: Boolean = true,
        listener: StreamListener? = null,
        metrics: GenerationMetrics? = null,
        /** false — планировочный запрос без тулов: модель отвечает только текстом. */
        withTools: Boolean = true,
        /**
         * Какие именно инструменты объявить в запросе. `null` — все, доступные
         * в текущем режиме.
         *
         * Схемы инструментов уходят в КАЖДОМ запросе и занимают заметную часть
         * лимита токенов, поэтому набор можно сузить: объявлять только нужное,
         * а остальное подключать инструментом `enable_tools`.
         */
        toolNames: Set<String>? = null,
        /**
         * Включён ли Live-режим. Инструменты управления экраном (`ui_*`)
         * объявляются только при нём: вне Live-режима их не должно быть
         * в запросе вовсе, даже если набор не сужен.
         */
        liveMode: Boolean = false,
        /** Бюджет контекста в символах: старые реплики отбрасываются, чтобы не упереться в лимит. */
        contextBudgetChars: Int = DEFAULT_CONTEXT_BUDGET_CHARS,
        /**
         * Тип провайдера. Решает, какие необязательные поля запроса ему можно
         * слать, вместо угадывания по подстроке в URL.
         */
        providerKind: ProviderKind = ProviderKind.OPENAI_COMPATIBLE,
        /**
         * Base URL ведёт на официальный api.deepseek.com. Только там можно
         * выключить thinking: у сторонних прокси это поле не из OpenAI-схемы
         * и строгий сервер ответит 400.
         */
        officialDeepSeekHost: Boolean = false,
        /**
         * Проверка «пользователь нажал Стоп». Нужна внутри пауз между ретраями:
         * без неё кнопка не реагирует до конца ожидания, а запрос всё равно уходит.
         */
        shouldStop: () -> Boolean = { false },
        /**
         * Режим «Думать»: включить thinking у DeepSeek и reasoning_effort
         * у моделей OpenAI, если они это поддерживают. Для остальных остаётся
         * только добавка к системному промпту.
         */
        forceThinking: Boolean = false
    ): AIResponseResult = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext AIResponseResult.Error(
                "API ключ не задан. Открой настройки и укажи ключ провайдера."
            )
        }

        val effectiveBaseUrl = baseUrl.ifBlank { "https://openrouter.ai/api/v1" }
        val endpoint = resolveChatEndpoint(effectiveBaseUrl, reverseProxyUrl)

        val isGemini = providerKind == ProviderKind.GEMINI ||
                endpoint.contains("googleapis.com", ignoreCase = true) ||
                effectiveBaseUrl.contains("googleapis.com", ignoreCase = true)
        val isDeepSeek = providerKind == ProviderKind.DEEPSEEK || officialDeepSeekHost

        val effectiveModel = modelName.removePrefix("models/").trim().ifBlank {
            if (isGemini) "gemini-2.5-flash" else "openai/gpt-oss-120b"
        }

        val isOpenRouterHost = effectiveBaseUrl.contains("openrouter.ai", ignoreCase = true)

        // Параметры, которые провайдер может не знать. При жалобе на неизвестное
        // поле убираем его и повторяем сразу, не тратя попытку ретрая.
        var allowStreamUsage = streamUsageSupported(endpoint)
        var allowTemperature = true
        var allowMaxTokens = maxTokens > 0
        var useMaxCompletionTokens = supportsReasoningEffort(effectiveModel)
        var maxTokensFlipped = false
        var allowThinking = providerKind == ProviderKind.DEEPSEEK && officialDeepSeekHost
        var allowReasoning = true
        var allowReasoningEffort = true
        var allowTools = withTools
        var optionalStripped = 0

        var forceSkipValidator = false
        /**
         * Подставлять ли заглушку thought_signature, когда Google её не прислал.
         *
         * Раньше заглушка подставлялась всем Gemini-запросам заранее, то есть
         * недокументированная строка уходила в API всегда. Теперь только после
         * того, как Google сам пожаловался на отсутствующую подпись.
         */
        var signatureFallback = false
        var attempt = 0
        while (attempt <= MAX_RETRIES) {
            val sanitizedMessages = sanitizeMessages(
                messages = messages,
                isGemini = isGemini,
                forceSkipValidator = forceSkipValidator,
                isDeepSeek = isDeepSeek,
                allowTools = allowTools
            )
            // Старые реплики отбрасываем до отправки: иначе длинная сессия
            // упирается в лимит модели и падает с 400 без пути восстановления.
            val contextMessages = trimMessagesToBudget(sanitizedMessages, contextBudgetChars)

            fun buildBody(): JSONObject = JSONObject().apply {
                put("model", effectiveModel.removePrefix("models/"))
                put("messages", contextMessages)
                if (allowTools) {
                    val tools = ToolDispatcher.getToolsJson(toolNames, liveMode)
                    // Пустой набор означает «инструменты не нужны». Пустой массив
                    // в поле tools часть провайдеров отвергает как ошибку схемы,
                    // поэтому поле просто не отправляем.
                    if (tools.length() > 0) {
                        put("tools", tools)
                        put("tool_choice", "auto")
                    }
                }
                if (allowTemperature) put("temperature", temperature)
                if (allowMaxTokens && maxTokens > 0) {
                    // Отправляем строго одно поле лимита вывода: одновременная отправка
                    // max_tokens + max_completion_tokens вызывает HTTP 400 у OpenAI o-серии и gpt-5+.
                    if (useMaxCompletionTokens) {
                        put("max_completion_tokens", maxTokens)
                    } else {
                        put("max_tokens", maxTokens)
                    }
                }
                if (streaming) {
                    put("stream", true)
                    if (allowStreamUsage) {
                        put("stream_options", JSONObject().put("include_usage", true))
                    }
                }
                // У DeepSeek V4 thinking mode включён по умолчанию, для агентского
                // цикла это лишняя латентность. Но поле не из схемы OpenAI, поэтому
                // шлём его только на официальный хост, а не на любой похожий прокси.
                if (allowThinking) {
                    put(
                        "thinking",
                        JSONObject().put("type", if (forceThinking) "enabled" else "disabled")
                    )
                }
                when {
                    forceThinking -> {
                        when {
                            // OpenRouter нормализует reasoning для всех моделей.
                            // Верхнеуровневый reasoning_effort вместе с ним слать
                            // нельзя: OpenRouter отвечает 400. Если reasoning
                            // отвергли, второй вариант для OpenRouter не шлём.
                            isOpenRouterHost -> {
                                if (allowReasoning && supportsOpenRouterReasoning(effectiveModel)) {
                                    put("reasoning", JSONObject().put("effort", "high"))
                                }
                            }
                            allowReasoningEffort && supportsReasoningEffort(effectiveModel) -> {
                                put("reasoning_effort", "high")
                            }
                        }
                    }
                    // Быстрый профиль Live: рутинные действия не должны
                    // тратить столько же reasoning, сколько сложный план.
                    liveMode -> {
                        when {
                            isOpenRouterHost -> {
                                if (allowReasoning && supportsOpenRouterReasoning(effectiveModel)) {
                                    put("reasoning", JSONObject().put("effort", "low"))
                                }
                            }
                            allowReasoningEffort && supportsReasoningEffort(effectiveModel) -> {
                                put("reasoning_effort", "low")
                            }
                        }
                    }
                }
            }

            val requestBody = buildBody()

            val cleanApiKey = com.runner.app.util.UrlSanitizer.sanitizeHeaderValue(apiKey)
            val request = try {
                val requestBuilder = Request.Builder()
                    .url(endpoint)
                    .addHeader("Authorization", "Bearer $cleanApiKey")
                    .addHeader("Content-Type", "application/json")
                    .addHeader("HTTP-Referer", "https://github.com/ArddMobX/Runner")
                    .addHeader("X-Title", "Runner Android Agent")

                if (isGemini) {
                    requestBuilder.addHeader("x-goog-api-key", cleanApiKey)
                }

                parseCustomHeaders(customHeaders).forEach { (name, value) ->
                    requestBuilder.header(
                        com.runner.app.util.UrlSanitizer.sanitizeHeaderValue(name),
                        com.runner.app.util.UrlSanitizer.sanitizeHeaderValue(value)
                    )
                }

                requestBuilder
                    .post(requestBody.toString().toRequestBody(jsonMediaType))
                    .build()
            } catch (e: IllegalArgumentException) {
                return@withContext AIResponseResult.Error(
                    "Некорректный URL или недопустимые символы в API-ключе/заголовках: " +
                            (e.localizedMessage ?: "проверьте настройки провайдера"),
                    retryable = false
                )
            }

            val call = clientWithTimeout(connectTimeoutSeconds, responseTimeoutSeconds).newCall(request)
            activeCall = call
            CrashReportManager.log("API", "Запрос $effectiveModel, попытка ${attempt + 1}")
            try {
                val result = if (streaming) {
                    // Заглушка thought_signature — недокументированная строка Google.
                    // На первой попытке её нет; включается после явной жалобы на
                    // подпись, а для Gemini ещё и на любом повторе: раньше она уходила
                    // всегда, и отказываться от проверенного поведения сразу нельзя.
                    val fallback = signatureFallback || (isGemini && attempt > 0)
                    executeStreaming(call, listener, fallback, metrics)
                } else {
                    val fallback = signatureFallback || (isGemini && attempt > 0)
                    executeBlocking(call, fallback, metrics)
                }

                if (result is AIResponseResult.Error && result.optionalField != null &&
                    optionalStripped < MAX_OPTIONAL_STRIPS
                ) {
                    // Провайдер не знает такое поле. Убираем его только если оно реально
                    // отправлялось в текущем запросе — иначе ложное совпадение вызвало бы цикл повторов.
                    val stripped = when (result.optionalField) {
                        "stream_options" -> if (streaming && allowStreamUsage) {
                            allowStreamUsage = false
                            noteStreamUsageRejected(endpoint)
                            true
                        } else false
                        "temperature" -> if (allowTemperature) {
                            allowTemperature = false
                            true
                        } else false
                        "max_tokens", "max_completion_tokens" -> if (allowMaxTokens && maxTokens > 0) {
                            if (!maxTokensFlipped) {
                                useMaxCompletionTokens = !useMaxCompletionTokens
                                maxTokensFlipped = true
                            } else {
                                allowMaxTokens = false
                            }
                            true
                        } else false
                        "thinking" -> if (allowThinking) {
                            allowThinking = false
                            true
                        } else false
                        "reasoning" -> if (allowReasoning && isOpenRouterHost && (forceThinking || liveMode) && supportsOpenRouterReasoning(effectiveModel)) {
                            allowReasoning = false
                            true
                        } else false
                        "reasoning_effort" -> if (allowReasoningEffort && !isOpenRouterHost && (forceThinking || liveMode) && supportsReasoningEffort(effectiveModel)) {
                            allowReasoningEffort = false
                            true
                        } else false
                        "tools", "tool_choice" -> if (allowTools) {
                            allowTools = false
                            true
                        } else false
                        else -> false
                    }
                    if (stripped) {
                        optionalStripped++
                        continue
                    }
                }

                if (result is AIResponseResult.Error && result.retryable && attempt < MAX_RETRIES) {
                    if (result.message.contains("thought_signature", ignoreCase = true)) {
                        forceSkipValidator = true
                        // Google требует подпись, а модель её не прислала: только
                        // теперь подставляем заглушку, а не заранее всем запросам.
                        signatureFallback = true
                    }
                    attempt++
                    val pause = backoffMillis(attempt)
                    // 429 (лимит запросов): отдельный индикатор ожидания снятия ограничения.
                    val retryText = if (result.message.contains("429")) {
                        "Лимит запросов, ожидаю снятия ограничения"
                    } else {
                        result.message
                    }
                    listener?.onRetry(retryText, pause)
                    // Стоп во время ожидания должен прервать цикл, а не запустить
                    // запрос заново уже после нажатия кнопки.
                    if (waitForRetry(pause, shouldStop)) return@withContext AIResponseResult.Cancelled
                    continue
                }
                return@withContext result
            } catch (e: IOException) {
                if (call.isCanceled()) return@withContext AIResponseResult.Cancelled
                if (shouldStop()) return@withContext AIResponseResult.Cancelled
                if (attempt < MAX_RETRIES) {
                    attempt++
                    val pause = backoffMillis(attempt)
                    listener?.onRetry("Сеть недоступна, повтор через ${pause / 1000} с", pause)
                    if (waitForRetry(pause, shouldStop)) return@withContext AIResponseResult.Cancelled
                    continue
                }
                return@withContext AIResponseResult.Error(
                    "Сетевая ошибка: ${e.localizedMessage ?: "не удалось подключиться к серверу"}"
                )
            } catch (e: JSONException) {
                // Битый JSON от сервера — сырой текст исключения с куском
                // ответа в чат не тащим, только понятное сообщение.
                return@withContext AIResponseResult.Error(
                    "Ответ сервера не распознан (битый JSON). Повторите запрос."
                )
            } catch (e: CancellationException) {
                call.cancel()
                throw e
            } catch (e: Exception) {
                return@withContext AIResponseResult.Error(
                    "Ошибка обработки ответа: ${e.localizedMessage}"
                )
            } finally {
                activeCall = null
            }
        }

        AIResponseResult.Error("Превышено количество попыток запроса к API.")
    }

    /**
     * Обёртка над разбором SSE: заводит сторожа потока и превращает зависание
     * в обычную retryable-ошибку, а не в вечное ожидание.
     */
    private fun executeStreaming(
        call: Call,
        listener: StreamListener?,
        signatureFallback: Boolean,
        metrics: GenerationMetrics?
    ): AIResponseResult {
        val watchdog = StreamWatchdog()
        val emitted = AtomicBoolean(false)
        watchdog.start(call)
        CrashReportManager.log("API", "Стрим начат")
        try {
            val result = executeStreamingInner(call, listener, signatureFallback, metrics, watchdog, emitted)
            if (watchdog.stalled) {
                CrashReportManager.log(
                    "API",
                    "Поток завис: ${STREAM_STALL_TIMEOUT_MS / 1000} с без полезных данных"
                )
                val canRetry = !emitted.get()
                return AIResponseResult.Error(
                    if (canRetry) {
                        "Модель молчит уже ${STREAM_STALL_TIMEOUT_MS / 1000} секунд. Повторяю запрос."
                    } else {
                        "Поток оборвался после части ответа (${STREAM_STALL_TIMEOUT_MS / 1000} с тишины)."
                    },
                    retryable = canRetry
                )
            }
            CrashReportManager.log("API", "Стрим завершён: ${result::class.simpleName}")
            return result
        } catch (e: IOException) {
            if (watchdog.stalled) {
                CrashReportManager.log(
                    "API",
                    "Поток завис: ${STREAM_STALL_TIMEOUT_MS / 1000} с без полезных данных"
                )
                val canRetry = !emitted.get()
                return AIResponseResult.Error(
                    if (canRetry) {
                        "Модель молчит уже ${STREAM_STALL_TIMEOUT_MS / 1000} секунд. Повторяю запрос."
                    } else {
                        "Поток оборвался после части ответа (${STREAM_STALL_TIMEOUT_MS / 1000} с тишины)."
                    },
                    retryable = canRetry
                )
            }
            throw e
        } finally {
            watchdog.stop()
        }
    }

    /** Разбирает SSE-поток: content уходит в UI по мере поступления, tool_calls склеиваются по index/id. */
    private fun executeStreamingInner(
        call: Call,
        listener: StreamListener?,
        signatureFallback: Boolean,
        metrics: GenerationMetrics?,
        watchdog: StreamWatchdog,
        emitted: AtomicBoolean
    ): AIResponseResult {
        val content = StringBuilder()
        val reasoning = StringBuilder()
        val toolCallSlots = sortedMapOf<Int, ToolCallAccumulator>()

        call.execute().use { response ->
            captureRateLimits(response)
            if (!response.isSuccessful) {
                val errorBody = response.body?.string().orEmpty()
                return withEmitted(httpError(response.code, errorBody, call), emitted.get())
            }

            val responseBody = response.body
                ?: return AIResponseResult.Error("Пустой ответ от сервера.")

            val source = responseBody.source()
            while (true) {
                val line = source.readUtf8Line() ?: break
                if (line.isEmpty() || !line.startsWith("data:")) continue

                val payload = line.substring(5).trim()
                if (payload.isEmpty()) continue
                if (payload == DONE_SENTINEL) break

                val chunk = try {
                    JSONObject(payload)
                } catch (e: Exception) {
                    continue
                }

                // OpenRouter и часть прокси присылают ошибку отдельным SSE-чанком
                // без choices. Раньше он молча игнорировался, и ход заканчивался
                // пустым ответом без понятной причины.
                val streamErrorObj = chunk.optJSONObject("error")
                val streamErrorText = when {
                    streamErrorObj != null -> streamErrorObj.optString("message")
                        .ifBlank { streamErrorObj.toString() }
                    else -> chunk.optString("error").takeIf { it.isNotBlank() }
                }
                if (!streamErrorText.isNullOrBlank()) {
                    val code = streamErrorObj?.optInt("code", 0) ?: 0
                    val prefix = if (code > 0) "Ошибка провайдера ($code)" else "Ошибка провайдера"
                    return AIResponseResult.Error("$prefix: $streamErrorText")
                }

                // Чанк с usage приходит отдельно и с пустым choices — читаем до разбора choices
                val usage = chunk.optJSONObject("usage")
                if (usage != null && metrics != null) {
                    val prompt = usage.optInt("prompt_tokens", 0)
                    if (prompt > 0) metrics.promptTokens = prompt
                    val completion = usage.optInt("completion_tokens", 0)
                    if (completion > 0) {
                        metrics.completionTokens = completion
                    }
                }
                if (usage != null) watchdog.touch()

                val choices = chunk.optJSONArray("choices") ?: continue
                val choice0 = choices.optJSONObject(0) ?: continue
                val choiceFinishReason = choice0.optString("finish_reason")
                if (choiceFinishReason.isNotBlank() && metrics?.finishReason == null) {
                    metrics?.finishReason = choiceFinishReason
                }

                val delta = choice0.optJSONObject("delta") ?: continue

                val now = System.currentTimeMillis()

                // Размышления thinking-моделей: у OpenRouter это reasoning
                // или reasoning_details, у DeepSeek — reasoning_content.
                val reasoningPiece = extractReasoningText(delta)
                if (reasoningPiece != null) {
                    reasoning.append(reasoningPiece)
                    metrics?.noteReasoning(reasoningPiece, now)
                    listener?.onReasoningDelta(reasoningPiece)
                    watchdog.touch()
                }

                (delta.opt("content") as? String)?.takeIf { it.isNotEmpty() }?.let { piece ->
                    metrics?.noteContent(now)
                    content.append(piece)
                    emitted.set(true)
                    listener?.onTextDelta(piece)
                    watchdog.touch()
                }

                val deltaExtra = delta.optJSONObject("extra_content")
                    ?: choice0.optJSONObject("extra_content")
                    ?: chunk.optJSONObject("extra_content")

                val deltaSig = (delta.opt("thought_signature") as? String)?.takeIf { it.isNotBlank() }
                    ?: (delta.opt("thoughtSignature") as? String)?.takeIf { it.isNotBlank() }
                    ?: deltaExtra?.optJSONObject("google")?.optString("thought_signature")?.takeIf { it.isNotBlank() }
                    ?: deltaExtra?.optString("thought_signature")?.takeIf { it.isNotBlank() }

                val deltaToolCalls = delta.optJSONArray("tool_calls")
                if (deltaToolCalls != null) {
                    watchdog.touch()
                    for (index in 0 until deltaToolCalls.length()) {
                        val item = deltaToolCalls.optJSONObject(index) ?: continue
                        val hasIndex = item.has("index")
                        val itemIndex = if (hasIndex) item.optInt("index", -1) else -1
                        val itemId = (item.opt("id") as? String)?.takeIf { it.isNotBlank() }

                        val function = item.optJSONObject("function")
                        val incomingName = (function?.opt("name") as? String)?.takeIf { it.isNotEmpty() }

                        val accumulator = when {
                            itemIndex >= 0 -> toolCallSlots.getOrPut(itemIndex) { ToolCallAccumulator() }
                            itemId != null -> {
                                toolCallSlots.values.firstOrNull { it.id == itemId }
                                    ?: toolCallSlots.getOrPut(toolCallSlots.size) { ToolCallAccumulator() }
                            }
                            toolCallSlots.isNotEmpty() -> {
                                val last = toolCallSlots.values.last()
                                // Параллельные вызовы без index/id: если в последнем слоте уже есть имя и
                                // накопленные аргументы, новый function.name начинает следующий слот.
                                if (incomingName != null && last.name.isNotBlank() && last.arguments.isNotEmpty()) {
                                    toolCallSlots.getOrPut(toolCallSlots.size) { ToolCallAccumulator() }
                                } else {
                                    last
                                }
                            }
                            else -> toolCallSlots.getOrPut(0) { ToolCallAccumulator() }
                        }

                        if (itemId != null && accumulator.id.isBlank()) {
                            accumulator.id = itemId
                        }

                        if (function != null) {
                            if (incomingName != null) {
                                if (accumulator.name.isBlank()) {
                                    accumulator.name = incomingName
                                    listener?.onToolCallStarted(incomingName)
                                } else if (incomingName != accumulator.name) {
                                    // Часть провайдеров стримит имя функции по частям, часть повторяет целиком.
                                    accumulator.name += incomingName
                                }
                            }
                            functionArgsDeltaToString(function)?.let { piece ->
                                accumulator.arguments.append(piece)
                            }
                        }

                        val itemExtra = item.optJSONObject("extra_content") ?: deltaExtra
                        if (itemExtra != null) {
                            accumulator.extraContent = itemExtra
                            val sig = itemExtra.optJSONObject("google")?.optString("thought_signature")?.takeIf { it.isNotBlank() }
                                ?: (itemExtra.opt("thought_signature") as? String)?.takeIf { it.isNotBlank() }
                            if (sig != null) {
                                accumulator.thoughtSignature = sig
                            }
                        }

                        val itemSig = (item.opt("thought_signature") as? String)?.takeIf { it.isNotBlank() }
                            ?: (item.opt("thoughtSignature") as? String)?.takeIf { it.isNotBlank() }
                            ?: deltaSig
                        if (itemSig != null) {
                            accumulator.thoughtSignature = itemSig
                        }
                    }
                } else if (deltaSig != null && toolCallSlots.isNotEmpty()) {
                    toolCallSlots.values.last().thoughtSignature = deltaSig
                    if (deltaExtra != null) {
                        toolCallSlots.values.last().extraContent = deltaExtra
                    }
                }
            }
        }

        metrics?.finish()

        if (toolCallSlots.isEmpty()) {
            val text = content.toString()
            return if (text.isBlank()) {
                if (metrics?.finishReason == "length") {
                    AIResponseResult.Error(
                        "Модель израсходовала лимит вывода на размышления и не оставила текста. " +
                                "Увеличь лимит вывода или выключи «Думать».",
                        retryable = false
                    )
                } else {
                    AIResponseResult.Error("Модель вернула пустой ответ.", retryable = !emitted.get())
                }
            } else {
                AIResponseResult.TextResult(text)
            }
        }
        return buildToolCallResult(content.toString(), toolCallSlots, signatureFallback, reasoning.toString())
    }

    private fun executeBlocking(
        call: Call,
        signatureFallback: Boolean,
        metrics: GenerationMetrics?
    ): AIResponseResult {
        call.execute().use { response ->
            captureRateLimits(response)
            val responseBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                return httpError(response.code, responseBody, call)
            }

            val json = JSONObject(responseBody)
            val choices = json.optJSONArray("choices")
            if (choices == null || choices.length() == 0) {
                return AIResponseResult.Error("Получен пустой ответ от модели.")
            }

            json.optJSONObject("usage")?.let { usage ->
                if (metrics != null) {
                    val prompt = usage.optInt("prompt_tokens", 0)
                    if (prompt > 0) metrics.promptTokens = prompt
                    val completion = usage.optInt("completion_tokens", 0)
                    if (completion > 0) metrics.completionTokens = completion
                }
            }

            val choice0 = choices.getJSONObject(0)
            val message = choice0.getJSONObject("message")

            // Размышления thinking-модели приходят в самом сообщении
            val reasoning = extractReasoningText(message)
            if (!reasoning.isNullOrBlank() && metrics != null) {
                val now = System.currentTimeMillis()
                metrics.noteReasoning(reasoning, now)
            }
            metrics?.finish()

            val toolCallsJson = message.optJSONArray("tool_calls")
            val messageExtra = message.optJSONObject("extra_content")
            val messageSig = messageExtra?.optJSONObject("google")?.optString("thought_signature")?.takeIf { it.isNotBlank() }
                ?: messageExtra?.optString("thought_signature")?.takeIf { it.isNotBlank() }
                ?: message.optString("thought_signature").takeIf { it.isNotBlank() }

            if (toolCallsJson != null && toolCallsJson.length() > 0) {
                val calls = mutableListOf<ToolCall>()
                var firstSig: String? = messageSig

                for (index in 0 until toolCallsJson.length()) {
                    val item = toolCallsJson.getJSONObject(index)
                    val function = item.getJSONObject("function")

                    var sig = item.optJSONObject("extra_content")?.optJSONObject("google")?.optString("thought_signature")?.takeIf { it.isNotBlank() }
                        ?: item.optJSONObject("extra_content")?.optString("thought_signature")?.takeIf { it.isNotBlank() }
                        ?: item.optString("thought_signature").takeIf { it.isNotBlank() }
                        ?: messageSig

                    if (sig.isNullOrBlank() && signatureFallback) {
                        sig = GEMINI_THOUGHT_SIGNATURE_BYPASS
                    }
                    if (firstSig == null && !sig.isNullOrBlank()) {
                        firstSig = sig
                    }

                    if (!sig.isNullOrBlank()) {
                        val extra = item.optJSONObject("extra_content") ?: JSONObject()
                        val google = extra.optJSONObject("google") ?: JSONObject()
                        google.put("thought_signature", sig)
                        extra.put("google", google)
                        item.put("extra_content", extra)
                        item.put("thought_signature", sig)
                    }

                    // Нормализуем id и записываем обратно в echo: пустой id
                    // (Gemini такое присылает) роняет следующий запрос с
                    // 400 function_response.name — echo и tool-ответ обязаны
                    // нести один и тот же непустой id.
                    val callId = (item.opt("id") as? String).orEmpty()
                        .ifBlank { "call_${System.currentTimeMillis()}_$index" }
                    item.put("id", callId)

                    calls.add(
                        ToolCall(
                            id = callId,
                            name = function.getString("name"),
                            arguments = functionArgsToString(function),
                            thoughtSignature = sig,
                            extraContent = item.optJSONObject("extra_content")
                        )
                    )
                }

                if (firstSig != null && !message.has("extra_content")) {
                    message.put(
                        "extra_content",
                        JSONObject().put("google", JSONObject().put("thought_signature", firstSig))
                    )
                }

                return AIResponseResult.ToolCallsResult(message, calls)
            }

            return AIResponseResult.TextResult(message.optString("content", ""))
        }
    }

    /**
     * Извлекает кусок аргументов из SSE-дельты без потери пробельных токенов (`" "`, `"\n"`, `"\t"`)
     * и литеральных фрагментов `"{}"`.
     */
    private fun functionArgsDeltaToString(function: JSONObject): String? {
        return when (val args = function.opt("arguments")) {
            is String -> args.takeIf { it.isNotEmpty() }
            is JSONObject, is JSONArray -> args.toString()
            else -> null
        }
    }

    /**
     * Аргументы вызова в строку: Gemini иногда отдаёт arguments объектом,
     * а не строкой — приводим к JSON-строке вместо потери.
     */
    private fun functionArgsToString(function: JSONObject): String {
        return when (val args = function.opt("arguments")) {
            is String -> args.ifBlank { "{}" }
            is JSONObject, is JSONArray -> args.toString()
            else -> "{}"
        }
    }

    private fun buildToolCallResult(
        text: String,
        slots: Map<Int, ToolCallAccumulator>,
        signatureFallback: Boolean,
        reasoningText: String = ""
    ): AIResponseResult {
        val calls = mutableListOf<ToolCall>()
        val jsonCalls = JSONArray()
        var firstSig: String? = null

        slots.forEach { (slot, accumulator) ->
            val name = accumulator.name
            if (name.isBlank()) return@forEach
            val id = accumulator.id.ifBlank { "call_${System.currentTimeMillis()}_$slot" }
            val arguments = accumulator.arguments.toString().ifBlank { "{}" }

            var sig = accumulator.thoughtSignature
            if (sig.isNullOrBlank() && signatureFallback) {
                sig = GEMINI_THOUGHT_SIGNATURE_BYPASS
            }
            if (firstSig == null && !sig.isNullOrBlank()) {
                firstSig = sig
            }

            val extra = accumulator.extraContent ?: if (!sig.isNullOrBlank()) {
                JSONObject().put("google", JSONObject().put("thought_signature", sig))
            } else null

            calls.add(
                ToolCall(
                    id = id,
                    name = name,
                    arguments = arguments,
                    thoughtSignature = sig,
                    extraContent = extra
                )
            )

            val callJson = JSONObject().apply {
                put("id", id)
                put("type", "function")
                put(
                    "function",
                    JSONObject().apply {
                        put("name", name)
                        put("arguments", arguments)
                    }
                )
                if (extra != null) {
                    put("extra_content", extra)
                }
                if (!sig.isNullOrBlank()) {
                    put("thought_signature", sig)
                }
            }
            jsonCalls.put(callJson)
        }

        if (calls.isEmpty()) {
            return AIResponseResult.Error("Модель запросила инструмент без имени.")
        }

        val assistantMessage = JSONObject().apply {
            put("role", "assistant")
            put("content", text)
            put("tool_calls", jsonCalls)
            // DeepSeek в thinking-режиме строго требует возвращать reasoning_content
            // у assistant-сообщений с tool_calls; для других провайдеров sanitizeMessages
            // убирает это поле перед отправкой.
            if (reasoningText.isNotBlank()) {
                put("reasoning_content", reasoningText)
            }
            if (firstSig != null) {
                put(
                    "extra_content",
                    JSONObject().put("google", JSONObject().put("thought_signature", firstSig))
                )
            }
        }
        return AIResponseResult.ToolCallsResult(assistantMessage, calls)
    }

    /**
     * Проверяет историю сообщений перед отправкой.
     * Для Gemini гарантирует наличие thought_signature у всех tool_calls в роли assistant.
     */
    private fun sanitizeMessages(
        messages: JSONArray,
        isGemini: Boolean,
        forceSkipValidator: Boolean,
        isDeepSeek: Boolean = false,
        allowTools: Boolean = true
    ): JSONArray {
        val output = JSONArray()
        for (i in 0 until messages.length()) {
            val msg = messages.optJSONObject(i) ?: continue
            val copy = JSONObject(msg.toString())
            val role = copy.optString("role")

            if (!isDeepSeek) {
                copy.remove("reasoning_content")
            }

            if (!allowTools) {
                // Если провайдер не принимает tools (или запрос планировочный),
                // переводим tool_calls и role="tool" в обычный текст, чтобы не ловить 400.
                if (role == "tool") {
                    val toolName = copy.optString("name").ifBlank { "tool" }
                    val toolBody = copy.optString("content").take(1_200)
                    if (toolBody.isNotBlank()) {
                        output.put(
                            JSONObject().apply {
                                put("role", "user")
                                put("content", "[Результат инструмента $toolName]: $toolBody")
                            }
                        )
                    }
                    continue
                }
                if (role == "assistant" && copy.has("tool_calls")) {
                    val toolCalls = copy.optJSONArray("tool_calls")
                    copy.remove("tool_calls")
                    copy.remove("extra_content")
                    val existing = copy.optString("content").trim()
                    if (existing.isBlank()) {
                        val names = buildList {
                            if (toolCalls != null) {
                                for (k in 0 until toolCalls.length()) {
                                    val name = toolCalls.optJSONObject(k)
                                        ?.optJSONObject("function")
                                        ?.optString("name")
                                        .orEmpty()
                                    if (name.isNotBlank()) add(name)
                                }
                            }
                        }
                        if (names.isEmpty()) continue
                        copy.put("content", "[Вызваны инструменты: ${names.joinToString(", ")}]")
                    }
                }
            }

            if (isGemini && allowTools && role == "assistant") {
                val toolCalls = copy.optJSONArray("tool_calls")
                if (toolCalls != null && toolCalls.length() > 0) {
                    var defaultSig: String? = null
                    for (j in 0 until toolCalls.length()) {
                        val tc = toolCalls.optJSONObject(j) ?: continue

                        val sig = if (forceSkipValidator) {
                            GEMINI_THOUGHT_SIGNATURE_BYPASS
                        } else {
                            tc.optJSONObject("extra_content")?.optJSONObject("google")?.optString("thought_signature")?.takeIf { it.isNotBlank() }
                                ?: tc.optJSONObject("extra_content")?.optString("thought_signature")?.takeIf { it.isNotBlank() }
                                ?: tc.optString("thought_signature").takeIf { it.isNotBlank() }
                                ?: copy.optJSONObject("extra_content")?.optJSONObject("google")?.optString("thought_signature")?.takeIf { it.isNotBlank() }
                                ?: copy.optJSONObject("extra_content")?.optString("thought_signature")?.takeIf { it.isNotBlank() }
                        }

                        if (!sig.isNullOrBlank()) {
                            if (defaultSig == null) defaultSig = sig
                            val extra = tc.optJSONObject("extra_content") ?: JSONObject()
                            val google = extra.optJSONObject("google") ?: JSONObject()
                            google.put("thought_signature", sig)
                            extra.put("google", google)
                            tc.put("extra_content", extra)
                            tc.put("thought_signature", sig)
                        }
                    }

                    if (!copy.has("extra_content") && defaultSig != null) {
                        copy.put(
                            "extra_content",
                            JSONObject().put("google", JSONObject().put("thought_signature", defaultSig))
                        )
                    }
                }
            }

            output.put(copy)
        }
        return output
    }

    private fun httpError(code: Int, body: String, call: Call): AIResponseResult {
        if (call.isCanceled()) return AIResponseResult.Cancelled

        // Сырой JSON/HTML в плашку чата не вываливаем — только понятный текст.
        val details = try {
            val json = JSONObject(body)
            val errorObj = json.optJSONObject("error")
            val mainMsg = errorObj?.optString("message")?.takeIf { it.isNotBlank() }
                ?: json.optString("message").takeIf { it.isNotBlank() }
                ?: json.optString("error").takeIf { it.isNotBlank() }
                ?: errorObj?.optString("error")?.takeIf { it.isNotBlank() }
                ?: json.optString("detail").takeIf { it.isNotBlank() }
                ?: errorObj?.optString("detail")?.takeIf { it.isNotBlank() }
                ?: json.optJSONArray("detail")?.let { arr ->
                    val list = mutableListOf<String>()
                    for (i in 0 until arr.length()) {
                        val d = arr.optJSONObject(i)
                        val msg = d?.optString("msg") ?: arr.optString(i)
                        if (msg.isNotBlank()) list.add(msg)
                    }
                    if (list.isNotEmpty()) list.joinToString("; ") else null
                }
                ?: json.optString("error_description").takeIf { it.isNotBlank() }
                ?: json.optString("msg").takeIf { it.isNotBlank() }

            val violations = errorObj?.optJSONArray("details")?.let { arr ->
                val list = mutableListOf<String>()
                for (i in 0 until arr.length()) {
                    val d = arr.optJSONObject(i) ?: continue
                    val fv = d.optJSONArray("fieldViolations") ?: continue
                    for (j in 0 until fv.length()) {
                        val v = fv.optJSONObject(j) ?: continue
                        val desc = v.optString("description").takeIf { it.isNotBlank() }
                            ?: v.optString("field")
                        if (desc.isNotBlank()) list.add(desc)
                    }
                }
                if (list.isNotEmpty()) list.joinToString("; ") else null
            }

            when {
                mainMsg != null && violations != null && !mainMsg.contains(violations) -> "$mainMsg ($violations)"
                mainMsg != null -> mainMsg
                violations != null -> violations
                else -> null
            }
        } catch (_: Exception) {
            null
        } ?: body.take(300).trim().takeIf {
            it.isNotBlank() && !it.startsWith("<")
        }?.let { raw ->
            raw.removePrefix("{").removeSuffix("}").trim()
        }

        val isThoughtSignatureError = details?.contains("thought_signature", ignoreCase = true) == true

        // Провайдер назвал поле, которого не знает. Формат у Google свой
        // (error.details[].fieldViolations[].description), у остальных — текст.
        val unknownField = if (code == 400) extractUnknownField(body) else null

        return when {
            unknownField != null -> AIResponseResult.Error(
                "Провайдер не принял параметр «$unknownField». " +
                        "Запрос повторяется без него.",
                optionalField = unknownField,
                retryable = true
            )
            code == 400 && details != null ->
                AIResponseResult.Error("Ошибка запроса (400): $details")
            code == 400 ->
                AIResponseResult.Error("Ошибка запроса (400): сервер не принял параметры вызова. Проверьте модель и параметры в настройках.")
            code == 401 -> {
                val host = call.request().url.host
                AIResponseResult.Error(
                    "Ошибка авторизации (401) на $host. Ключ не подошёл этому провайдеру: " +
                            "проверьте, что он от этого сервиса, а не от другого, и что Base URL совпадает."
                )
            }
            code == 403 -> AIResponseResult.Error(
                if (details != null) "Доступ запрещён (403): $details"
                else "Доступ запрещён (403). Проверьте ключ и доступ модели."
            )
            code == 404 -> AIResponseResult.Error(
                if (details != null) "Эндпоинт или модель не найдены (404): $details"
                else "Эндпоинт или модель не найдены (404). Проверьте Base URL и модель."
            )
            code == 429 -> AIResponseResult.Error(
                if (details != null) "Лимит запросов (429): $details"
                else "Лимит запросов исчерпан (429). Повторите запрос через несколько секунд.",
                retryable = true
            )
            code == 408 || code in 500..599 -> AIResponseResult.Error(
                if (details != null) "Временная ошибка сервера ($code): $details"
                else "Сервер временно недоступен ($code). Повторяю запрос…",
                retryable = true
            )
            isThoughtSignatureError -> AIResponseResult.Error("Ошибка API ($code): $details", retryable = true)
            details != null -> AIResponseResult.Error("Ошибка API ($code): $details")
            else -> AIResponseResult.Error("Ошибка сервера ($code): ответ не распознан, повторите запрос")
        }
    }

    /** Если часть ответа уже показана, повторять запрос нельзя — текст задвоится. */
    private fun withEmitted(result: AIResponseResult, emitted: Boolean): AIResponseResult =
        if (emitted && result is AIResponseResult.Error) result.copy(retryable = false) else result

    /**
     * Достаёт из тела ошибки имя поля, которое провайдер не знает.
     * Проверяются оба известных формата: Google (structured details) и текстовый.
     * Возвращается только имя из белого списка: убирать из запроса произвольное
     * поле, названное сервером, слишком рискованно.
     */
    private fun extractUnknownField(body: String): String? {
        val text = try {
            val json = JSONObject(body)
            val error = json.optJSONObject("error") ?: json
            val message = error.optString("message")
            val details = error.optJSONArray("details")
            buildString {
                append(message)
                if (details != null) {
                    for (i in 0 until details.length()) {
                        append(' ')
                        append(details.optJSONObject(i)?.toString().orEmpty())
                    }
                }
            }
        } catch (e: Exception) {
            body
        }

        val lowered = text.lowercase()
        if (lowered.contains("tools are not supported") ||
            lowered.contains("tool calling is not supported") ||
            lowered.contains("function calling is not supported") ||
            ((lowered.contains("tool") || lowered.contains("function")) &&
                    (lowered.contains("multimodal") || lowered.contains("image") || lowered.contains("vision")))
        ) {
            return "tools"
        }

        fun mentionsParam(param: String): Boolean =
            Regex("""(?<![a-z0-9_])${Regex.escape(param)}(?![a-z0-9_])""").containsMatchIn(lowered)

        if (mentionsParam("reasoning_effort") &&
            (lowered.contains("not supported") || lowered.contains("unsupported") ||
                    lowered.contains("invalid") || lowered.contains("unknown"))
        ) {
            return "reasoning_effort"
        }
        if (mentionsParam("reasoning") && !mentionsParam("reasoning_content") &&
            (lowered.contains("not supported") || lowered.contains("unsupported") ||
                    lowered.contains("invalid") || lowered.contains("unknown"))
        ) {
            return "reasoning"
        }

        if (!lowered.contains("unknown name") &&
            !lowered.contains("unknown parameter") &&
            !lowered.contains("unrecognized") &&
            !lowered.contains("unexpected") &&
            !lowered.contains("unsupported") &&
            !lowered.contains("not supported")
        ) {
            return null
        }

        return OPTIONAL_PARAM_NAMES.firstOrNull { mentionsParam(it) }
    }

    /** Экспоненциальная пауза 3-6-10 с: лимит успевает отпустить, ожидание терпимое. */
    private fun backoffMillis(attempt: Int): Long =
        (3000L * (1L shl (attempt - 1))).coerceAtMost(10_000L)

    private fun resolveChatEndpoint(baseUrl: String, reverseProxyUrl: String): String {
        val target = com.runner.app.util.UrlSanitizer.sanitizeBaseUrl(
            if (reverseProxyUrl.isNotBlank()) reverseProxyUrl else baseUrl
        )
        return when {
            target.endsWith("/chat/completions") -> target
            target.endsWith("/v1") -> "$target/chat/completions"
            else -> "$target/chat/completions"
        }
    }

    /**
     * Проверка связи с прокси или официальным API.
     * Замеряет пинг (latency), проверяет доступность хоста и валидность ключа/заголовков.
     */
    suspend fun testConnection(
        targetUrl: String,
        apiKey: String = "",
        timeoutSeconds: Int = 15,
        customHeaders: String = "",
        providerName: String = ""
    ): ConnectionTestResult = withContext(Dispatchers.IO) {
        val cleanUrl = com.runner.app.util.UrlSanitizer.sanitizeBaseUrl(targetUrl)
        val providerPrefix = if (providerName.isNotBlank()) "$providerName: " else ""
        if (cleanUrl.isBlank()) {
            return@withContext ConnectionTestResult(
                isSuccess = false,
                isReachable = false,
                statusCode = null,
                latencyMs = 0L,
                message = "${providerPrefix}Адрес не указан",
                targetEndpoint = ""
            )
        }

        val testEndpoint = resolvePingUrl(cleanUrl)
        val parsedHeaders = parseCustomHeaders(customHeaders)
        val timeoutSec = timeoutSeconds.coerceIn(5, 120).toLong()

        val testClient = client.newBuilder()
            .connectTimeout(timeoutSec.coerceAtMost(30), TimeUnit.SECONDS)
            .readTimeout(timeoutSec, TimeUnit.SECONDS)
            .writeTimeout(timeoutSec.coerceAtMost(30), TimeUnit.SECONDS)
            .callTimeout(timeoutSec + 2, TimeUnit.SECONDS)
            .build()

        val request = try {
            val requestBuilder = Request.Builder()
                .url(testEndpoint)
                .get()
                .addHeader("Accept", "application/json")
                .addHeader("HTTP-Referer", "https://github.com/ArddMobX/Runner")
                .addHeader("X-Title", "Runner Android Agent")

            val cleanApiKey = com.runner.app.util.UrlSanitizer.sanitizeHeaderValue(apiKey)
            if (cleanApiKey.isNotBlank()) {
                requestBuilder.addHeader("Authorization", "Bearer $cleanApiKey")
                if (cleanUrl.contains("googleapis.com", ignoreCase = true)) {
                    requestBuilder.addHeader("x-goog-api-key", cleanApiKey)
                }
            }

            parsedHeaders.forEach { (name, value) ->
                requestBuilder.header(
                    com.runner.app.util.UrlSanitizer.sanitizeHeaderValue(name),
                    com.runner.app.util.UrlSanitizer.sanitizeHeaderValue(value)
                )
            }
            requestBuilder.build()
        } catch (e: Exception) {
            return@withContext ConnectionTestResult(
                isSuccess = false,
                isReachable = false,
                statusCode = null,
                latencyMs = 0L,
                message = "${providerPrefix}Некорректный адрес URL или символы в ключе/заголовках: ${e.localizedMessage ?: cleanUrl}",
                targetEndpoint = testEndpoint
            )
        }

        val start = System.currentTimeMillis()
        try {
            testClient.newCall(request).execute().use { response ->
                val latencyMs = System.currentTimeMillis() - start
                val code = response.code

                when {
                    code in 200..299 -> ConnectionTestResult(
                        isSuccess = true,
                        isReachable = true,
                        statusCode = code,
                        latencyMs = latencyMs,
                        message = "${providerPrefix}Подключено · $code OK · $latencyMs мс",
                        targetEndpoint = testEndpoint
                    )
                    code == 401 -> ConnectionTestResult(
                        isSuccess = false,
                        isReachable = true,
                        statusCode = code,
                        latencyMs = latencyMs,
                        message = "${providerPrefix}Сервер ответил ($latencyMs мс) · 401 Unauthorized (проверьте ключ)",
                        targetEndpoint = testEndpoint
                    )
                    code == 403 -> ConnectionTestResult(
                        isSuccess = false,
                        isReachable = true,
                        statusCode = code,
                        latencyMs = latencyMs,
                        message = "${providerPrefix}Сервер ответил ($latencyMs мс) · 403 Forbidden (доступ ограничен)",
                        targetEndpoint = testEndpoint
                    )
                    code == 404 -> ConnectionTestResult(
                        // Сервер ответил, значит он доступен. Но работоспособной
                        // связку назвать нельзя: эндпоинта нет и запросы упадут.
                        isSuccess = false,
                        isReachable = true,
                        statusCode = code,
                        latencyMs = latencyMs,
                        message = "${providerPrefix}Сервер отвечает, но эндпоинт не найден (404). " +
                                "Проверьте Base URL: возможно, он указан без /v1 или с лишним путём.",
                        targetEndpoint = testEndpoint
                    )
                    code == 405 -> ConnectionTestResult(
                        isSuccess = false,
                        isReachable = true,
                        statusCode = code,
                        latencyMs = latencyMs,
                        message = "${providerPrefix}Сервер доступен, но метод не поддерживается (405). " +
                                "Проверьте адрес: он должен указывать на OpenAI-совместимый эндпоинт.",
                        targetEndpoint = testEndpoint
                    )
                    code == 429 -> ConnectionTestResult(
                        isSuccess = false,
                        isReachable = true,
                        statusCode = code,
                        latencyMs = latencyMs,
                        message = "${providerPrefix}Сервер ответил ($latencyMs мс) · 429 Превышен лимит запросов",
                        targetEndpoint = testEndpoint
                    )
                    else -> ConnectionTestResult(
                        isSuccess = false,
                        isReachable = true,
                        statusCode = code,
                        latencyMs = latencyMs,
                        message = "${providerPrefix}Сервер ответил · HTTP $code · $latencyMs мс",
                        targetEndpoint = testEndpoint
                    )
                }
            }
        } catch (e: java.net.SocketTimeoutException) {
            val latencyMs = System.currentTimeMillis() - start
            ConnectionTestResult(
                isSuccess = false,
                isReachable = false,
                statusCode = null,
                latencyMs = latencyMs,
                message = "${providerPrefix}Таймаут ($timeoutSeconds с), сервер не ответил",
                targetEndpoint = testEndpoint
            )
        } catch (e: java.net.UnknownHostException) {
            ConnectionTestResult(
                isSuccess = false,
                isReachable = false,
                statusCode = null,
                latencyMs = 0L,
                message = "Ошибка DNS: хост не найден (${e.message ?: "недоступен"})",
                targetEndpoint = testEndpoint
            )
        } catch (e: java.net.ConnectException) {
            ConnectionTestResult(
                isSuccess = false,
                isReachable = false,
                statusCode = null,
                latencyMs = 0L,
                message = "Соединение отклонено сервером",
                targetEndpoint = testEndpoint
            )
        } catch (e: javax.net.ssl.SSLException) {
            ConnectionTestResult(
                isSuccess = false,
                isReachable = false,
                statusCode = null,
                latencyMs = 0L,
                message = "Ошибка SSL/TLS: ${e.localizedMessage ?: "не доверенный сертификат"}",
                targetEndpoint = testEndpoint
            )
        } catch (e: IOException) {
            val latencyMs = System.currentTimeMillis() - start
            ConnectionTestResult(
                isSuccess = false,
                isReachable = false,
                statusCode = null,
                latencyMs = latencyMs,
                message = "Сетевая ошибка: ${e.localizedMessage ?: "сбой соединения"}",
                targetEndpoint = testEndpoint
            )
        } catch (e: Exception) {
            ConnectionTestResult(
                isSuccess = false,
                isReachable = false,
                statusCode = null,
                latencyMs = 0L,
                message = "Ошибка: ${e.localizedMessage ?: "неизвестный сбой"}",
                targetEndpoint = testEndpoint
            )
        }
    }

    private fun captureRateLimits(response: Response) {
        val headers = response.headers
        fun intHeader(name: String): Int? =
            headers[name]?.trim()?.toIntOrNull()

        val info = RateLimitInfo(
            remainingRequests = intHeader("x-ratelimit-remaining-requests"),
            limitRequests = intHeader("x-ratelimit-limit-requests"),
            resetRequests = headers["x-ratelimit-reset-requests"]?.trim(),
            remainingTokens = intHeader("x-ratelimit-remaining-tokens"),
            limitTokens = intHeader("x-ratelimit-limit-tokens"),
            resetTokens = headers["x-ratelimit-reset-tokens"]?.trim()
        )
        if (info.hasAny) {
            RateLimitStore.update(response.request.url.host, info)
        }
    }

    private fun resolvePingUrl(target: String): String {
        val trimmed = target.trim().trimEnd('/')
        return when {
            trimmed.endsWith("/chat/completions") -> trimmed
            trimmed.endsWith("/models") -> trimmed
            trimmed.endsWith("/v1") -> "$trimmed/models"
            trimmed.endsWith("/openai") -> "$trimmed/models"
            !trimmed.contains("/models") && !trimmed.contains("/chat/completions") -> "$trimmed/models"
            else -> trimmed
        }
    }

    /**
     * Ожидание между ретраями с проверкой «пользователь нажал Стоп».
     * Обычный delay здесь не годится: Stop не отменяет корутину (иначе не
     * сохранить уже сгенерированный текст), значит проверять надо самим.
     */
    private suspend fun waitForRetry(totalMs: Long, shouldStop: () -> Boolean): Boolean {
        // true — ожидание прервано пользователем.
        var waited = 0L
        while (waited < totalMs) {
            if (shouldStop()) return true
            val tick = minOf(RETRY_TICK_MS, totalMs - waited)
            delay(tick)
            waited += tick
        }
        return shouldStop()
    }

    /**
     * Отбрасывает старые сообщения, чтобы запрос влезал в бюджет символов.
     *
     * Три правила, без которых провайдер отвечает 400:
     * 1. system-сообщение остаётся всегда;
     * 2. хвост диалога (от последнего сообщения пользователя) сохраняется целиком —
     *    именно он нужен для продолжения работы;
     * 3. assistant с tool_calls и его ответы tool — неделимая группа: нельзя
     *    оставить tool-ответ без запроса или запрос без ответов.
     */
    internal fun estimateMessageBudgetSize(message: JSONObject): Int {
        val content = message.opt("content")
        if (content !is JSONArray) {
            return message.toString().toByteArray(Charsets.UTF_8).size + 1
        }
        var size = 32
        for (j in 0 until content.length()) {
            val part = content.optJSONObject(j)
            val url = part?.optJSONObject("image_url")?.optString("url").orEmpty()
            size += if (part?.optString("type") == "image_url" && url.startsWith("data:")) {
                IMAGE_BUDGET_EQUIVALENT_CHARS
            } else {
                (content.opt(j)?.toString() ?: "").toByteArray(Charsets.UTF_8).size + 2
            }
        }
        return size
    }

    internal fun trimMessagesToBudget(messages: JSONArray, budgetChars: Int): JSONArray {
        if (budgetChars <= 0 || messages.length() <= 1) return messages

        val all = (0 until messages.length()).mapNotNull { messages.optJSONObject(it) }
        if (all.size != messages.length()) return messages

        // Считаем размер каждого сообщения один раз (O(N) вместо O(N^2) сериализаций).
        val itemSizes = IntArray(all.size) { idx ->
            estimateMessageBudgetSize(all[idx])
        }
        var totalSize = 2 + itemSizes.sum()
        if (totalSize <= budgetChars) return messages

        // Последнее сообщение пользователя: всё от него и до конца — неприкосновенно.
        var tailStart = -1
        for (i in all.indices.reversed()) {
            if (all[i].optString("role") == "user") {
                tailStart = i
                break
            }
        }

        // Не разрываем подряд идущие user-сообщения (например, исходный запрос с фото + planNote).
        while (tailStart > 1 && all[tailStart - 1].optString("role") == "user") {
            tailStart--
        }

        // Границы групп tool_calls: ведущий assistant и следующие за ним tool-ответы.
        data class ToolGroup(val start: Int, val endInclusive: Int)

        val groups = mutableListOf<ToolGroup>()
        val inGroup = BooleanArray(all.size)
        var i = 0
        while (i < all.size) {
            val role = all[i].optString("role")
            if (role == "assistant" && (all[i].optJSONArray("tool_calls")?.length() ?: 0) > 0) {
                var j = i + 1
                while (j < all.size && all[j].optString("role") == "tool") j++
                if (j > i + 1) {
                    groups += ToolGroup(i, j - 1)
                    for (k in i until j) inGroup[k] = true
                }
                i = j
            } else {
                i++
            }
        }

        val keep = BooleanArray(all.size) { true }
        var anyDropped = false

        fun dropIndex(idx: Int) {
            if (keep[idx]) {
                keep[idx] = false
                totalSize -= itemSizes[idx]
                anyDropped = true
            }
        }

        // 1. Сначала вытесняем старую историю ДО последнего сообщения пользователя.
        i = 0
        while (i < all.size && totalSize > budgetChars) {
            val protected = i == 0 || (tailStart >= 0 && i >= tailStart)
            if (protected) {
                i++
                continue
            }

            if (inGroup[i]) {
                val group = groups.firstOrNull { it.start == i }
                if (group != null) {
                    val canDrop = (group.start..group.endInclusive).none { it == 0 || (tailStart >= 0 && it >= tailStart) }
                    if (canDrop) {
                        for (k in group.start..group.endInclusive) dropIndex(k)
                    }
                    i = group.endInclusive + 1
                    continue
                }
                dropIndex(i)
                i++
                continue
            }

            dropIndex(i)
            i++
        }

        // 2. Если один длинный ход (например, 20+ шагов Live-агента) сам превышает бюджет,
        // вытесняем старейшие завершённые tool-группы внутри хвоста, оставляя последний шаг.
        if (totalSize > budgetChars && tailStart >= 0) {
            val tailGroups = groups.filter { it.start > tailStart }
            for (gIdx in 0 until (tailGroups.size - 1).coerceAtLeast(0)) {
                if (totalSize <= budgetChars) break
                val group = tailGroups[gIdx]
                for (k in group.start..group.endInclusive) dropIndex(k)
            }
        }

        // 3. Не оставляем после system-сообщения ведущий assistant/tool без user:
        // Gemini, Anthropic и DeepSeek отклоняют последовательность [system, assistant, ...].
        val firstNonSystem = if (all.first().optString("role") == "system") 1 else 0
        var scan = firstNonSystem
        while (scan < all.size) {
            if (!keep[scan]) {
                scan++
                continue
            }
            val role = all[scan].optString("role")
            if (role == "user" || role == "system") break
            if (tailStart >= 0 && scan >= tailStart) break
            if (inGroup[scan]) {
                val group = groups.firstOrNull { it.start == scan }
                if (group != null) {
                    for (k in group.start..group.endInclusive) dropIndex(k)
                    scan = group.endInclusive + 1
                    continue
                }
            }
            dropIndex(scan)
            scan++
        }

        if (!anyDropped) return messages

        val kept = (0 until all.size).filter { keep[it] }.map { all[it] }
        return JSONArray().apply { kept.forEach { put(it) } }
    }

    private class ToolCallAccumulator {
        var id: String = ""
        var name: String = ""
        val arguments = StringBuilder()
        var extraContent: JSONObject? = null
        var thoughtSignature: String? = null
    }

    private companion object {
        const val MAX_RETRIES = 3
        const val DONE_SENTINEL = "[DONE]"
        const val GEMINI_THOUGHT_SIGNATURE_BYPASS = "skip_thought_signature_validator"

        /** Сколько необязательных полей разрешено убрать в одном запросе. */
        const val MAX_OPTIONAL_STRIPS = 4

        /** Сколько раз пробуем stream_options у незнакомого провайдера. */
        const val STREAM_USAGE_PROBE_ATTEMPTS = 2

        /**
         * Поля, которые разрешено убирать по жалобе провайдера. Белый список:
         * удалять из запроса произвольное поле, названное сервером, нельзя.
         */
        val OPTIONAL_PARAM_NAMES = listOf(
            "max_completion_tokens",
            "reasoning_effort",
            "stream_options",
            "tool_choice",
            "temperature",
            "max_tokens",
            "reasoning",
            "thinking",
            "tools"
        )

        /** Хосты, про которые точно известно, что stream_options они принимают. */
        val KNOWN_STREAM_USAGE_HOSTS = listOf(
            "openai.com", "groq.com", "openrouter.ai", "deepseek.com", "googleapis.com"
        )

        /**
         * Бюджет контекста в символах (не токенах: точного токенайзера здесь нет).
         * 600 КБ ≈ 150–200 тыс. токенов — с запасом влезает в окна современных
         * моделей (128k+), но не даёт длинной сессии вырасти безгранично и упасть
         * с 400 «context length exceeded».
         */
        const val DEFAULT_CONTEXT_BUDGET_CHARS = 600_000

        /** Эквивалент одной картинки в бюджете символов (~1 000 vision-токенов вместо 250 КБ base64). */
        const val IMAGE_BUDGET_EQUIVALENT_CHARS = 4_000

        /** Шаг ожидания между ретраями: чаще — и Стоп реагирует быстрее. */
        const val RETRY_TICK_MS = 120L
    }

}

/**
 * Сторож SSE-потока.
 *
 * OkHttp-таймаут следит за байтами, а не за смыслом: провайдер может слать
 * пустые keepalive-строки, и соединение будет жить вечно, пока модель молчит.
 * Сторож тикает раз в несколько секунд и отменяет вызов, если полезных
 * событий (текст, reasoning, tool-call) не было дольше [STREAM_STALL_TIMEOUT_MS].
 */
private class StreamWatchdog {

    @Volatile
    private var lastEventAt: Long = System.currentTimeMillis()

    @Volatile
    var stalled: Boolean = false
        private set

    private var future: ScheduledFuture<*>? = null

    fun start(call: Call) {
        future = streamWatchdogExecutor.scheduleWithFixedDelay(
            {
                if (System.currentTimeMillis() - lastEventAt > STREAM_STALL_TIMEOUT_MS) {
                    stalled = true
                    call.cancel()
                }
            },
            STREAM_WATCHDOG_TICK_MS,
            STREAM_WATCHDOG_TICK_MS,
            TimeUnit.MILLISECONDS
        )
    }

    /** Отметить полезное событие: поток жив, даже если это только reasoning. */
    fun touch() {
        lastEventAt = System.currentTimeMillis()
    }

    fun stop() {
        future?.cancel(false)
        future = null
    }
}

/*
 * 90 секунд — заведомо больше обычного «первого токена» даже у thinking-моделей
 * на большом контексте. Сторож нужен против keepalive-зависаний, а не против
 * медленного старта: обычный readTimeout OkHttp ловит мёртвое соединение раньше.
 */
private const val STREAM_STALL_TIMEOUT_MS = 90_000L
private const val STREAM_WATCHDOG_TICK_MS = 5_000L

private val streamWatchdogExecutor = Executors.newSingleThreadScheduledExecutor { runnable ->
    Thread(runnable, "runner-stream-watchdog").apply { isDaemon = true }
}
