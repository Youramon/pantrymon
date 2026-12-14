package com.youramon.pantrymon.ai

import com.youramon.pantrymon.data.ApiKeyStore
import com.youramon.pantrymon.data.SettingsStore
import com.youramon.pantrymon.model.AiProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

internal object HttpCallExecutor {
    fun execute(client: OkHttpClient, request: Request): String {
        return try {
            client.newCall(request).execute().use { resp ->
                val rawBody = resp.body?.string().orEmpty()
                when (resp.code) {
                    in 200..299 -> rawBody
                    401, 403 -> throw AiError.Unauthorized
                    429 -> throw AiError.RateLimited
                    else -> throw AiError.Api(resp.code, rawBody)
                }
            }
        } catch (e: AiError) {
            throw e
        } catch (_: SocketTimeoutException) {
            throw AiError.Timeout
        } catch (_: IOException) {
            throw AiError.Network
        }
    }
}

class AiRouter(
    private val settingsStore: SettingsStore,
    private val apiKeyStore: ApiKeyStore
) {
    private val baseClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    suspend fun completeText(
        systemPrompt: String?,
        userPrompt: String,
        jsonOutput: Boolean = false,
        minTimeoutSeconds: Int = 0
    ): String {
        val resp = chatTurn(
            systemPrompt = systemPrompt,
            turns = listOf(AiChatTurn.UserTurn(text = userPrompt)),
            tools = emptyList(),
            jsonOutput = jsonOutput,
            minTimeoutSeconds = minTimeoutSeconds
        )
        return resp.text ?: throw AiError.InvalidResponse
    }

    suspend fun completeWithImages(
        systemPrompt: String?,
        userPrompt: String,
        images: List<ByteArray>,
        jsonOutput: Boolean = false
    ): String {
        val compressed = images.map { ImageCompressor.compressForVision(it) }
        val resp = chatTurn(
            systemPrompt = systemPrompt,
            turns = listOf(AiChatTurn.UserTurn(text = userPrompt, images = compressed)),
            tools = emptyList(),
            jsonOutput = jsonOutput
        )
        return resp.text ?: throw AiError.InvalidResponse
    }

    suspend fun chatTurn(
        systemPrompt: String?,
        turns: List<AiChatTurn>,
        tools: List<AiToolDefinition> = emptyList(),
        jsonOutput: Boolean = false,
        minTimeoutSeconds: Int = 0
    ): AiResponse = withContext(Dispatchers.IO) {
        val settings = settingsStore.currentAiSettings()
        val provider = settings.provider
        val key = apiKeyStore.apiKey(provider)
        if (provider != AiProvider.CUSTOM_OPENAI && key.isNullOrBlank()) {
            throw AiError.MissingApiKey
        }
        val model = settings.effectiveModel()
        val baseUrl = settings.effectiveBaseUrl()
        val timeoutSec = maxOf(settings.requestTimeoutSeconds, minTimeoutSeconds).coerceIn(15, 180).toLong()
        val client = baseClient.newBuilder()
            .readTimeout(timeoutSec, TimeUnit.SECONDS)
            .build()

        when (provider) {
            AiProvider.GEMINI -> GeminiClient.execute(
                client = client,
                baseUrl = baseUrl,
                model = model,
                apiKey = key!!,
                systemPrompt = systemPrompt,
                turns = turns,
                tools = tools,
                jsonOutput = jsonOutput
            )
            AiProvider.OPENAI,
            AiProvider.OPENROUTER,
            AiProvider.CUSTOM_OPENAI -> OpenAiCompatibleClient.execute(
                client = client,
                provider = provider,
                baseUrl = baseUrl,
                model = model,
                apiKey = key,
                systemPrompt = systemPrompt,
                turns = turns,
                tools = tools
            )
            AiProvider.ANTHROPIC -> AnthropicClient.execute(
                client = client,
                baseUrl = baseUrl,
                model = model,
                apiKey = key!!,
                systemPrompt = systemPrompt,
                turns = turns,
                tools = tools
            )
        }
    }
}
