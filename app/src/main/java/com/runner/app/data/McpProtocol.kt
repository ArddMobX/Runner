package com.runner.app.data

import org.json.JSONObject
import java.net.URI
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale

/**
 * Аннотации инструмента из спецификации MCP (2025-03-26).
 * Помогают Runner понять, безопасен ли вызов (readOnly) или разрушителен (destructive).
 */
data class McpToolAnnotations(
    val readOnlyHint: Boolean = false,
    val destructiveHint: Boolean = false,
    val idempotentHint: Boolean = false,
    val openWorldHint: Boolean = true
)

/**
 * Описание одного инструмента, полученного от MCP-сервера через `tools/list`.
 */
data class McpToolInfo(
    val name: String,
    val description: String = "",
    val inputSchemaJson: String = McpProtocol.DEFAULT_EMPTY_SCHEMA,
    val annotations: McpToolAnnotations = McpToolAnnotations()
)

/**
 * Конфигурация подключённого MCP-сервера (Streamable HTTP или legacy HTTP+SSE).
 * Хранится в зашифрованном виде в [McpServerStore] вместе с токеном и кэшем инструментов.
 */
data class McpServerConfig(
    val id: String,
    val name: String,
    val url: String,
    val enabled: Boolean = true,
    val authToken: String = "",
    val customHeaders: String = "",
    val requireConfirmation: Boolean = true,
    val tools: List<McpToolInfo> = emptyList(),
    val lastSyncedAt: Long = 0L,
    val lastError: String = ""
) {
    val isLocalEndpoint: Boolean get() = LocalEndpointPolicy.isLocalOrLanUrl(url)
    val hostLabel: String get() = extractHost(url).ifBlank { url.trim() }
}

data class McpCallOutcome(
    val text: String,
    val isError: Boolean = false
)

data class McpSyncResult(
    val serverName: String? = null,
    val protocolVersion: String? = null,
    val tools: List<McpToolInfo> = emptyList()
)

data class McpJsonRpcParsed(
    val id: String? = null,
    val result: Map<*, *>? = null,
    val errorCode: Int? = null,
    val errorMessage: String? = null
)

/**
 * Чистая (без Android/OkHttp зависимостей) реализация протокола Model Context Protocol (MCP):
 * - JSON-RPC 2.0 сериализация и разбор (Streamable HTTP 2025-03-26 и legacy SSE 2024-11-05);
 * - санитизация JSON Schema для совместимости с OpenAI / Gemini / Groq / DeepSeek;
 * - безопасные имена функций `mcp__<server>__<tool>` (строго `^[a-zA-Z0-9_-]{1,64}$`, без коллизий
 *   со встроенными инструментами Android);
 * - политика подтверждений на основе `annotations` (`readOnlyHint`, `destructiveHint`) и настройки сервера.
 */
object McpProtocol {

    const val PROTOCOL_VERSION = "2025-03-26"
    const val MCP_TOOL_PREFIX = "mcp__"
    const val MAX_TOOLS_PER_SERVER = 60
    const val MAX_TOTAL_ACTIVE_TOOLS = 80
    const val MAX_GENTLE_MODE_TOOLS = 16
    const val MAX_TOOL_OUTPUT_CHARS = 16_000
    const val MAX_LIST_PAGES = 5
    const val DEFAULT_EMPTY_SCHEMA = """{"type":"object","properties":{}}"""

    private val SAFE_SLUG_CHARS = Regex("""[^a-zA-Z0-9_-]+""")
    private val MULTI_UNDERSCORE = Regex("""_+""")

    fun isMcpToolName(toolName: String): Boolean =
        toolName.substringAfterLast(':').startsWith(MCP_TOOL_PREFIX)

