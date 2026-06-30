package com.agni.agent.ui.screens.running

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.agni.agent.core.agent.AgentEngine
import com.agni.agent.core.agent.AgentEvent
import com.agni.agent.core.runtime.RuntimeState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class RunningViewModel @Inject constructor(
    private val agentEngine: AgentEngine,
) : ViewModel() {

    private val _events = MutableStateFlow<List<AgentEvent>>(emptyList())
    val events: StateFlow<List<AgentEvent>> = _events.asStateFlow()

    // Bound to the foreground service's state via a static holder — for now we infer from events
    private val _runtimeState = MutableStateFlow<RuntimeState>(RuntimeState.Idle)
    val runtimeState: StateFlow<RuntimeState> = _runtimeState.asStateFlow()

    init {
        viewModelScope.launch {
            agentEngine.events.collect { ev ->
                _events.value = _events.value + ev
                when (ev) {
                    is AgentEvent.TaskStarted -> _runtimeState.value = RuntimeState.Running(ev.taskId, ev.taskPrompt)
                    is AgentEvent.Finished -> _runtimeState.value = if (ev.success) RuntimeState.Completed(ev.taskId, ev.result) else RuntimeState.Error(ev.error ?: "Failed")
                    else -> {}
                }
            }
        }
    }

    fun clear() {
        _events.value = emptyList()
        _runtimeState.value = RuntimeState.Idle
    }
}
