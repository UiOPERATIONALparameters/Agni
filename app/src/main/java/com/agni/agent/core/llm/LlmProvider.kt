package com.agni.agent.core.llm

import com.agni.agent.core.agent.AgentAction

/**
 * A chat message in our canonical (OpenAI-shaped) format.
 */
data class ChatMessage(
    val role: Role,
    val content: String? = null,
    val images: List<String> = emptyList(),  // base64 data URIs (without the data: prefix)
    val toolCalls: List<ToolCall> = emptyList(),
    val toolCallId: String? = null,
    val name: String? = null,
) {
    enum class Role { SYSTEM, USER, ASSISTANT, TOOL }
}

data class ToolCall(
    val id: String,
    val name: String,
    val arguments: String,        // raw JSON string
)

data class ToolSpec(
    val name: String,
    val description: String,
    val parametersJson: String,   // JSON schema string
)

/** A streaming delta from the LLM. */
sealed class Delta {
    data class Text(val text: String) : Delta()
    data class ToolCallDelta(val index: Int, val id: String?, val name: String?, val argumentsDelta: String?) : Delta()
    object Done : Delta()
}

/** A finalized assistant turn. */
data class AssistantTurn(
    val text: String,
    val toolCalls: List<ToolCall> = emptyList(),
    val tokensIn: Long = 0L,
    val tokensOut: Long = 0L,
)

/** The parsed agent action returned by the engine (text + structured action). */
data class AgentResponse(
    val action: AgentAction,
    val rawText: String,
    val tokensIn: Long,
    val tokensOut: Long,
)

/**
 * The LLM provider abstraction. Implementations:
 *   - [OpenAiCompatProvider]  → OpenAI / OpenRouter / DeepSeek / Groq / Mistral / Together / Ollama / Doubao Ark
 *   - (future) AnthropicAdapter, GeminiAdapter
 *
 * All providers expose the same shape — only the wire format differs.
 */
interface LlmProvider {
    /**
     * Send [messages] with optional [tools] and stream back [Delta]s.
     * Returns a Flow that completes when the turn is done.
     */
    suspend fun streamChat(
        baseUrl: String,
        apiKey: String,
        model: String,
        messages: List<ChatMessage>,
        tools: List<ToolSpec> = emptyList(),
        temperature: Double = 0.2,
        maxTokens: Int = 1024,
        onDelta: (Delta) -> Unit,
    ): AssistantTurn

    /** Non-streaming convenience wrapper. */
    suspend fun chat(
        baseUrl: String,
        apiKey: String,
        model: String,
        messages: List<ChatMessage>,
        tools: List<ToolSpec> = emptyList(),
        temperature: Double = 0.2,
        maxTokens: Int = 1024,
    ): AssistantTurn {
        return streamChat(baseUrl, apiKey, model, messages, tools, temperature, maxTokens) {}
    }

    /** Quick connectivity test — returns true on 200/auth-OK. */
    suspend fun testConnection(baseUrl: String, apiKey: String, model: String): Boolean
}
