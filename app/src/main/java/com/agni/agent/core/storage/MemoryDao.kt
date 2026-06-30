package com.agni.agent.core.storage

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memories WHERE scope = :scope OR scope = 'global' ORDER BY lastUsedAt DESC")
    fun observeForScope(scope: String): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM memories WHERE scope = :scope OR scope = 'global' ORDER BY lastUsedAt DESC")
    suspend fun getForScope(scope: String): List<MemoryEntity>

    @Insert
    suspend fun insert(memory: MemoryEntity): Long

    @Query("UPDATE memories SET lastUsedAt = :ts WHERE id = :id")
    suspend fun touch(id: Long, ts: Long = System.currentTimeMillis())

    @Delete
    suspend fun delete(memory: MemoryEntity)
}
