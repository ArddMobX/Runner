package com.runner.app

import com.runner.app.data.McpProtocol
import com.runner.app.data.McpServerConfig
import com.runner.app.data.McpToolAnnotations
import com.runner.app.data.McpToolInfo
import com.runner.app.data.McpToolRegistry
import com.runner.app.data.MiniJson
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class McpProtocolTest {

    private val validToolNameRegex = Regex("^[a-zA-Z0-9_-]{1,64}$")

    @After
    fun tearDown() {
        McpToolRegistry.clear()
    }

    @Test
    fun qualifiedToolName_producesValidIdentifiersAndDisambiguatesCollisions() {
        val simple = McpProtocol.qualifiedToolName("s1", "Context7", "resolve-library-id")
        assertEquals("mcp__context7__resolve-library-id", simple)
        assertTrue(validToolNameRegex.matches(simple))
        assertTrue(McpProtocol.isMcpToolName(simple))
        assertTrue(McpProtocol.isMcpToolName("functions:$simple"))
        assertFalse(McpProtocol.isMcpToolName("read_file"))

        val cyrillic = McpProtocol.qualifiedToolName("ha-1", "Умный дом", "выключить свет")
        assertTrue("Cyrillic fallback should be ASCII-safe: $cyrillic", validToolNameRegex.matches(cyrillic))
        assertTrue(cyrillic.startsWith("mcp__srv_"))

        val dotTool = McpProtocol.qualifiedToolName("s1", "server", "files.read")
        val underscoreTool = McpProtocol.qualifiedToolName("s1", "server", "files_read")
        assertTrue(validToolNameRegex.matches(dotTool))
        assertTrue(validToolNameRegex.matches(underscoreTool))
        assertNotEquals(dotTool, underscoreTool)

        val veryLongA = McpProtocol.qualifiedToolName(
            "srv-long",
            "My Super Long MCP Server Name",
            "execute_extremely_long_enterprise_workflow_operation_alpha_v2"
        )
        val veryLongB = McpProtocol.qualifiedToolName(
            "srv-long",
            "My Super Long MCP Server Name",
            "execute_extremely_long_enterprise_workflow_operation_beta_v2"
        )
        assertTrue(veryLongA.length <= 64)
        assertTrue(veryLongB.length <= 64)
        assertTrue(validToolNameRegex.matches(veryLongA))
        assertTrue(validToolNameRegex.matches(veryLongB))
        assertNotEquals(veryLongA, veryLongB)
    }

    @Test
    fun confirmationAndMutationPolicy_respectsAnnotationsAndServerDefault() {
        val strictServer = McpServerConfig(
            id = "s1",
            name = "HA",
            url = "http://192.168.1.10:8123/mcp_server/sse",
            requireConfirmation = true
        )
        val relaxedServer = strictServer.copy(requireConfirmation = false)

        val readOnlyTool = McpToolInfo(
            name = "get_state",
            annotations = McpToolAnnotations(readOnlyHint = true, destructiveHint = false)
        )
        val destructiveTool = McpToolInfo(
            name = "delete_entity",
            annotations = McpToolAnnotations(readOnlyHint = false, destructiveHint = true)
        )
        val contradictoryDestructive = McpToolInfo(
            name = "nuke",
            annotations = McpToolAnnotations(readOnlyHint = true, destructiveHint = true)
        )
        val defaultTool = McpToolInfo(name = "toggle_light")

        assertFalse(McpProtocol.requiresConfirmation(strictServer, readOnlyTool))
        assertFalse(McpProtocol.isMutatingTool(readOnlyTool))

        assertTrue(McpProtocol.requiresConfirmation(relaxedServer, destructiveTool))
        assertTrue(McpProtocol.isMutatingTool(destructiveTool))
        assertTrue(McpProtocol.requiresConfirmation(relaxedServer, contradictoryDestructive))
        assertTrue(McpProtocol.isMutatingTool(contradictoryDestructive))

        assertTrue(McpProtocol.requiresConfirmation(strictServer, defaultTool))
        assertFalse(McpProtocol.requiresConfirmation(relaxedServer, defaultTool))
        assertTrue(McpProtocol.isMutatingTool(defaultTool))
    }

    @Test
    fun sanitizeInputSchema_stripsUnsupportedMetaKeysAndEnsuresObjectRoot() {
        val raw = """
            {
              "${'$'}schema": "https://json-schema.org/draft/2020-12/schema",
              "${'$'}id": "https://example.com/tool.json",
              "properties": {
                "query": {"type": "string", "description": "Search query"}
              },
              "required": ["query"]
            }
        """.trimIndent()
        val sanitized = McpProtocol.sanitizeInputSchema(raw)
        val parsed = MiniJson.parseObject(sanitized)
        assertNotNull(parsed)
        assertEquals("object", parsed!!["type"])
        assertNull(parsed["\$schema"])
        assertNull(parsed["\$id"])
        assertTrue(parsed["properties"] is Map<*, *>)

        assertEquals(McpProtocol.DEFAULT_EMPTY_SCHEMA, McpProtocol.sanitizeInputSchema(""))
        assertEquals(McpProtocol.DEFAULT_EMPTY_SCHEMA, McpProtocol.sanitizeInputSchema("not-json"))

        val noProps = MiniJson.parseObject(McpProtocol.sanitizeInputSchema("""{"type":"object"}"""))
        assertNotNull(noProps)
        assertTrue(noProps!!["properties"] is Map<*, *>)
    }

    @Test
    fun jsonRpcBuildersAndParser_handleInitializeListCallAndErrors() {
        val initJson = McpProtocol.buildInitializeRequest(id = 7)
        val initObj = MiniJson.parseObject(initJson)!!
        assertEquals("2.0", initObj["jsonrpc"])
        assertEquals(7L, (initObj["id"] as Number).toLong())
        assertEquals("initialize", initObj["method"])

        val listJson = McpProtocol.buildToolsListRequest(id = 8, cursor = "page-2")
        val listObj = MiniJson.parseObject(listJson)!!
        assertEquals("tools/list", listObj["method"])
        assertEquals("page-2", (listObj["params"] as Map<*, *>)["cursor"])

        val callJson = McpProtocol.buildToolCallRequest(
            id = 9,
            toolName = "query-docs",
            argumentsJson = """{"libraryId":"/kotlin/kotlinx.coroutines","topic":"Flow"}"""
        )
        val callObj = MiniJson.parseObject(callJson)!!
        val params = callObj["params"] as Map<*, *>
        assertEquals("query-docs", params["name"])
        assertEquals("Flow", (params["arguments"] as Map<*, *>)["topic"])

        val invalidArgsCall = MiniJson.parseObject(
            McpProtocol.buildToolCallRequest(id = 10, toolName = "ping", argumentsJson = "not json")
        )!!
        assertTrue(((invalidArgsCall["params"] as Map<*, *>)["arguments"] as Map<*, *>).isEmpty())

        val okResp = McpProtocol.parseJsonRpcMessage(
            """{"jsonrpc":"2.0","id":7,"result":{"protocolVersion":"2025-03-26","serverInfo":{"name":"Context7"}}}"""
        )
        assertNotNull(okResp)
        assertEquals("7", okResp!!.id)
        val (srvName, protoVer) = McpProtocol.parseInitializeResult(okResp.result!!)
        assertEquals("Context7", srvName)
        assertEquals("2025-03-26", protoVer)

        val errResp = McpProtocol.parseJsonRpcMessage(
            """{"jsonrpc":"2.0","id":9,"error":{"code":-32602,"message":"Invalid params"}}"""
        )
        assertNotNull(errResp)
        assertEquals(-32602, errResp!!.errorCode)
        assertEquals("Invalid params", errResp.errorMessage)
    }

    @Test
    fun sseParser_handlesCommentsNotificationsMultilineAndLegacyEndpoint() {
        val sseStream = """
            : keep-alive

            event: message
            data: {"jsonrpc":"2.0","method":"notifications/progress","params":{"progress":1}}

            event: message
            data: {"jsonrpc":"2.0","id":42,
            data: "result":{"content":[{"type":"text","text":"done"}]}}

        """.trimIndent()

        val parsed = McpProtocol.parseJsonRpcFromSse(sseStream, expectedId = 42)
        assertNotNull(parsed)
        assertEquals("42", parsed!!.id)
        val outcome = McpProtocol.parseToolCallResult(parsed.result!!)
        assertFalse(outcome.isError)
        assertEquals("done", outcome.text)

        val endpointBlock = "event: endpoint\ndata: /mcp_server/messages?session_id=xyz99\n"
        val ep = McpProtocol.parseSseEndpointEvent(endpointBlock)
        assertEquals("/mcp_server/messages?session_id=xyz99", ep)
        assertEquals(
            "http://192.168.1.10:8123/mcp_server/messages?session_id=xyz99",
            McpProtocol.resolveRelativeEndpoint("http://192.168.1.10:8123/mcp_server/sse", ep!!)
        )
        assertEquals(
            "https://example.com/api/messages?id=1",
            McpProtocol.resolveRelativeEndpoint("https://example.com/api/sse", "messages?id=1")
        )
        assertEquals(
            "https://other.host/rpc",
            McpProtocol.resolveRelativeEndpoint("https://example.com/sse", "https://other.host/rpc")
        )
    }

    @Test
    fun parseToolsListAndCallResults_extractAnnotationsResourcesAndStructuredFallback() {
        val listResult = MiniJson.parseObject(
            """
            {
              "tools": [
                {
                  "name": "read_docs",
                  "description": "Search docs",
                  "inputSchema": {"type":"object","properties":{"q":{"type":"string"}}},
                  "annotations": {"readOnlyHint": true, "destructiveHint": false}
                },
                {
                  "name": "read_docs",
                  "description": "Duplicate should be ignored"
                },
                {
                  "name": "purge_cache",
                  "description": "Clear cache",
                  "annotations": {"destructiveHint": true}
                }
              ],
              "nextCursor": "cursor-2"
            }
            """.trimIndent()
        )!!
        val (tools, cursor) = McpProtocol.parseToolsListResult(listResult)
        assertEquals(2, tools.size)
        assertEquals("cursor-2", cursor)
        assertTrue(tools[0].annotations.readOnlyHint)
        assertFalse(tools[0].annotations.destructiveHint)
        assertTrue(tools[1].annotations.destructiveHint)

        val richResult = MiniJson.parseObject(
            """
            {
              "content": [
                {"type": "text", "text": "Temperature: 22.5 C"},
                {"type": "resource", "resource": {"uri": "ha://sensor/temp", "text": "living_room"}},
                {"type": "image", "mimeType": "image/png", "data": "AAAA"}
              ],
              "isError": false
            }
            """.trimIndent()
        )!!
        val richOutcome = McpProtocol.parseToolCallResult(richResult)
        assertFalse(richOutcome.isError)
        assertTrue(richOutcome.text.contains("Temperature: 22.5 C"))
        assertTrue(richOutcome.text.contains("ha://sensor/temp"))
        assertTrue(richOutcome.text.contains("image/png"))

        val structuredOnly = MiniJson.parseObject(
            """
            {
              "content": [],
              "structuredContent": {"ok": true, "count": 3},
              "isError": true
            }
            """.trimIndent()
        )!!
        val structuredOutcome = McpProtocol.parseToolCallResult(structuredOnly)
        assertTrue(structuredOutcome.isError)
        assertTrue(structuredOutcome.text.contains("\"count\":3"))
    }

    @Test
    fun registry_filtersDisabledServersDisambiguatesDuplicatesAndBuildsPromptNote() {
        val tool = McpToolInfo(name = "ping", description = "Ping server")
        val srv1 = McpServerConfig(
            id = "s1",
            name = "Home",
            url = "http://192.168.1.10:8123/mcp",
            enabled = true,
            tools = listOf(tool)
        )
        val srv2 = McpServerConfig(
            id = "s2",
            name = "Home",
            url = "http://192.168.1.11:8123/mcp",
            enabled = true,
            tools = listOf(tool)
        )
        val disabled = McpServerConfig(
            id = "s3",
            name = "Disabled",
            url = "https://disabled.example/mcp",
            enabled = false,
            tools = listOf(McpToolInfo(name = "hidden"))
        )

        McpToolRegistry.updateServers(listOf(srv1, srv2, disabled))

        assertEquals(2, McpToolRegistry.activeTools().size)
        assertEquals(2, McpToolRegistry.activeServerCount())

        val names = McpToolRegistry.activeToolNames()
        assertTrue("mcp__home__ping" in names)
        assertTrue("mcp__home__ping_2" in names)
        assertEquals("s1", McpToolRegistry.resolve("mcp__home__ping")?.server?.id)
        assertEquals("s2", McpToolRegistry.resolve("functions:mcp__home__ping_2")?.server?.id)
        assertNull(McpToolRegistry.resolve("mcp__disabled__hidden"))

        val note = McpToolRegistry.systemPromptNote()
        assertTrue(note.contains("Home (1)"))
        assertFalse(note.contains("Disabled"))

        McpToolRegistry.clear()
        assertTrue(McpToolRegistry.activeTools().isEmpty())
        assertEquals("", McpToolRegistry.systemPromptNote())
    }
}
