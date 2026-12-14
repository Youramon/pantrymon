package com.youramon.pantrymon.ai

import android.content.Context
import com.youramon.pantrymon.R
import kotlinx.serialization.json.JsonObject

data class AiToolDefinition(
    val name: String,
    val description: String,
    val parametersSchema: JsonObject
)

data class AiToolCall(
    val id: String,
    val name: String,
    val arguments: JsonObject,
    val thoughtSignature: String? = null
)

sealed interface AiChatTurn {
    data class UserTurn(
        val text: String,
        val images: List<ByteArray> = emptyList()
    ) : AiChatTurn

    data class AssistantTurn(
        val text: String?,
        val toolCalls: List<AiToolCall> = emptyList()
    ) : AiChatTurn

    data class ToolResultTurn(
        val toolCallId: String,
        val toolName: String,
        val contentJson: String
    ) : AiChatTurn
}

data class AiResponse(
    val text: String?,
    val toolCalls: List<AiToolCall> = emptyList()
)

sealed class AiError(message: String, cause: Throwable? = null) : Exception(message, cause) {
    data object MissingApiKey : AiError("API key is missing")
    data object Unauthorized : AiError("API key rejected (401/403)")
    data object RateLimited : AiError("Rate limit exceeded (429)")
    data object Network : AiError("Network error")
    data object Timeout : AiError("Request timed out")
    data object InvalidResponse : AiError("Could not parse AI response")
    class Api(val statusCode: Int, message: String) : AiError("HTTP $statusCode: $message")

    companion object {
        /** A readable message for any failure, so no error ends up as a crash or an empty hint. */
        fun messageFor(error: Throwable, context: Context): String = when (error) {
            is AiError -> error.userMessage(context)
            else -> context.getString(
                R.string.error_unexpected,
                listOfNotNull(error.javaClass.simpleName, error.localizedMessage).joinToString(": ").take(200)
            )
        }
    }

    fun userMessage(context: Context): String = when (this) {
        MissingApiKey -> context.getString(R.string.ai_missing_key_message)
        Unauthorized -> context.getString(R.string.ai_error_unauthorized)
        RateLimited -> context.getString(R.string.ai_error_rate_limited)
        Network -> context.getString(R.string.ai_error_network)
        Timeout -> context.getString(R.string.ai_error_timeout)
        InvalidResponse -> context.getString(R.string.ai_error_invalid_response)
        is Api -> context.getString(R.string.ai_error_http, statusCode, message.orEmpty().take(120))
    }
}
