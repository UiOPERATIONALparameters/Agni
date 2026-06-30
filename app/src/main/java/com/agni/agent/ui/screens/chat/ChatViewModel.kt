package com.agni.agent.ui.screens.chat

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.agni.agent.core.runtime.AgentForegroundService
import com.agni.agent.core.storage.ProviderProfileDao
import com.agni.agent.core.storage.TaskDao
import com.agni.agent.core.storage.TaskEntity
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ChatUiState(
    val accessibilityEnabled: Boolean = false,
    val hasProvider: Boolean = false,
)

@HiltViewModel
class ChatViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val taskDao: TaskDao,
    private val providerDao: ProviderProfileDao,
) : ViewModel() {

    private val _a11y = MutableStateFlow(false)
    private val _openSettings = MutableStateFlow(false)

    val state: StateFlow<ChatUiState> = combine(
        _a11y,
        providerDao.observeAll(),
    ) { a11y, profiles ->
        ChatUiState(
            accessibilityEnabled = a11y,
            hasProvider = profiles.isNotEmpty(),
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ChatUiState())

    val openSettingsFlag: StateFlow<Boolean> = _openSettings.asStateFlow()

    init {
        // Poll accessibility status — there's no public callback for this
        viewModelScope.launch {
            while (true) {
                _a11y.value = com.agni.agent.core.accessibility.ServiceHub.isEnabled()
                kotlinx.coroutines.delay(2000)
            }
        }
    }

    fun startTask(prompt: String) {
        viewModelScope.launch {
            val taskId = taskDao.insert(TaskEntity(userPrompt = prompt, status = "pending"))
            AgentForegroundService.startTask(appContext, taskId, prompt, -1L)
        }
    }

    fun openAccessibilitySettings() {
        _openSettings.value = true
    }

    fun consumeOpenSettingsFlag() {
        _openSettings.value = false
    }
}
