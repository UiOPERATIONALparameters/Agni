package com.agni.agent.core.llm

import com.agni.agent.core.agent.AgentAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * OpenAI-compatible provider using raw OkHttp.
 *
 * Works with: OpenAI, OpenRouter, DeepSeek, Groq, Mistral, Together, Fireworks,
 * Qwen DashScope compatible mode, Doubao Ark, local Ollama, llama.cpp server,
 * MLC-LLM server, LM Studio.
 *
 * Just point baseUrl + apiKey + model at it.
 *
 * Implementation notes:
 *   - Non-streaming (simpler + works on more providers — many OpenAI-compat providers
 *     have buggy SSE implementations)
 *   - Vision: send images as content parts with `image_url` type + data URI
 *   - Tool calls: schema spec sent, parsed from response. Currently we don't actually
 *     use tool calls for the agent loop (we use structured JSON output instead), but
 *     the path is here for future use.
 */
@Singleton
class OpenAiCompatProvider @Inject constructor() : LlmProvider {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        isLenient = true
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    override suspend fun streamChat(
        baseUrl: String,
        apiKey: String,
        model: String,
        messages: List<ChatMessage>,
        tools: List<ToolSpec>,
        temperature: Double,
        maxTokens: Int,
        onDelta: (Delta) -> Unit,
    ): AssistantTurn = withContext(Dispatchers.IO) {

        val body = buildRequestBody(model, messages, tools, temperature, maxTokens)
        val url = buildEndpoint(baseUrl)
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .header("Accept", "application/json")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()

        try {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val errBody = resp.body?.string()?.take(500) ?: "<no body>"
                    throw RuntimeException("HTTP ${resp.code}: $errBody")
                }
                val rawText = resp.body?.string()
                    ?: throw RuntimeException("Empty response body")
                val root = json.parseToJsonElement(rawText).jsonObject
                val choice = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                    ?: throw RuntimeException("No choices in response")
                val msg = choice["message"]?.jsonObject ?: emptyJsonObject
                val text = msg["content"]?.jsonPrimitive?.contentOrNullSafe() ?: ""
                onDelta(Delta.Text(text))
                val tcs = msg["tool_calls"]?.jsonArray?.mapIndexedNotNull { i, tc ->
                    val obj = tc.jsonObject
                    val id = obj["id"]?.jsonPrimitive?.content ?: "call_$i"
                    val fn = obj["function"]?.jsonObject ?: return@mapIndexedNotNull null
                    val name = fn["name"]?.jsonPrimitive?.content ?: return@mapIndexedNotNull null
                    val args = fn["arguments"]?.jsonPrimitive?.content ?: "{}"
                    ToolCall(id = id, name = name, arguments = args)
                } ?: emptyList()
                val usage = root["usage"]?.jsonObject
                val tokensIn = usage?.get("prompt_tokens")?.jsonPrimitive?.longOrNullSafe() ?: 0L
                val tokensOut = usage?.get("completion_tokens")?.jsonPrimitive?.longOrNullSafe() ?: 0L
                onDelta(Delta.Done)
                AssistantTurn(text = text, toolCalls = tcs, tokensIn = tokensIn, tokensOut = tokensOut)
            }
        } catch (e: Throwable) {
            throw e
        }
    }

    override suspend fun testConnection(baseUrl: String, apiKey: String, model: String): Boolean {
        return try {
            val turn = streamChat(
                baseUrl = baseUrl,
                apiKey = apiKey,
                model = model,
                messages = listOf(ChatMessage(role = ChatMessage.Role.USER, content = "ping")),
                tools = emptyList(),
                temperature = 0.0,
                maxTokens = 8,
            ) {}
            turn.text.isNotEmpty() || turn.toolCalls.isNotEmpty()
        } catch (_: Throwable) {
            false
        }
    }

    // ───────────────────────── request body ─────────────────────────

    private fun buildRequestBody(
        model: String,
        messages: List<ChatMessage>,
        tools: List<ToolSpec>,
        temperature: Double,
        maxTokens: Int,
    ): String {
        val root = buildJsonObject {
            put("model", model)
            put("temperature", temperature)
            put("max_tokens", maxTokens)
            put("messages", JsonArray(messages.map { it.toJson() }))
            if (tools.isNotEmpty()) {
                put("tools", JsonArray(tools.map { it.toJson() }))
            }
        }
        return json.encodeToString(JsonObject.serializer(), root)
    }

    private fun buildEndpoint(baseUrl: String): String {
        val trimmed = baseUrl.trimEnd('/')
        // If user already includes /chat/completions, don't add again
        return when {
            trimmed.endsWith("/chat/completions") -> trimmed
            trimmed.endsWith("/v1") -> "$trimmed/chat/completions"
            else -> "$trimmed/v1/chat/completions"  // assumes bare host
        }
    }

    private fun ChatMessage.toJson(): JsonElement {
        val root = buildJsonObject {
            put("role", when (role) {
                ChatMessage.Role.SYSTEM -> "system"
                ChatMessage.Role.USER -> "user"
                ChatMessage.Role.ASSISTANT -> "assistant"
                ChatMessage.Role.TOOL -> "tool"
            })
            if (!content.isNullOrEmpty() && images.isEmpty()) {
                put("content", content)
            } else if (images.isNotEmpty()) {
                // Multi-part content (text + images)
                put("content", JsonArray(buildList {
                    if (!content.isNullOrEmpty()) {
                        add(buildJsonObject { put("type", "text"); put("text", content) })
                    }
                    for (img in images) {
                        add(buildJsonObject {
                            put("type", "image_url")
                            put("image_url", buildJsonObject {
                                put("url", img)
                            })
                        })
                    }
                }))
            } else {
                put("content", content ?: "")
            }
            if (toolCalls.isNotEmpty()) {
                put("tool_calls", JsonArray(toolCalls.map { tc ->
                    buildJsonObject {
                        put("id", tc.id)
                        put("type", "function")
                        put("function", buildJsonObject {
                            put("name", tc.name)
                            put("arguments", tc.arguments)
                        })
                    }
                }))
            }
            if (toolCallId != null) put("tool_call_id", toolCallId)
            if (name != null) put("name", name)
        }
        return root
    }

    private fun ToolSpec.toJson(): JsonElement = buildJsonObject {
        put("type", "function")
        put("function", buildJsonObject {
            put("name", name)
            put("description", description)
            put("parameters", Json.decodeFromString(JsonElement.serializer(), parametersJson))
        })
    }

    // Helper extensions for null-safe parsing
    private fun JsonPrimitive.contentOrNullSafe(): String? = if (this.isString) content else null
    private fun JsonPrimitive.longOrNullSafe(): Long? = content.toLongOrNull()
    private val emptyJsonObject = buildJsonObject { }
}
