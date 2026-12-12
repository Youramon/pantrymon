package com.youramon.pantryramon.ai

import com.youramon.pantryramon.model.AiProvider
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

object OpenAiCompatibleClient {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val json = Json { ignoreUnknownKeys = true }

    internal fun buildRequestJson(
        model: String,
        systemPrompt: String?,
        turns: List<AiChatTurn>,
        tools: List<AiToolDefinition> = emptyList()
    ): JsonObject = buildJsonObject {
        put("model", model)
        put("messages", buildJsonArray {
            if (!systemPrompt.isNullOrBlank()) {
                add(buildJsonObject {
                    put("role", "system")
                    put("content", systemPrompt)
                })
            }

            turns.forEach { turn ->
                when (turn) {
                    is AiChatTurn.UserTurn -> {
                        if (turn.images.isEmpty()) {
                            add(buildJsonObject {
                                put("role", "user")
                                put("content", turn.text)
                            })
                        } else {
                            add(buildJsonObject {
                                put("role", "user")
                                put("content", buildJsonArray {
                                    turn.images.forEach { bytes ->
                                        add(buildJsonObject {
                                            put("type", "image_url")
                                            putJsonObject("image_url") {
                                                put(
                                                    "url",
                                                    "data:image/jpeg;base64,${Base64.getEncoder().encodeToString(bytes)}"
                                                )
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
                    }
                    is AiChatTurn.AssistantTurn -> {
                        add(buildJsonObject {
                            put("role", "assistant")
                            if (turn.text != null) {
                                put("content", turn.text)
                            } else if (turn.toolCalls.isEmpty()) {
                                put("content", "")
                            }
                            if (turn.toolCalls.isNotEmpty()) {
                                put("tool_calls", buildJsonArray {
                                    turn.toolCalls.forEach { call ->
                                        add(buildJsonObject {
                                            put("id", call.id)
                                            put("type", "function")
                                            putJsonObject("function") {
                                                put("name", call.name)
                                                put("arguments", call.arguments.toString())
                                            }
                                        })
                                    }
                                })
                            }
                        })
                    }
                    is AiChatTurn.ToolResultTurn -> {
                        add(buildJsonObject {
                            put("role", "tool")
                            put("tool_call_id", turn.toolCallId)
                            put("content", turn.contentJson)
                        })
                    }
                }
            }
        })

        if (tools.isNotEmpty()) {
            put("tools", buildJsonArray {
                tools.forEach { tool ->
                    add(buildJsonObject {
                        put("type", "function")
                        putJsonObject("function") {
                            put("name", tool.name)
                            put("description", tool.description)
                            put("parameters", tool.parametersSchema)
                        }
                    })
                }
            })
        }
    }

    internal fun parseResponseJson(raw: String): AiResponse {
        val root = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
            ?: throw AiError.InvalidResponse
        val choices = root["choices"] as? JsonArray ?: throw AiError.InvalidResponse
        val first = choices.firstOrNull() as? JsonObject ?: throw AiError.InvalidResponse
        val message = first["message"] as? JsonObject ?: throw AiError.InvalidResponse

        val text = when (val contentElem = message["content"]) {
            is JsonPrimitive -> contentElem.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            is JsonArray -> contentElem.mapNotNull { block ->
                ((block as? JsonObject)?.get("text") as? JsonPrimitive)?.contentOrNull
            }.joinToString("\n").trim().takeIf { it.isNotEmpty() }
            else -> null
        }

        val toolCalls = (message["tool_calls"] as? JsonArray)?.mapNotNull { item ->
            val callObj = item as? JsonObject ?: return@mapNotNull null
            val id = (callObj["id"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }
                ?: UUID.randomUUID().toString()
            val fn = callObj["function"] as? JsonObject ?: return@mapNotNull null
            val name = (fn["name"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }
                ?: return@mapNotNull null
            val argsStr = (fn["arguments"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            val argsObj = runCatching {
                json.parseToJsonElement(argsStr) as? JsonObject
            }.getOrNull() ?: JsonObject(emptyMap())
            AiToolCall(id = id, name = name, arguments = argsObj)
        }.orEmpty()

        if (text == null && toolCalls.isEmpty()) {
            throw AiError.InvalidResponse
        }
        return AiResponse(text = text, toolCalls = toolCalls)
    }

    fun execute(
        client: OkHttpClient,
        provider: AiProvider,
        baseUrl: String,
        model: String,
        apiKey: String?,
        systemPrompt: String?,
        turns: List<AiChatTurn>,
        tools: List<AiToolDefinition> = emptyList()
    ): AiResponse {
        val cleanBase = baseUrl.trimEnd('/')
        val url = if (cleanBase.endsWith("/chat/completions")) cleanBase else "$cleanBase/chat/completions"
        val payload = buildRequestJson(model, systemPrompt, turns, tools).toString()

        val builder = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .post(payload.toRequestBody(jsonMedia))
        if (!apiKey.isNullOrBlank()) {
            builder.header("Authorization", "Bearer $apiKey")
        }
        if (provider == AiProvider.OPENROUTER) {
            builder.header("HTTP-Referer", "https://github.com/Youramon/pantryramon-ai")
            builder.header("X-Title", "PantryRamon")
        }

        val bodyStr = HttpCallExecutor.execute(client, builder.build())
        return parseResponseJson(bodyStr)
    }
}
