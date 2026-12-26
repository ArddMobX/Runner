package com.runner.app.data

import com.runner.app.util.SecretRedactor
import com.runner.app.util.UrlSanitizer
import com.runner.app.util.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Транспортный клиент Model Context Protocol (MCP) на базе OkHttp.
 *
 * Поддерживает оба основных HTTP-транспорта MCP:
 * 1. **Streamable HTTP (`2025-03-26`)**: JSON-RPC поверх `POST` с поддержкой как обычного
 *    `application/json`, так и потокового `text/event-stream` ответа + заголовка `Mcp-Session-Id`.
 * 2. **Legacy HTTP+SSE (`2024-11-05`)**: если URL указывает на `/sse` или сервер отвечает
 *    `405 Method Not Allowed` на `POST`, клиент открывает `GET` SSE-поток, читает `event: endpoint`,
 *    отправляет JSON-RPC на полученный URL и забирает ответ из SSE-потока.
 */
object McpClient {

    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    private val requestIdCounter = AtomicInteger(1)
    private val sessionIds = ConcurrentHashMap<String, String>()
    private val baseClient = OkHttpClient.Builder()
        .retryOnConnectionFailure(true)
        .build()

    fun clearSession(serverId: String) {
        if (serverId.isNotBlank()) sessionIds.remove(serverId)
    }

    /**
     * Подключается к серверу (`initialize` → `notifications/initialized` → `tools/list`)
     * и возвращает обнаруженные инструменты.
     */
    suspend fun syncServer(
        server: McpServerConfig,
        connectTimeoutSeconds: Int = 20,
        readTimeoutSeconds: Int = 45
    ): Result<McpSyncResult> = withContext(Dispatchers.IO) {
        val cleanUrl = UrlSanitizer.sanitizeBaseUrl(server.url)
        if (cleanUrl.isBlank()) {
            return@withContext Result.failure(
                IOException(tr("URL MCP-сервера не задан", "MCP server URL is empty"))
            )
        }
        clearSession(server.id)
        val client = buildHttpClient(connectTimeoutSeconds, readTimeoutSeconds)

        if (looksLikeLegacySseUrl(cleanUrl)) {
            val legacy = runCatching { syncViaLegacySse(client, server, cleanUrl) }
            if (legacy.isSuccess) return@withContext legacy
            val streamable = runCatching { syncViaStreamableHttp(client, server, cleanUrl) }
            return@withContext if (streamable.isSuccess) streamable else legacy
        }

        val streamable = runCatching { syncViaStreamableHttp(client, server, cleanUrl) }
        if (streamable.isSuccess) return@withContext streamable
        val err = streamable.exceptionOrNull()
        if (err is MethodNotAllowedException) {
            return@withContext runCatching { syncViaLegacySse(client, server, cleanUrl) }
        }
        streamable
    }

    /**
     * Вызывает конкретный инструмент MCP-сервера (`tools/call`).
     * При протухшей сессии (`HTTP 404` с активным `Mcp-Session-Id`) автоматически переинициализирует её.
     */
    suspend fun callTool(
        server: McpServerConfig,
        rawToolName: String,
        argumentsJson: String,
        connectTimeoutSeconds: Int = 20,
        readTimeoutSeconds: Int = 60
    ): McpCallOutcome = withContext(Dispatchers.IO) {
        val cleanUrl = UrlSanitizer.sanitizeBaseUrl(server.url)
        if (cleanUrl.isBlank()) {
            return@withContext McpCallOutcome(
                text = tr("Ошибка MCP: URL сервера не задан.", "MCP error: server URL is empty."),
                isError = true
            )
        }
        val client = buildHttpClient(connectTimeoutSeconds, readTimeoutSeconds)

        try {
            if (looksLikeLegacySseUrl(cleanUrl)) {
                return@withContext callToolViaLegacySse(client, server, cleanUrl, rawToolName, argumentsJson)
            }
            try {
                callToolViaStreamableHttp(client, server, cleanUrl, rawToolName, argumentsJson)
            } catch (_: MethodNotAllowedException) {
                callToolViaLegacySse(client, server, cleanUrl, rawToolName, argumentsJson)
            }
        } catch (e: Exception) {
            val msg = SecretRedactor.redact(e.message.orEmpty()).ifBlank { e.javaClass.simpleName }
            McpCallOutcome(
                text = tr("Ошибка MCP (${server.name}): $msg", "MCP error (${server.name}): $msg"),
                isError = true
            )
        }
    }

