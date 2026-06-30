package com.agni.agent.di

import android.content.Context
import com.agni.agent.core.security.KeystoreSecretBox
import com.agni.agent.core.storage.AppDatabase
import com.agni.agent.core.storage.ProviderProfileDao
import com.agni.agent.core.storage.TaskDao
import com.agni.agent.core.storage.MemoryDao
import com.agni.agent.core.storage.UsageDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideAppDatabase(@ApplicationContext context: Context): AppDatabase =
        AppDatabase.build(context)

    @Provides
    fun provideProviderProfileDao(db: AppDatabase): ProviderProfileDao = db.providerProfileDao()

    @Provides
    fun provideTaskDao(db: AppDatabase): TaskDao = db.taskDao()

    @Provides
    fun provideMemoryDao(db: AppDatabase): MemoryDao = db.memoryDao()

    @Provides
    fun provideUsageDao(db: AppDatabase): UsageDao = db.usageDao()

    @Provides
    @Singleton
    fun provideKeystoreSecretBox(@ApplicationContext context: Context): KeystoreSecretBox =
        KeystoreSecretBox(context)
}
