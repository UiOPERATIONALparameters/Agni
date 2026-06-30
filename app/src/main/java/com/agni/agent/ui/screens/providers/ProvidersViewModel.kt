package com.agni.agent.ui.screens.providers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.agni.agent.core.llm.LlmProvider
import com.agni.agent.core.security.KeystoreSecretBox
import com.agni.agent.core.storage.ProviderProfileDao
import com.agni.agent.core.storage.ProviderProfileEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ProviderFormState(
    val name: String = "",
    val baseUrl: String = "https://api.openai.com/v1",
    val apiKey: String = "",
    val model: String = "gpt-4o-mini",
    val visionSupported: Boolean = true,
    val toolCallSupported: Boolean = true,
)

sealed class TestResult {
    object Running : TestResult()
    object Success : TestResult()
    data class Failed(val message: String) : TestResult()
}

data class ProvidersUiState(
    val profiles: List<ProviderProfileEntity> = emptyList(),
    val formState: ProviderFormState = ProviderFormState(),
    val testResult: TestResult? = null,
)

enum class ProviderPreset(
    val displayName: String,
    val baseUrl: String,
    val defaultModel: String,
    val visionSupported: Boolean = true,
    val toolCallSupported: Boolean = true,
) {
    OPENAI("OpenAI", "https://api.openai.com/v1", "gpt-4o-mini"),
    OPENROUTER("OpenRouter (access 100s of models)", "https://openrouter.ai/api/v1", "anthropic/claude-3.5-sonnet"),
    DEEPSEEK("DeepSeek (cheapest, vision)", "https://api.deepseek.com", "deepseek-chat"),
    GROQ("Groq (very fast)", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile", visionSupported = false),
    MISTRAL("Mistral", "https://api.mistral.ai/v1", "mistral-small-latest", visionSupported = true),
    TOGETHER("Together.ai", "https://api.together.xyz/v1", "meta-llama/Llama-3.3-70B-Instruct-Turbo", visionSupported = false),
    QWEN("Qwen DashScope (compatible mode)", "https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-plus"),
    DOUBAO("Doubao / Volcengine Ark", "https://ark.cn-beijing.volces.com/api/v3", "doubao-1-5-pro-32k-250115"),
    OLLAMA("Local: Ollama", "http://localhost:11434/v1", "qwen2.5:7b", visionSupported = false, toolCallSupported = false),
    LLAMACPP("Local: llama.cpp server", "http://localhost:8080/v1", "local", visionSupported = false, toolCallSupported = false),
    LMSTUDIO("Local: LM Studio", "http://localhost:1234/v1", "local", visionSupported = false, toolCallSupported = false),
}

@HiltViewModel
class ProvidersViewModel @Inject constructor(
    private val dao: ProviderProfileDao,
    private val keystore: KeystoreSecretBox,
    private val llmProvider: LlmProvider,
) : ViewModel() {

    private val _state = MutableStateFlow(ProvidersUiState())
    val state: StateFlow<ProvidersUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            dao.observeAll().collect { profiles ->
                _state.update { it.copy(profiles = profiles) }
            }
        }
    }

    fun updateForm(newState: ProviderFormState) {
        _state.update { it.copy(formState = newState, testResult = null) }
    }

    fun applyPreset(preset: ProviderPreset) {
        _state.update {
            it.copy(
                formState = it.formState.copy(
                    name = preset.displayName.substringBefore(" (").substringBefore(":").trim(),
                    baseUrl = preset.baseUrl,
                    model = preset.defaultModel,
                    visionSupported = preset.visionSupported,
                    toolCallSupported = preset.toolCallSupported,
                ),
                testResult = null,
            )
        }
    }

    fun saveProfile() {
        val fs = state.value.formState
        if (fs.name.isBlank() || fs.baseUrl.isBlank() || fs.apiKey.isBlank() || fs.model.isBlank()) return
        viewModelScope.launch {
            val cipher = keystore.encrypt(fs.apiKey)
            dao.insert(ProviderProfileEntity(
                name = fs.name,
                providerKind = "openai",
                baseUrl = fs.baseUrl.trimEnd('/'),
                apiKeyCipher = cipher,
                model = fs.model,
                visionSupported = fs.visionSupported,
                toolCallSupported = fs.toolCallSupported,
                isDefault = state.value.profiles.isEmpty(),
            ))
            // Clear the form
            _state.update { it.copy(formState = ProviderFormState(), testResult = null) }
        }
    }

    fun setDefault(id: Long) = viewModelScope.launch { dao.setDefault(id) }
    fun delete(id: Long) = viewModelScope.launch {
        val p = state.value.profiles.firstOrNull { it.id == id } ?: return@launch
        dao.delete(p)
    }

    fun testConnection() {
        val fs = state.value.formState
        if (fs.baseUrl.isBlank() || fs.apiKey.isBlank() || fs.model.isBlank()) return
        _state.update { it.copy(testResult = TestResult.Running) }
        viewModelScope.launch {
            val ok = try {
                llmProvider.testConnection(fs.baseUrl.trimEnd('/'), fs.apiKey, fs.model)
            } catch (_: Throwable) { false }
            _state.update {
                it.copy(testResult = if (ok) TestResult.Success else TestResult.Failed("Could not connect. Check URL, key, and model."))
            }
        }
    }
}
