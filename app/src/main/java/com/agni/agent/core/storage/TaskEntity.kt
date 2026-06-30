package com.agni.agent.core.storage

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val userPrompt: String,
    val status: String = "pending",   // pending | running | completed | failed | cancelled
    val providerProfileId: Long? = null,
    val startedAt: Long? = null,
    val finishedAt: Long? = null,
    val stepCount: Int = 0,
    val tokensIn: Long = 0,
    val tokensOut: Long = 0,
    val errorMessage: String? = null,
    val result: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
)