    // --- Streamable HTTP (2025-03-26) ---

    private fun syncViaStreamableHttp(
        client: OkHttpClient,
        server: McpServerConfig,
        url: String
    ): McpSyncResult {
        val initId = nextId()
        val initResp = postJsonRpc(
            client = client,
            server = server,
            url = url,
            body = McpProtocol.buildInitializeRequest(initId),
            expectedId = initId,
            sessionId = null
        )
        val sessionId = initResp.sessionId
        if (!sessionId.isNullOrBlank()) {
            sessionIds[server.id] = sessionId
        }
        val (serverName, protocolVersion) = initResp.parsed.result
            ?.let { McpProtocol.parseInitializeResult(it) }
            ?: (null to null)

        // Уведомление об успешной инициализации (сервер может вернуть 202/204 без тела).
        postNotificationBestEffort(
            client = client,
            server = server,
            url = url,
            body = McpProtocol.buildJsonRpcNotification("notifications/initialized"),
            sessionId = sessionId
        )

        val allTools = ArrayList<McpToolInfo>()
        var cursor: String? = null
        var pages = 0
        while (pages < McpProtocol.MAX_LIST_PAGES && allTools.size < McpProtocol.MAX_TOOLS_PER_SERVER) {
            pages++
            val listId = nextId()
            val listResp = postJsonRpc(
                client = client,
                server = server,
                url = url,
                body = McpProtocol.buildToolsListRequest(listId, cursor),
                expectedId = listId,
                sessionId = sessionIds[server.id] ?: sessionId
            )
            val resultMap = listResp.parsed.result
                ?: throw IOException(tr("Сервер не вернул список tools", "Server returned empty tools/list result"))
            val (pageTools, nextCursor) = McpProtocol.parseToolsListResult(resultMap)
            for (tool in pageTools) {
                if (allTools.size >= McpProtocol.MAX_TOOLS_PER_SERVER) break
                if (allTools.none { it.name == tool.name }) allTools.add(tool)
            }
            if (nextCursor.isNullOrBlank() || nextCursor == cursor) break
            cursor = nextCursor
        }

        return McpSyncResult(
            serverName = serverName,
            protocolVersion = protocolVersion,
            tools = allTools
        )
    }

    private fun callToolViaStreamableHttp(
        client: OkHttpClient,
        server: McpServerConfig,
        url: String,
        rawToolName: String,
        argumentsJson: String
    ): McpCallOutcome {
        var sid = sessionIds[server.id]
        if (sid.isNullOrBlank()) {
            sid = ensureStreamableSession(client, server, url)
        }
        val callId = nextId()
        val body = McpProtocol.buildToolCallRequest(callId, rawToolName, argumentsJson)
        val resp = try {
            postJsonRpc(client, server, url, body, expectedId = callId, sessionId = sid)
        } catch (_: SessionExpiredException) {
            clearSession(server.id)
            val refreshedSid = ensureStreamableSession(client, server, url)
            val retryId = nextId()
            postJsonRpc(
                client = client,
                server = server,
                url = url,
                body = McpProtocol.buildToolCallRequest(retryId, rawToolName, argumentsJson),
                expectedId = retryId,
                sessionId = refreshedSid
            )
        }
        val resultMap = resp.parsed.result
            ?: return McpCallOutcome(
                text = resp.parsed.errorMessage ?: tr("Пустой ответ от MCP-сервера", "Empty MCP response"),
                isError = true
            )
        return McpProtocol.parseToolCallResult(resultMap)
    }

    private fun ensureStreamableSession(
        client: OkHttpClient,
        server: McpServerConfig,
        url: String
    ): String? {
        val initId = nextId()
        val initResp = postJsonRpc(
            client = client,
            server = server,
            url = url,
            body = McpProtocol.buildInitializeRequest(initId),
            expectedId = initId,
            sessionId = null
        )
        val sid = initResp.sessionId
        if (!sid.isNullOrBlank()) {
            sessionIds[server.id] = sid
        }
        postNotificationBestEffort(
            client = client,
            server = server,
            url = url,
            body = McpProtocol.buildJsonRpcNotification("notifications/initialized"),
            sessionId = sid
        )
        return sid
    }

    private data class RpcHttpResponse(
        val parsed: McpJsonRpcParsed,
        val sessionId: String?
    )

    private class MethodNotAllowedException(message: String) : IOException(message)
    private class SessionExpiredException(message: String) : IOException(message)

