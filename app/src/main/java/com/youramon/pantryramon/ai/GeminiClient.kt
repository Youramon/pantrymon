package com.youramon.pantryramon.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.Base64
import java.util.UUID

object GeminiClient {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val json = Json { ignoreUnknownKeys = true }

    internal fun buildRequestJson(
        systemPrompt: String?,
        turns: List<AiChatTurn>,
        tools: List<AiToolDefinition> = emptyList(),
        jsonOutput: Boolean = false
    ): JsonObject = buildJsonObject {
        if (!systemPrompt.isNullOrBlank()) {
            putJsonObject("systemInstruction") {
                putJsonArray("parts") {
                    add(buildJsonObject { put("text", systemPrompt) })
                }
            }
        }

        put("contents", buildJsonArray {
            turns.forEach { turn ->
                when (turn) {
                    is AiChatTurn.UserTurn -> {
                        add(buildJsonObject {
                            put("role", "user")
                            put("parts", buildJsonArray {
                                turn.images.forEach { bytes ->
                                    add(buildJsonObject {
                                        putJsonObject("inlineData") {
                                            put("mimeType", "image/jpeg")
                                            put("data", Base64.getEncoder().encodeToString(bytes))
                                        }
                                    })
                                }
                                if (turn.text.isNotEmpty()) {
                                    add(buildJsonObject { put("text", turn.text) })
                                }
                            })
                        })
                    }
                    is AiChatTurn.AssistantTurn -> {
                        add(buildJsonObject {
                            put("role", "model")
                            put("parts", buildJsonArray {
                                turn.text?.takeIf { it.isNotEmpty() }?.let { txt ->
                                    add(buildJsonObject { put("text", txt) })
                                }
                                turn.toolCalls.forEach { call ->
                                    add(buildJsonObject {
                                        putJsonObject("functionCall") {
                                            put("name", call.name)
                                            put("args", call.arguments)
                                        }
                                        call.thoughtSignature?.let { put("thoughtSignature", it) }
                                    })
                                }
                            })
                        })
                    }
                    is AiChatTurn.ToolResultTurn -> {
                        val responseObj = runCatching {
                            json.parseToJsonElement(turn.contentJson) as? JsonObject
                        }.getOrNull() ?: buildJsonObject { put("result", turn.contentJson) }
                        add(buildJsonObject {
                            put("role", "user")
                            put("parts", buildJsonArray {
                                add(buildJsonObject {
                                    putJsonObject("functionResponse") {
                                        put("name", turn.toolName)
                                        putJsonObject("response") {
                                            put("name", turn.toolName)
                                            put("content", responseObj)
                                        }
                                    }
                                })
                            })
                        })
                    }
                }
            }
        })

        if (tools.isNotEmpty()) {
            put("tools", buildJsonArray {
                add(buildJsonObject {
                    put("functionDeclarations", buildJsonArray {
                        tools.forEach { tool ->
                            add(buildJsonObject {
                                put("name", tool.name)
                                put("description", tool.description)
                                put("parameters", tool.parametersSchema)
                            })
                        }
                    })
                })
            })
        }

        if (jsonOutput) {
            putJsonObject("generationConfig") {
                put("responseMimeType", "application/json")
            }
        }
    }

    internal fun parseResponseJson(raw: String): AiResponse {
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
            ?: throw AiError.InvalidResponse
        val candidates = (root["candidates"] as? JsonArray) ?: throw AiError.InvalidResponse
        val first = candidates.firstOrNull() as? JsonObject ?: throw AiError.InvalidResponse
        val content = first["content"] as? JsonObject ?: throw AiError.InvalidResponse
        val parts = content["parts"] as? JsonArray ?: emptyList()

        val textParts = mutableListOf<String>()
        val toolCalls = mutableListOf<AiToolCall>()

        for (element in parts) {
            val part = element as? JsonObject ?: continue
            val isThought = (part["thought"] as? JsonPrimitive)?.contentOrNull == "true"
            if (!isThought) {
                (part["text"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }?.let {
                    textParts += it
                }
            }
            val fnCall = part["functionCall"] as? JsonObject
            if (fnCall != null) {
                val fnName = (fnCall["name"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                val argsObj = (fnCall["args"] as? JsonObject) ?: JsonObject(emptyMap())
                val signature = (part["thoughtSignature"] as? JsonPrimitive)?.contentOrNull
                if (fnName.isNotEmpty()) {
                    toolCalls += AiToolCall(
                        id = UUID.randomUUID().toString(),
                        name = fnName,
                        arguments = argsObj,
                        thoughtSignature = signature
                    )
                }
            }
        }

        val combinedText = textParts.joinToString("\n").trim().takeIf { it.isNotEmpty() }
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
        tools: List<AiToolDefinition> = emptyList(),
        jsonOutput: Boolean = false
    ): AiResponse {
        val cleanBase = baseUrl.trimEnd('/')
        val url = "$cleanBase/v1beta/models/$model:generateContent"
        val payload = buildRequestJson(systemPrompt, turns, tools, jsonOutput).toString()

        val request = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .header("X-goog-api-key", apiKey)
            .post(payload.toRequestBody(jsonMedia))
            .build()

        val bodyStr = HttpCallExecutor.execute(client, request)
        return parseResponseJson(bodyStr)
    }
}
