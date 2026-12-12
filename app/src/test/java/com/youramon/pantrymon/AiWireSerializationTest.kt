package com.youramon.pantrymon

import com.youramon.pantrymon.ai.AiChatTurn
import com.youramon.pantrymon.ai.AiToolCall
import com.youramon.pantrymon.ai.AiToolDefinition
import com.youramon.pantrymon.ai.AnthropicClient
import com.youramon.pantrymon.ai.GeminiClient
import com.youramon.pantrymon.ai.OpenAiCompatibleClient
import com.youramon.pantrymon.model.AiProvider
import com.youramon.pantrymon.model.AiSettings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiWireSerializationTest {

    private val sampleTool = AiToolDefinition(
        name = "get_pantry_inventory",
        description = "Read pantry items",
        parametersSchema = buildJsonObject {
            put("type", "object")
            put("properties", buildJsonObject {
                put("location", buildJsonObject { put("type", "string") })
            })
        }
    )

    private val sampleTurns = listOf(
        AiChatTurn.UserTurn(text = "What is in my fridge?", images = listOf(byteArrayOf(1, 2, 3))),
        AiChatTurn.AssistantTurn(
            text = null,
            toolCalls = listOf(
                AiToolCall(
                    id = "call_1",
                    name = "get_pantry_inventory",
                    arguments = buildJsonObject { put("location", "fridge") },
                    thoughtSignature = "sig_abc"
                )
            )
        ),
        AiChatTurn.ToolResultTurn(
            toolCallId = "call_1",
            toolName = "get_pantry_inventory",
            contentJson = """{"returned_count":1}"""
        )
    )

    @Test
    fun `GeminiClient serializes request with thoughtSignature and parses functionCall response`() {
        val req = GeminiClient.buildRequestJson(
            systemPrompt = "You are a chef.",
            turns = sampleTurns,
            tools = listOf(sampleTool),
            jsonOutput = true
        )

        assertTrue(req.containsKey("systemInstruction"))
        assertEquals("application/json", req["generationConfig"]!!.jsonObject["responseMimeType"]!!.jsonPrimitive.content)

        val contents = req["contents"]!!.jsonArray
        assertEquals(3, contents.size)
        val modelParts = contents[1].jsonObject["parts"]!!.jsonArray
        assertEquals("sig_abc", modelParts[0].jsonObject["thoughtSignature"]!!.jsonPrimitive.content)

        val rawResponse = """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      {"thought": true, "text": "internal reasoning"},
                      {"text": "Let me check."},
                      {"functionCall": {"name": "get_pantry_inventory", "args": {"location": "fridge"}}, "thoughtSignature": "sig_next"}
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        val parsed = GeminiClient.parseResponseJson(rawResponse)
        assertEquals("Let me check.", parsed.text)
        assertEquals(1, parsed.toolCalls.size)
        assertEquals("get_pantry_inventory", parsed.toolCalls[0].name)
        assertEquals("fridge", parsed.toolCalls[0].arguments["location"]?.jsonPrimitive?.contentOrNull)
        assertEquals("sig_next", parsed.toolCalls[0].thoughtSignature)
    }

    @Test
    fun `OpenAiCompatibleClient serializes multimodal and tool turns and parses tool_calls`() {
        val req = OpenAiCompatibleClient.buildRequestJson(
            model = "gpt-4.1-mini",
            systemPrompt = "System",
            turns = sampleTurns,
            tools = listOf(sampleTool)
        )

        assertEquals("gpt-4.1-mini", req["model"]!!.jsonPrimitive.content)
        val messages = req["messages"]!!.jsonArray
        assertEquals(4, messages.size)
        assertEquals("system", messages[0].jsonObject["role"]!!.jsonPrimitive.content)
        assertEquals("tool", messages[3].jsonObject["role"]!!.jsonPrimitive.content)
        assertEquals("call_1", messages[3].jsonObject["tool_call_id"]!!.jsonPrimitive.content)

        val rawResponse = """
            {
              "choices": [
                {
                  "message": {
                    "role": "assistant",
                    "content": "Checking your pantry now.",
                    "tool_calls": [
                      {
                        "id": "call_xyz",
                        "type": "function",
                        "function": {
                          "name": "get_pantry_inventory",
                          "arguments": "{\"location\":\"freezer\"}"
                        }
                      }
                    ]
                  }
                }
              ]
            }
        """.trimIndent()

        val parsed = OpenAiCompatibleClient.parseResponseJson(rawResponse)
        assertEquals("Checking your pantry now.", parsed.text)
        assertEquals(1, parsed.toolCalls.size)
        assertEquals("call_xyz", parsed.toolCalls[0].id)
        assertEquals("freezer", parsed.toolCalls[0].arguments["location"]?.jsonPrimitive?.contentOrNull)
    }

    @Test
    fun `AnthropicClient serializes input_schema and parses tool_use blocks`() {
        val req = AnthropicClient.buildRequestJson(
            model = "claude-sonnet-4-20250514",
            systemPrompt = "System",
            turns = sampleTurns,
            tools = listOf(sampleTool)
        )

        assertEquals("claude-sonnet-4-20250514", req["model"]!!.jsonPrimitive.content)
        assertEquals("System", req["system"]!!.jsonPrimitive.content)
        assertEquals("input_schema", req["tools"]!!.jsonArray[0].jsonObject.keys.first { it == "input_schema" })

        val rawResponse = """
            {
              "content": [
                {"type": "text", "text": "I will check your fridge."},
                {"type": "tool_use", "id": "toolu_123", "name": "get_pantry_inventory", "input": {"location": "fridge"}}
              ]
            }
        """.trimIndent()

        val parsed = AnthropicClient.parseResponseJson(rawResponse)
        assertEquals("I will check your fridge.", parsed.text)
        assertEquals(1, parsed.toolCalls.size)
        assertEquals("toolu_123", parsed.toolCalls[0].id)
        assertEquals("get_pantry_inventory", parsed.toolCalls[0].name)
        assertEquals("fridge", parsed.toolCalls[0].arguments["location"]?.jsonPrimitive?.contentOrNull)
    }

    @Test
    fun `AiSettings preserves per-provider custom models and decodes legacy JSON`() {
        val legacyJson = """{"provider":"OPENROUTER","model":"anthropic/claude-3.7-sonnet"}"""
        val decoded = Json { ignoreUnknownKeys = true; coerceInputValues = true }
            .decodeFromString<AiSettings>(legacyJson)

        assertEquals(AiProvider.OPENROUTER, decoded.provider)
        assertEquals("anthropic/claude-3.7-sonnet", decoded.effectiveModel())
        assertEquals("anthropic/claude-3.7-sonnet", decoded.modelFor(AiProvider.OPENROUTER))
        assertEquals(AiProvider.GEMINI.defaultModel, decoded.modelFor(AiProvider.GEMINI))

        val multi = decoded.copy(
            provider = AiProvider.GEMINI,
            model = "gemini-2.5-pro",
            customModels = mapOf(
                AiProvider.OPENROUTER.wireName to "anthropic/claude-3.7-sonnet",
                AiProvider.GEMINI.wireName to "gemini-2.5-pro"
            )
        )
        assertEquals("anthropic/claude-3.7-sonnet", multi.modelFor(AiProvider.OPENROUTER))
        assertEquals("gemini-2.5-pro", multi.modelFor(AiProvider.GEMINI))
        assertEquals(AiProvider.OPENAI.defaultModel, multi.modelFor(AiProvider.OPENAI))
    }
}