    private fun postJsonRpc(
        client: OkHttpClient,
        server: McpServerConfig,
        url: String,
        body: String,
        expectedId: Int,
        sessionId: String?
    ): RpcHttpResponse {
        val builder = Request.Builder()
            .url(url)
            .addHeader("Accept", "application/json, text/event-stream")
            .addHeader("Content-Type", "application/json")
            .addHeader("MCP-Protocol-Version", McpProtocol.PROTOCOL_VERSION)
        if (!sessionId.isNullOrBlank()) {
            builder.addHeader("Mcp-Session-Id", sessionId)
        }
        applyAuthAndHeaders(builder, server)
        val request = builder.post(body.toRequestBody(JSON_MEDIA_TYPE)).build()

        client.newCall(request).execute().use { response ->
            val respSessionId = response.header("Mcp-Session-Id")
                ?: response.header("mcp-session-id")
            val contentType = response.header("Content-Type").orEmpty()

            if (response.code == 405) {
                throw MethodNotAllowedException("HTTP 405 Method Not Allowed")
            }
            if (response.code == 404 && !sessionId.isNullOrBlank()) {
                throw SessionExpiredException("HTTP 404 Session expired")
            }
            if (!response.isSuccessful) {
                val rawErr = response.body?.string().orEmpty()
                val snippet = SecretRedactor.redact(rawErr.take(240)).trim()
                val detail = if (snippet.isNotEmpty()) ": $snippet" else ""
                throw IOException("HTTP ${response.code}$detail")
            }

            val parsed = if (contentType.contains("text/event-stream", ignoreCase = true)) {
                val source = response.body?.source()
                    ?: throw IOException(tr("Пустой SSE-поток", "Empty SSE stream"))
                readJsonRpcFromSseSource(source, expectedId)
            } else {
                val rawText = response.body?.string().orEmpty()
                McpProtocol.parseJsonRpcMessage(rawText)
                    ?: McpProtocol.parseJsonRpcFromSse(rawText, expectedId)
            } ?: throw IOException(
                tr("Не удалось разобрать JSON-RPC ответ сервера", "Failed to parse MCP JSON-RPC response")
            )

            if (parsed.errorMessage != null) {
                val codePart = parsed.errorCode?.let { " ($it)" }.orEmpty()
                throw IOException("${parsed.errorMessage}$codePart")
            }
            return RpcHttpResponse(parsed = parsed, sessionId = respSessionId)
        }
    }

    /**
     * Читает Streamable HTTP SSE-ответ построчно до прихода JSON-RPC события с [expectedId]
     * (или закрытия потока), не зависая, если сервер держит SSE-соединение открытым.
     */
    private fun readJsonRpcFromSseSource(
        source: okio.BufferedSource,
        expectedId: Int
    ): McpJsonRpcParsed? {
        val block = StringBuilder()
        var fallback: McpJsonRpcParsed? = null
        var linesRead = 0
        while (linesRead < 4_000) {
            val line = source.readUtf8Line() ?: break
            linesRead++
            if (line.isEmpty()) {
                if (block.isNotEmpty()) {
                    val parsed = McpProtocol.parseJsonRpcFromSse(block.toString(), expectedId)
                    block.clear()
                    if (parsed != null) {
                        if (parsed.id == expectedId.toString()) return parsed
                        fallback = parsed
                    }
                }
            } else {
                block.append(line).append('\n')
            }
        }
        if (block.isNotEmpty()) {
            val parsed = McpProtocol.parseJsonRpcFromSse(block.toString(), expectedId)
            if (parsed != null) {
                if (parsed.id == expectedId.toString()) return parsed
                fallback = parsed
            }
        }
        return fallback
    }

    private fun postNotificationBestEffort(
        client: OkHttpClient,
        server: McpServerConfig,
        url: String,
        body: String,
        sessionId: String?
    ) {
        runCatching {
            val builder = Request.Builder()
                .url(url)
                .addHeader("Accept", "application/json, text/event-stream")
                .addHeader("Content-Type", "application/json")
                .addHeader("MCP-Protocol-Version", McpProtocol.PROTOCOL_VERSION)
            if (!sessionId.isNullOrBlank()) {
                builder.addHeader("Mcp-Session-Id", sessionId)
            }
            applyAuthAndHeaders(builder, server)
            client.newCall(builder.post(body.toRequestBody(JSON_MEDIA_TYPE)).build())
                .execute()
                .close()
        }
    }

    // --- Legacy HTTP+SSE transport (2024-11-05) ---

