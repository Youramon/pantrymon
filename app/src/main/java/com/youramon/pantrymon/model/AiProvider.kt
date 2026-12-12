package com.youramon.pantrymon.model

import kotlinx.serialization.Serializable

@Serializable
enum class AiProvider(
    val wireName: String,
    val defaultModel: String,
    val defaultBaseUrl: String,
    val displayName: String,
    val supportsCustomBaseUrl: Boolean = false
) {
    GEMINI(
        wireName = "gemini",
        defaultModel = "gemini-2.5-flash",
        defaultBaseUrl = "https://generativelanguage.googleapis.com",
        displayName = "Google Gemini"
    ),
    OPENAI(
        wireName = "openai",
        defaultModel = "gpt-4.1-mini",
        defaultBaseUrl = "https://api.openai.com/v1",
        displayName = "OpenAI"
    ),
    OPENROUTER(
        wireName = "openrouter",
        defaultModel = "google/gemini-2.5-flash",
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        displayName = "OpenRouter",
        supportsCustomBaseUrl = true
    ),
    CUSTOM_OPENAI(
        wireName = "custom_openai",
        defaultModel = "gpt-4o-mini",
        defaultBaseUrl = "https://api.openai.com/v1",
        displayName = "Custom (OpenAI-compatible)",
        supportsCustomBaseUrl = true
    ),
    ANTHROPIC(
        wireName = "anthropic",
        defaultModel = "claude-sonnet-4-20250514",
        defaultBaseUrl = "https://api.anthropic.com",
        displayName = "Anthropic Claude"
    );

    companion object {
        fun fromWire(raw: String?): AiProvider =
            entries.firstOrNull { it.wireName.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true) }
                ?: GEMINI
    }
}

@Serializable
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

@Serializable
data class AiSettings(
    val provider: AiProvider = AiProvider.GEMINI,
    val model: String = AiProvider.GEMINI.defaultModel,
    val customModels: Map<String, String> = emptyMap(),
    val customBaseUrls: Map<String, String> = emptyMap(),
    val requestTimeoutSeconds: Int = 60
) {
    fun effectiveModel(): String = model.trim().ifEmpty {
        customModels[provider.wireName]?.trim().orEmpty().ifEmpty { provider.defaultModel }
    }

    fun modelFor(target: AiProvider): String =
        customModels[target.wireName]?.trim()?.takeIf { it.isNotEmpty() }
            ?: if (target == provider) effectiveModel() else target.defaultModel

    fun effectiveBaseUrl(): String =
        customBaseUrls[provider.wireName]?.trim()?.takeIf { it.isNotEmpty() }
            ?: provider.defaultBaseUrl
}
