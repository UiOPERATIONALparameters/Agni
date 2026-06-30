package com.agni.agent.core.storage

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A user-configured LLM provider profile.
 *
 * Supports any OpenAI-compatible endpoint via baseUrl + apiKey + model.
 * Non-OpenAI providers (Anthropic, Gemini) are handled by adapters in [com.agni.agent.core.llm]
 * keyed off the [providerKind] field.
 */
@Entity(tableName = "provider_profiles")
data class ProviderProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,                  // user-given label, e.g. "My OpenAI"
    val providerKind: String,          // "openai" | "anthropic" | "gemini" | "openrouter" | "deepseek" | "groq" | "ollama" | "custom"
    val baseUrl: String,               // e.g. "https://api.openai.com/v1"
    val apiKeyCipher: String,          // encrypted API key (KeystoreSecretBox)
    val model: String,                 // e.g. "gpt-4o-mini" or "claude-3-5-sonnet-20241022"
    val visionSupported: Boolean = true,
    val toolCallSupported: Boolean = true,
    val isDefault: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
)
