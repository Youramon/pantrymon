package com.youramon.pantryramon.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Base64
import java.util.UUID

object AnthropicClient {
    private const val API_VERSION = "2023-06-01"
    private const val DEFAULT_MAX_TOKENS = 4096
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val json = Json { ignoreUnknownKeys = true }

    internal fun buildRequestJson(
        model: String,
        systemPrompt: String?,
        turns: List<AiChatTurn>,
        tools: List<AiToolDefinition> = emptyList(),
        maxTokens: Int = DEFAULT_MAX_TOKENS
    ): JsonObject = buildJsonObject {
        put("model", model)
        put("max_tokens", maxTokens)
        if (!systemPrompt.isNullOrBlank()) {
            put("system", systemPrompt)
        }

        put("messages", buildJsonArray {
            turns.forEach { turn ->
                when (turn) {
                    is AiChatTurn.UserTurn -> {
                        add(buildJsonObject {
                            put("role", "user")
                            put("content", buildJsonArray {
                                turn.images.forEach { bytes ->
                                    add(buildJsonObject {
                                        put("type", "image")
                                        putJsonObject("source") {
                                            put("type", "base64")
                                            put("media_type", "image/jpeg")
                                            put("data", Base64.getEncoder().encodeToString(bytes))
                                        }
                                    })
                                }
                                if (turn.text.isNotEmpty()) {
                                    add(buildJsonObject {
                                        put("type", "text")
                                        put("text", turn.text)
                                    })
                                }
                            })
                        })
                    }
                    is AiChatTurn.AssistantTurn -> {
                        add(buildJsonObject {
                            put("role", "assistant")
                            put("content", buildJsonArray {
                                turn.text?.takeIf { it.isNotEmpty() }?.let { txt ->
                                    add(buildJsonObject {
                                        put("type", "text")
                                        put("text", txt)
                                    })
                                }
                                turn.toolCalls.forEach { call ->
                                    add(buildJsonObject {
                                        put("type", "tool_use")
                                        put("id", call.id)
                                        put("name", call.name)
                                        put("input", call.arguments)
                                    })
                                }
                            })
                        })
                    }
                    is AiChatTurn.ToolResultTurn -> {
                        add(buildJsonObject {
                            put("role", "user")
                            put("content", buildJsonArray {
                                add(buildJsonObject {
                                    put("type", "tool_result")
                                    put("tool_use_id", turn.toolCallId)
                                    put("content", turn.contentJson)
                                })
                            })
                        })
                    }
                }
            }
        })

        if (tools.isNotEmpty()) {
            put("tools", buildJsonArray {
                tools.forEach { tool ->
                    add(buildJsonObject {
                        put("name", tool.name)
                        put("description", tool.description)
                        put("input_schema", tool.parametersSchema)
                    })
                }
            })
        }
    }

    internal fun parseResponseJson(raw: String): AiResponse {
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
            ?: throw AiError.InvalidResponse
        val blocks = root["content"] as? JsonArray ?: throw AiError.InvalidResponse

        val texts = mutableListOf<String>()
        val toolCalls = mutableListOf<AiToolCall>()

        for (element in blocks) {
            val block = element as? JsonObject ?: continue
            when ((block["type"] as? JsonPrimitive)?.contentOrNull) {
                "text" -> {
                    (block["text"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }?.let {
                        texts += it
                    }
                }
                "tool_use" -> {
                    val id = (block["id"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }
                        ?: UUID.randomUUID().toString()
                    val name = (block["name"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }
                        ?: continue
                    val input = (block["input"] as? JsonObject) ?: JsonObject(emptyMap())
                    toolCalls += AiToolCall(id = id, name = name, arguments = input)
                }
            }
        }

        val combinedText = texts.joinToString("\n").trim().takeIf { it.isNotEmpty() }
        if (combinedText == null && toolCalls.isEmpty()) {
            throw AiError.InvalidResponse
        }
        return AiResponse(text = combinedText, toolCalls = toolCalls)
    }

    fun execute(
        client: OkHttpClient,
        baseUrl: String,
        model: String,
        apiKey: String,
        systemPrompt: String?,
        turns: List<AiChatTurn>,
        tools: List<AiToolDefinition> = emptyList()
    ): AiResponse {
        val cleanBase = baseUrl.trimEnd('/')
        val url = "$cleanBase/v1/messages"
        val payload = buildRequestJson(model, systemPrompt, turns, tools).toString()

        val request = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .header("x-api-key", apiKey)
            .header("anthropic-version", API_VERSION)
            .post(payload.toRequestBody(jsonMedia))
            .build()

        val bodyStr = HttpCallExecutor.execute(client, request)
        return parseResponseJson(bodyStr)
    }
}
