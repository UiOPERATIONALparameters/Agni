package com.agni.agent.core.storage

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface UsageDao {
    @Query("SELECT * FROM usage ORDER BY timestamp DESC LIMIT 200")
    fun observeRecent(): Flow<List<UsageEntity>>

    @Query("SELECT SUM(tokensIn) FROM usage")
    fun observeTotalTokensIn(): Flow<Long?>

    @Query("SELECT SUM(tokensOut) FROM usage")
    fun observeTotalTokensOut(): Flow<Long?>

    @Insert
    suspend fun insert(usage: UsageEntity): Long
}