    private fun syncViaLegacySse(
        client: OkHttpClient,
        server: McpServerConfig,
        sseUrl: String
    ): McpSyncResult {
        val sseReqBuilder = Request.Builder()
            .url(sseUrl)
            .addHeader("Accept", "text/event-stream")
            .get()
        applyAuthAndHeaders(sseReqBuilder, server)

        client.newCall(sseReqBuilder.build()).execute().use { sseResp ->
            if (!sseResp.isSuccessful) {
                throw IOException("SSE HTTP ${sseResp.code}")
            }
            val source = sseResp.body?.source()
                ?: throw IOException(tr("Пустой SSE-поток", "Empty SSE stream"))

            val postEndpoint = readLegacyEndpointFromSse(source, sseUrl)
                ?: throw IOException(
                    tr("Сервер не прислал event: endpoint в SSE-потоке", "SSE stream did not provide an endpoint event")
                )

            val initId = nextId()
            val initParsed = sendLegacyRpc(
                client = client,
                server = server,
                postUrl = postEndpoint,
                body = McpProtocol.buildInitializeRequest(initId),
                expectedId = initId,
                sseSource = source
            )
            val (serverName, protocolVersion) = initParsed.result
                ?.let { McpProtocol.parseInitializeResult(it) }
                ?: (null to null)

            postNotificationBestEffort(
                client = client,
                server = server,
                url = postEndpoint,
                body = McpProtocol.buildJsonRpcNotification("notifications/initialized"),
                sessionId = null
            )

            val allTools = ArrayList<McpToolInfo>()
            var cursor: String? = null
            var pages = 0
            while (pages < McpProtocol.MAX_LIST_PAGES && allTools.size < McpProtocol.MAX_TOOLS_PER_SERVER) {
                pages++
                val listId = nextId()
                val listParsed = sendLegacyRpc(
                    client = client,
                    server = server,
                    postUrl = postEndpoint,
                    body = McpProtocol.buildToolsListRequest(listId, cursor),
                    expectedId = listId,
                    sseSource = source
                )
                val resultMap = listParsed.result
                    ?: throw IOException(tr("Сервер не вернул tools/list", "Server returned empty tools/list"))
                val (pageTools, nextCursor) = McpProtocol.parseToolsListResult(resultMap)
                for (tool in pageTools) {
                    if (allTools.size >= McpProtocol.MAX_TOOLS_PER_SERVER) break
                    if (allTools.none { it.name == tool.name }) allTools.add(tool)
                }
                if (nextCursor.isNullOrBlank() || nextCursor == cursor) break
                cursor = nextCursor
            }

            return McpSyncResult(
                serverName = serverName,
                protocolVersion = protocolVersion,
                tools = allTools
            )
        }
    }

    private fun callToolViaLegacySse(
        client: OkHttpClient,
        server: McpServerConfig,
        sseUrl: String,
        rawToolName: String,
        argumentsJson: String
    ): McpCallOutcome {
        val sseReqBuilder = Request.Builder()
            .url(sseUrl)
            .addHeader("Accept", "text/event-stream")
            .get()
        applyAuthAndHeaders(sseReqBuilder, server)

        client.newCall(sseReqBuilder.build()).execute().use { sseResp ->
            if (!sseResp.isSuccessful) {
                throw IOException("SSE HTTP ${sseResp.code}")
            }
            val source = sseResp.body?.source()
                ?: throw IOException(tr("Пустой SSE-поток", "Empty SSE stream"))

            val postEndpoint = readLegacyEndpointFromSse(source, sseUrl)
                ?: throw IOException(tr("Не получен endpoint от SSE-сервера", "No endpoint from SSE server"))

            val initId = nextId()
            sendLegacyRpc(
                client = client,
                server = server,
                postUrl = postEndpoint,
                body = McpProtocol.buildInitializeRequest(initId),
                expectedId = initId,
                sseSource = source
            )
            postNotificationBestEffort(
                client = client,
                server = server,
                url = postEndpoint,
                body = McpProtocol.buildJsonRpcNotification("notifications/initialized"),
                sessionId = null
            )

            val callId = nextId()
            val callParsed = sendLegacyRpc(
                client = client,
                server = server,
                postUrl = postEndpoint,
                body = McpProtocol.buildToolCallRequest(callId, rawToolName, argumentsJson),
                expectedId = callId,
                sseSource = source
            )
            val resultMap = callParsed.result
                ?: return McpCallOutcome(
                    text = callParsed.errorMessage ?: tr("Пустой ответ MCP", "Empty MCP response"),
                    isError = true
                )
            return McpProtocol.parseToolCallResult(resultMap)
        }
    }

