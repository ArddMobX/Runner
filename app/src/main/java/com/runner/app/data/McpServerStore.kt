package com.runner.app.data

import android.content.Context
import com.runner.app.util.tr
import org.json.JSONArray
import org.json.JSONObject

/**
 * Готовый шаблон MCP-сервера для быстрого добавления в 1 тап.
 */
data class McpServerTemplate(
    val id: String,
    val name: String,
    val url: String,
    val descriptionRu: String,
    val descriptionEn: String,
    val defaultRequireConfirmation: Boolean = true
)

/**
 * Шифрованное хранилище MCP-серверов (Android Keystore через [SecureStore]).
 * Хранит URL, опциональные Bearer-токены/заголовки, флаги подтверждения и кэш
 * обнаруженных инструментов, чтобы не дергать `tools/list` при каждом запуске.
 */
class McpServerStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadServers(): List<McpServerConfig> = synchronized(storeLock) {
        val blob = prefs.getString(KEY_BLOB, null)
        val fallback = prefs.getString(KEY_BLOB_FALLBACK, null)
        val resolved = ProviderStore.resolveStoredProvidersJson(blob, fallback) ?: return emptyList()
        val parsed = parse(resolved.json) ?: return emptyList()
        if (resolved.fromFallback) {
            saveServersLocked(parsed)
        }
        parsed
    }

    fun saveServers(servers: List<McpServerConfig>) = synchronized(storeLock) {
        saveServersLocked(servers)
    }

    fun upsert(server: McpServerConfig): List<McpServerConfig> = synchronized(storeLock) {
        val current = loadServers().toMutableList()
        val idx = current.indexOfFirst { it.id == server.id }
        if (idx >= 0) current[idx] = server else current.add(server)
        saveServersLocked(current)
        current
    }

    fun remove(serverId: String): List<McpServerConfig> = synchronized(storeLock) {
        val updated = loadServers().filterNot { it.id == serverId }
        saveServersLocked(updated)
        updated
    }

    private fun saveServersLocked(servers: List<McpServerConfig>) {
        val json = serialize(servers).toString()
        val encrypted = SecureStore.encrypt(json)
        prefs.edit().apply {
            if (encrypted != null) {
                putString(KEY_BLOB, encrypted)
                remove(KEY_BLOB_FALLBACK)
            } else {
                putString(KEY_BLOB_FALLBACK, json)
                remove(KEY_BLOB)
            }
        }.apply()
    }

    private fun serialize(servers: List<McpServerConfig>): JSONArray = JSONArray().apply {
        for (server in servers) {
            put(
                JSONObject().apply {
                    put("id", server.id)
                    put("name", server.name)
                    put("url", server.url)
                    put("enabled", server.enabled)
                    if (server.authToken.isNotBlank()) put("authToken", server.authToken)
                    if (server.customHeaders.isNotBlank()) put("customHeaders", server.customHeaders)
                    put("requireConfirmation", server.requireConfirmation)
                    if (server.lastSyncedAt > 0L) put("lastSyncedAt", server.lastSyncedAt)
                    if (server.lastError.isNotBlank()) put("lastError", server.lastError)
                    if (server.tools.isNotEmpty()) {
                        put(
                            "tools",
                            JSONArray().apply {
                                server.tools.forEach { tool ->
                                    put(
                                        JSONObject().apply {
                                            put("name", tool.name)
                                            if (tool.description.isNotBlank()) put("description", tool.description)
                                            put("inputSchemaJson", tool.inputSchemaJson)
                                            put("readOnlyHint", tool.annotations.readOnlyHint)
                                            put("destructiveHint", tool.annotations.destructiveHint)
                                            put("idempotentHint", tool.annotations.idempotentHint)
                                            put("openWorldHint", tool.annotations.openWorldHint)
                                        }
                                    )
                                }
                            }
                        )
                    }
                }
            )
        }
    }

    private fun parse(json: String): List<McpServerConfig>? = try {
        val array = JSONArray(json)
        (0 until array.length()).mapNotNull { i ->
            val obj = array.optJSONObject(i) ?: return@mapNotNull null
            val id = obj.optString("id").trim()
            val url = obj.optString("url").trim()
            if (id.isEmpty() || url.isEmpty()) return@mapNotNull null
            val toolsJson = obj.optJSONArray("tools")
            val tools = if (toolsJson != null) {
                buildList {
                    for (t in 0 until toolsJson.length()) {
                        val to = toolsJson.optJSONObject(t) ?: continue
                        val tName = to.optString("name").trim()
                        if (tName.isEmpty()) continue
                        add(
                            McpToolInfo(
                                name = tName,
                                description = to.optString("description"),
                                inputSchemaJson = to.optString("inputSchemaJson")
                                    .ifBlank { McpProtocol.DEFAULT_EMPTY_SCHEMA },
                                annotations = McpToolAnnotations(
                                    readOnlyHint = to.optBoolean("readOnlyHint", false),
                                    destructiveHint = to.optBoolean("destructiveHint", false),
                                    idempotentHint = to.optBoolean("idempotentHint", false),
                                    openWorldHint = to.optBoolean("openWorldHint", true)
                                )
                            )
                        )
                    }
                }
            } else {
                emptyList()
            }
            McpServerConfig(
                id = id,
                name = obj.optString("name").trim().ifBlank { extractHost(url).ifBlank { id } },
                url = url,
                enabled = obj.optBoolean("enabled", true),
                authToken = obj.optString("authToken"),
                customHeaders = obj.optString("customHeaders"),
                requireConfirmation = obj.optBoolean("requireConfirmation", true),
                tools = tools,
                lastSyncedAt = obj.optLong("lastSyncedAt", 0L),
                lastError = obj.optString("lastError")
            )
        }
    } catch (_: Exception) {
        null
    }

    companion object {
        private val storeLock = Any()
        private const val PREFS_NAME = "runner_secure"
        private const val KEY_BLOB = "mcp_servers_blob"
        private const val KEY_BLOB_FALLBACK = "mcp_servers_blob_plain"

        val TEMPLATES: List<McpServerTemplate> = listOf(
            McpServerTemplate(
                id = "context7",
                name = "Context7 Docs",
                url = "https://mcp.context7.com/mcp",
                descriptionRu = "Актуальная документация библиотек и фреймворков (публичный, без ключа).",
                descriptionEn = "Up-to-date library & framework documentation (public, no key needed).",
                defaultRequireConfirmation = false
            ),
            McpServerTemplate(
                id = "homeassistant",
                name = "Home Assistant",
                url = "http://192.168.1.10:8123/mcp_server/sse",
                descriptionRu = "Умный дом в локальной сети (укажите IP и Long-Lived Access Token).",
                descriptionEn = "Smart home on your LAN (set IP and Long-Lived Access Token).",
                defaultRequireConfirmation = true
            ),
            McpServerTemplate(
                id = "n8n",
                name = "n8n MCP",
                url = "http://192.168.1.10:5678/mcp",
                descriptionRu = "Ваши воркфлоу и автоматизации n8n как инструменты агента.",
                descriptionEn = "Expose your n8n workflows and automations as agent tools.",
                defaultRequireConfirmation = true
            ),
            McpServerTemplate(
                id = "local_mcp",
                name = "Local MCP",
                url = "http://127.0.0.1:3000/mcp",
                descriptionRu = "Локальный MCP-сервер в Termux или на ПК в Wi-Fi (без ключа).",
                descriptionEn = "Local MCP server in Termux or on your LAN PC (key optional).",
                defaultRequireConfirmation = true
            )
        )

        fun defaultNewName(): String = tr("MCP-сервер", "MCP server")
    }
}