    /**
     * Формирует валидное имя функции для LLM (`^[a-zA-Z0-9_-]{1,64}$`) с префиксом `mcp__`.
     * Всегда детерминировано для пары `(serverId, rawToolName)` и защищено коротким хешом
     * при усечении или не-ASCII символах.
     */
    fun qualifiedToolName(
        serverId: String,
        serverName: String,
        rawToolName: String
    ): String {
        val rawServerSlug = sanitizeSlug(serverName.ifBlank { serverId })
        val rawToolSlug = sanitizeSlug(rawToolName)

        val serverPart = if (rawServerSlug.isNotEmpty()) {
            rawServerSlug.take(16).trimEnd('_')
        } else {
            "srv_${shortHash(serverId, 4)}"
        }
        val toolPart = if (rawToolSlug.isNotEmpty()) {
            rawToolSlug
        } else {
            "tool_${shortHash(rawToolName, 6)}"
        }

        val candidate = "${MCP_TOOL_PREFIX}${serverPart}__${toolPart}"
        val needsDisambiguation =
            rawToolSlug != rawToolName.lowercase(Locale.ROOT) ||
                candidate.length > 64
        if (!needsDisambiguation) return candidate

        val suffix = "_${shortHash("$serverId::$rawToolName", 6)}"
        val maxPrefixLen = 64 - suffix.length
        val trimmedBase = candidate.take(maxPrefixLen).trimEnd('_')
        return trimmedBase + suffix
    }

    /**
     * Требует ли вызов MCP-инструмента подтверждения пользователя:
     * - `destructiveHint = true` → всегда опасная операция;
     * - `readOnlyHint = true` (и не destructive) → чтение без подтверждения;
     * - иначе → по настройке [McpServerConfig.requireConfirmation] (по умолчанию true).
     */
    fun requiresConfirmation(server: McpServerConfig, tool: McpToolInfo): Boolean = when {
        tool.annotations.destructiveHint -> true
        tool.annotations.readOnlyHint -> false
        else -> server.requireConfirmation
    }

    /** Может ли инструмент менять внешнее состояние (учитывается в Read-only и Dry-run режимах). */
    fun isMutatingTool(tool: McpToolInfo): Boolean =
        tool.annotations.destructiveHint || !tool.annotations.readOnlyHint

    /**
     * Очищает `inputSchema` от полей, на которые ругаются строгие валидаторы схем
     * (например `$schema`, `$id`), и гарантирует корректный корень `{ "type": "object", "properties": {} }`.
     */
    fun sanitizeInputSchema(rawSchemaJson: String): String {
        val parsed = MiniJson.parseObject(rawSchemaJson) ?: return DEFAULT_EMPTY_SCHEMA
        val cleaned = LinkedHashMap<String, Any?>()
        for ((k, v) in parsed) {
            val key = k?.toString() ?: continue
            if (key == "\$schema" || key == "\$id" || key == "\$comment") continue
            cleaned[key] = v
        }
        if (cleaned["type"] !is String) {
            cleaned["type"] = "object"
        }
        if (cleaned["type"] == "object" && cleaned["properties"] !is Map<*, *>) {
            cleaned["properties"] = emptyMap<String, Any?>()
        }
        return encodeJson(cleaned)
    }

    fun buildJsonRpcRequest(
        id: Int,
        method: String,
        params: Map<String, Any?>? = null
    ): String {
        val root = LinkedHashMap<String, Any?>()
        root["jsonrpc"] = "2.0"
        root["id"] = id
        root["method"] = method
        if (params != null) {
            root["params"] = params
        }
        return encodeJson(root)
    }

    fun buildJsonRpcNotification(
        method: String,
        params: Map<String, Any?>? = null
    ): String {
        val root = LinkedHashMap<String, Any?>()
        root["jsonrpc"] = "2.0"
        root["method"] = method
        if (params != null) {
            root["params"] = params
        }
        return encodeJson(root)
    }

    fun buildInitializeRequest(id: Int = 1): String = buildJsonRpcRequest(
        id = id,
        method = "initialize",
        params = mapOf(
            "protocolVersion" to PROTOCOL_VERSION,
            "capabilities" to emptyMap<String, Any?>(),
            "clientInfo" to mapOf(
                "name" to "Runner",
                "version" to "1.0"
            )
        )
    )

    fun buildToolsListRequest(id: Int, cursor: String? = null): String = buildJsonRpcRequest(
        id = id,
        method = "tools/list",
        params = if (cursor.isNullOrBlank()) emptyMap() else mapOf("cursor" to cursor)
    )

