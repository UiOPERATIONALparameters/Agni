package com.agni.agent.core.storage

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun getById(id: Long): TaskEntity?

    @Query("SELECT * FROM tasks WHERE id = :id")
    fun observeById(id: Long): Flow<TaskEntity?>

    @Insert
    suspend fun insert(task: TaskEntity): Long

    @Update
    suspend fun update(task: TaskEntity)

    @Query("UPDATE tasks SET status = :status, finishedAt = :finishedAt WHERE id = :id")
    suspend fun setStatus(id: Long, status: String, finishedAt: Long? = null)

    @Query("UPDATE tasks SET stepCount = :stepCount, tokensIn = :tokensIn, tokensOut = :tokensOut WHERE id = :id")
    suspend fun updateStats(id: Long, stepCount: Int, tokensIn: Long, tokensOut: Long)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun delete(id: Long)
}
