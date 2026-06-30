package com.agni.agent.core.storage

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface ProviderProfileDao {
    @Query("SELECT * FROM provider_profiles ORDER BY createdAt ASC")
    fun observeAll(): Flow<List<ProviderProfileEntity>>

    @Query("SELECT * FROM provider_profiles ORDER BY createdAt ASC")
    suspend fun getAll(): List<ProviderProfileEntity>

    @Query("SELECT * FROM provider_profiles WHERE id = :id")
    suspend fun getById(id: Long): ProviderProfileEntity?

    @Query("SELECT * FROM provider_profiles WHERE isDefault = 1 LIMIT 1")
    suspend fun getDefault(): ProviderProfileEntity?

    @Insert
    suspend fun insert(profile: ProviderProfileEntity): Long

    @Update
    suspend fun update(profile: ProviderProfileEntity)

    @Delete
    suspend fun delete(profile: ProviderProfileEntity)

    @Query("UPDATE provider_profiles SET isDefault = (id = :id)")
    suspend fun setDefault(id: Long)
}