    fun buildToolCallRequest(
        id: Int,
        toolName: String,
        argumentsJson: String
    ): String {
        val parsedArgs = MiniJson.parseObject(argumentsJson) ?: emptyMap<String, Any?>()
        return buildJsonRpcRequest(
            id = id,
            method = "tools/call",
            params = mapOf(
                "name" to toolName,
                "arguments" to parsedArgs
            )
        )
    }

    fun parseJsonRpcMessage(jsonText: String): McpJsonRpcParsed? {
        val root = MiniJson.parseObject(jsonText.trim()) ?: return null
        val rawId = root["id"]
        val idStr = when (rawId) {
            null -> null
            is Number -> {
                val asLong = rawId.toLong()
                if (rawId.toDouble() == asLong.toDouble()) asLong.toString() else rawId.toString()
            }
            else -> rawId.toString()
        }
        val errorObj = root["error"] as? Map<*, *>
        if (errorObj != null) {
            val code = (errorObj["code"] as? Number)?.toInt()
            val message = errorObj["message"]?.toString().orEmpty()
                .ifBlank { "JSON-RPC error" }
            return McpJsonRpcParsed(
                id = idStr,
                result = null,
                errorCode = code,
                errorMessage = message
            )
        }
        val resultObj = root["result"] as? Map<*, *>
        if (resultObj != null) {
            return McpJsonRpcParsed(id = idStr, result = resultObj)
        }
        return null
    }

    /**
     * Извлекает JSON-RPC ответ из тела SSE (`text/event-stream`).
     * Игнорирует комментарии `:`, пустые события и уведомления без нужного `id`.
     */
    fun parseJsonRpcFromSse(sseBody: String, expectedId: Int? = null): McpJsonRpcParsed? {
        val expectedIdStr = expectedId?.toString()
        var fallbackMatch: McpJsonRpcParsed? = null
        val dataLines = ArrayList<String>()

        fun flushBlock(): McpJsonRpcParsed? {
            if (dataLines.isEmpty()) return null
            val payload = dataLines.joinToString("\n").trim()
            dataLines.clear()
            if (payload.isEmpty() || payload == "[DONE]") return null
            val parsed = parseJsonRpcMessage(payload) ?: return null
            if (expectedIdStr == null || parsed.id == expectedIdStr) {
                return parsed
            }
            if (fallbackMatch == null) fallbackMatch = parsed
            return null
        }

        val normalized = sseBody.replace("\r\n", "\n").replace('\r', '\n')
        for (line in normalized.split('\n')) {
            when {
                line.isEmpty() -> {
                    flushBlock()?.let { return it }
                }
                line.startsWith(":") -> Unit
                line.startsWith("data:") -> {
                    val value = line.substring(5).let { if (it.startsWith(' ')) it.substring(1) else it }
                    dataLines.add(value)
                }
            }
        }
        flushBlock()?.let { return it }
        return fallbackMatch
    }

    /** Извлекает путь эндпоинта из legacy MCP SSE-события `event: endpoint`. */
    fun parseSseEndpointEvent(sseBlock: String): String? {
        val normalized = sseBlock.replace("\r\n", "\n").replace('\r', '\n')
        var eventName = ""
        val dataLines = ArrayList<String>()
        for (line in normalized.split('\n')) {
            when {
                line.startsWith("event:") -> eventName = line.substring(6).trim()
                line.startsWith("data:") -> {
                    val v = line.substring(5).let { if (it.startsWith(' ')) it.substring(1) else it }
                    dataLines.add(v)
                }
            }
        }
        if (eventName.equals("endpoint", ignoreCase = true) && dataLines.isNotEmpty()) {
            return dataLines.joinToString("").trim().takeIf { it.isNotEmpty() }
        }
        return null
    }

