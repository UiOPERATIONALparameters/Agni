package com.agni.agent.core.storage

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "usage")
data class UsageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val providerProfileId: Long,
    val taskId: Long? = null,
    val tokensIn: Long,
    val tokensOut: Long,
    val model: String,
    val timestamp: Long = System.currentTimeMillis(),
)
