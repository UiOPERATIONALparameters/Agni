package com.agni.agent.ui.screens.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.agni.agent.core.storage.TaskDao
import com.agni.agent.core.storage.UsageDao
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class HistoryViewModel @Inject constructor(
    taskDao: TaskDao,
    usageDao: UsageDao,
) : ViewModel() {

    val tasks = taskDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val tokensIn: StateFlow<Long> = usageDao.observeTotalTokensIn()
        .map { it ?: 0L }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0L)

    val tokensOut: StateFlow<Long> = usageDao.observeTotalTokensOut()
        .map { it ?: 0L }
        .stateIn(viewModelScope, SharingStarted.Eagerly, 0L)
}