    /** Разрешает относительный URL из legacy SSE `event: endpoint` относительно базового URL сервера. */
    fun resolveRelativeEndpoint(baseUrl: String, endpointData: String): String {
        val trimmed = endpointData.trim()
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return trimmed
        }
        return try {
            URI(baseUrl.trim()).resolve(trimmed).toString()
        } catch (_: Exception) {
            val cleanBase = baseUrl.trim().trimEnd('/')
            val cleanPath = trimmed.trimStart('/')
            "$cleanBase/$cleanPath"
        }
    }

    fun parseInitializeResult(result: Map<*, *>): Pair<String?, String?> {
        val protocolVersion = result["protocolVersion"]?.toString()?.takeIf { it.isNotBlank() }
        val serverInfo = result["serverInfo"] as? Map<*, *>
        val serverName = serverInfo?.get("name")?.toString()?.takeIf { it.isNotBlank() }
        return serverName to protocolVersion
    }

    fun parseToolsListResult(result: Map<*, *>): Pair<List<McpToolInfo>, String?> {
        val rawTools = result["tools"] as? List<*> ?: emptyList<Any?>()
        val parsed = ArrayList<McpToolInfo>(minOf(rawTools.size, MAX_TOOLS_PER_SERVER))
        val seenNames = HashSet<String>()

        for (entry in rawTools) {
            if (parsed.size >= MAX_TOOLS_PER_SERVER) break
            val obj = entry as? Map<*, *> ?: continue
            val name = obj["name"]?.toString()?.trim().orEmpty()
            if (name.isEmpty() || !seenNames.add(name)) continue

            val description = obj["description"]?.toString()?.trim().orEmpty()
                .ifBlank { obj["title"]?.toString()?.trim().orEmpty() }
            val schemaMap = obj["inputSchema"] as? Map<*, *>
            val schemaJson = if (schemaMap != null) {
                sanitizeInputSchema(encodeJson(schemaMap))
            } else {
                DEFAULT_EMPTY_SCHEMA
            }
            val annMap = obj["annotations"] as? Map<*, *>
            val annotations = McpToolAnnotations(
                readOnlyHint = annMap?.get("readOnlyHint") as? Boolean ?: false,
                destructiveHint = annMap?.get("destructiveHint") as? Boolean ?: false,
                idempotentHint = annMap?.get("idempotentHint") as? Boolean ?: false,
                openWorldHint = annMap?.get("openWorldHint") as? Boolean ?: true
            )
            parsed.add(
                McpToolInfo(
                    name = name,
                    description = description.take(500),
                    inputSchemaJson = schemaJson,
                    annotations = annotations
                )
            )
        }
        val nextCursor = result["nextCursor"]?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        return parsed to nextCursor
    }

    fun parseToolCallResult(result: Map<*, *>): McpCallOutcome {
        val isError = result["isError"] as? Boolean ?: false
        val parts = ArrayList<String>()
        val content = result["content"] as? List<*>
        if (content != null) {
            for (item in content) {
                val obj = item as? Map<*, *> ?: continue
                when (obj["type"]?.toString()?.lowercase(Locale.ROOT)) {
                    "text" -> {
                        val txt = obj["text"]?.toString().orEmpty()
                        if (txt.isNotEmpty()) parts.add(txt)
                    }
                    "resource" -> {
                        val res = obj["resource"] as? Map<*, *>
                        val uri = res?.get("uri")?.toString().orEmpty()
                        val txt = res?.get("text")?.toString().orEmpty()
                        when {
                            txt.isNotEmpty() && uri.isNotEmpty() -> parts.add("[$uri]\n$txt")
                            txt.isNotEmpty() -> parts.add(txt)
                            uri.isNotEmpty() -> parts.add("[resource: $uri]")
                        }
                    }
                    "resource_link" -> {
                        val uri = obj["uri"]?.toString().orEmpty()
                        val name = obj["name"]?.toString().orEmpty()
                        if (uri.isNotEmpty()) {
                            parts.add(if (name.isNotEmpty()) "$name ($uri)" else uri)
                        }
                    }
                    "image" -> {
                        val mime = obj["mimeType"]?.toString().orEmpty().ifBlank { "image" }
                        parts.add("[image: $mime]")
                    }
                    "audio" -> {
                        val mime = obj["mimeType"]?.toString().orEmpty().ifBlank { "audio" }
                        parts.add("[audio: $mime]")
                    }
                    else -> {
                        val txt = obj["text"]?.toString().orEmpty()
                        if (txt.isNotEmpty()) parts.add(txt)
                    }
                }
            }
        }
        val structured = result["structuredContent"]
        if (parts.isEmpty() && structured != null) {
            parts.add(encodeJson(structured))
        }
        val joined = parts.joinToString("\n\n").trim()
        val finalText = when {
            joined.isEmpty() -> if (isError) "MCP tool returned an error." else "OK (empty output)"
            joined.length > MAX_TOOL_OUTPUT_CHARS ->
                joined.take(MAX_TOOL_OUTPUT_CHARS) + "\n… [truncated, ${joined.length} chars total]"
            else -> joined
        }
        return McpCallOutcome(text = finalText, isError = isError)
    }

    /** Преобразует MCP-инструмент в OpenAI-совместимый function tool schema JSONObject. */
    fun toOpenAiToolJson(
        qualifiedName: String,
        serverName: String,
        tool: McpToolInfo
    ): JSONObject {
        val paramsJson = try {
            JSONObject(sanitizeInputSchema(tool.inputSchemaJson))
        } catch (_: Exception) {
            JSONObject(DEFAULT_EMPTY_SCHEMA)
        }
        val descPrefix = "[MCP · ${serverName.trim().ifBlank { "server" }}]"
        val desc = if (tool.description.isNotBlank()) {
            "$descPrefix ${tool.description}"
        } else {
            "$descPrefix ${tool.name}"
        }
        return JSONObject().apply {
            put("type", "function")
            put(
                "function",
                JSONObject().apply {
                    put("name", qualifiedName)
                    put("description", desc.take(600))
                    put("parameters", paramsJson)
                }
            )
        }
    }

    /** Чистая сериализация Map/List/String/Number/Boolean в JSON без зависимости от Android org.json. */
    internal fun encodeJson(value: Any?): String = buildString {
        appendJson(value, this)
    }

    private fun appendJson(value: Any?, sb: StringBuilder) {
        when (value) {
            null -> sb.append("null")
            is Boolean -> sb.append(if (value) "true" else "false")
            is Int, is Long, is Short, is Byte -> sb.append(value.toString())
            is Double -> {
                if (value.isNaN() || value.isInfinite()) sb.append("null")
                else if (value == value.toLong().toDouble()) sb.append(value.toLong())
                else sb.append(value.toString())
            }
            is Float -> {
                if (value.isNaN() || value.isInfinite()) sb.append("null")
                else sb.append(value.toString())
            }
            is Number -> sb.append(value.toString())
            is String -> appendEscapedString(value, sb)
            is Map<*, *> -> {
                sb.append('{')
                var first = true
                for ((k, v) in value) {
                    val key = k?.toString() ?: continue
                    if (!first) sb.append(',')
                    first = false
                    appendEscapedString(key, sb)
                    sb.append(':')
                    appendJson(v, sb)
                }
                sb.append('}')
            }
            is Iterable<*> -> {
                sb.append('[')
                var first = true
                for (item in value) {
                    if (!first) sb.append(',')
                    first = false
                    appendJson(item, sb)
                }
                sb.append(']')
            }
            else -> appendEscapedString(value.toString(), sb)
        }
    }

    private fun appendEscapedString(value: String, sb: StringBuilder) {
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) {
                    sb.append(String.format(Locale.ROOT, "\\u%04x", ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        sb.append('"')
    }

    private fun sanitizeSlug(raw: String): String =
        MULTI_UNDERSCORE.replace(
            SAFE_SLUG_CHARS.replace(raw.trim().lowercase(Locale.ROOT), "_"),
            "_"
        ).trim('_')

    private fun shortHash(input: String, hexChars: Int): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(StandardCharsets.UTF_8))
        val sb = StringBuilder(hexChars)
        val byteCount = (hexChars + 1) / 2
        for (i in 0 until byteCount) {
            sb.append(String.format(Locale.ROOT, "%02x", digest[i].toInt() and 0xFF))
        }
        return sb.toString().take(hexChars)
    }
}