    private fun readLegacyEndpointFromSse(
        source: okio.BufferedSource,
        baseUrl: String
    ): String? {
        val block = StringBuilder()
        var linesRead = 0
        while (linesRead < 100) {
            val line = source.readUtf8Line() ?: break
            linesRead++
            if (line.isEmpty()) {
                val ep = McpProtocol.parseSseEndpointEvent(block.toString())
                if (ep != null) return McpProtocol.resolveRelativeEndpoint(baseUrl, ep)
                block.clear()
            } else {
                block.append(line).append('\n')
            }
        }
        return McpProtocol.parseSseEndpointEvent(block.toString())
            ?.let { McpProtocol.resolveRelativeEndpoint(baseUrl, it) }
    }

    private fun sendLegacyRpc(
        client: OkHttpClient,
        server: McpServerConfig,
        postUrl: String,
        body: String,
        expectedId: Int,
        sseSource: okio.BufferedSource
    ): McpJsonRpcParsed {
        val builder = Request.Builder()
            .url(postUrl)
            .addHeader("Accept", "application/json, text/event-stream")
            .addHeader("Content-Type", "application/json")
        applyAuthAndHeaders(builder, server)

        client.newCall(builder.post(body.toRequestBody(JSON_MEDIA_TYPE)).build()).execute().use { resp ->
            val respBody = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IOException("HTTP ${resp.code}: ${SecretRedactor.redact(respBody.take(200))}")
            }
            // Некоторые серверы возвращают JSON-RPC прямо в POST-ответе (200), а 202 шлют в SSE.
            if (respBody.isNotBlank()) {
                val direct = McpProtocol.parseJsonRpcMessage(respBody)
                if (direct != null && (direct.id == null || direct.id == expectedId.toString())) {
                    if (direct.errorMessage != null) throw IOException(direct.errorMessage)
                    return direct
                }
            }
        }

        val block = StringBuilder()
        var linesRead = 0
        while (linesRead < 2_000) {
            val line = sseSource.readUtf8Line() ?: break
            linesRead++
            if (line.isEmpty()) {
                val parsed = McpProtocol.parseJsonRpcFromSse(block.toString(), expectedId)
                block.clear()
                if (parsed != null && parsed.id == expectedId.toString()) {
                    if (parsed.errorMessage != null) throw IOException(parsed.errorMessage)
                    return parsed
                }
            } else {
                block.append(line).append('\n')
            }
        }
        throw IOException(tr("Таймаут ожидания ответа в SSE-потоке", "Timed out waiting for SSE response"))
    }

    private fun looksLikeLegacySseUrl(url: String): Boolean {
        val path = url.substringBefore('?').substringBefore('#').trimEnd('/')
        return path.endsWith("/sse", ignoreCase = true)
    }

    private fun buildHttpClient(connectTimeoutSeconds: Int, readTimeoutSeconds: Int): OkHttpClient =
        baseClient.newBuilder()
            .connectTimeout(connectTimeoutSeconds.coerceIn(5, 60).toLong(), TimeUnit.SECONDS)
            .readTimeout(readTimeoutSeconds.coerceIn(10, 180).toLong(), TimeUnit.SECONDS)
            .writeTimeout(30L, TimeUnit.SECONDS)
            .build()

    private fun applyAuthAndHeaders(builder: Request.Builder, server: McpServerConfig) {
        val cleanToken = UrlSanitizer.sanitizeHeaderValue(server.authToken)
        if (cleanToken.isNotEmpty()) {
            val headerVal = if (
                cleanToken.startsWith("Bearer ", ignoreCase = true) ||
                cleanToken.startsWith("Basic ", ignoreCase = true)
            ) {
                cleanToken
            } else {
                "Bearer $cleanToken"
            }
            runCatching { builder.header("Authorization", headerVal) }
        }
        if (server.customHeaders.isNotBlank()) {
            for (line in server.customHeaders.lineSequence()) {
                val idx = line.indexOf(':')
                if (idx <= 0) continue
                val name = UrlSanitizer.sanitizeHeaderValue(line.substring(0, idx))
                val value = UrlSanitizer.sanitizeHeaderValue(line.substring(idx + 1))
                if (name.isNotEmpty() && value.isNotEmpty()) {
                    runCatching { builder.header(name, value) }
                }
            }
        }
    }

    private fun nextId(): Int = requestIdCounter.getAndIncrement()
}
