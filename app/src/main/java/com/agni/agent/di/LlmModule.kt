package com.agni.agent.di

import com.agni.agent.core.llm.LlmProvider
import com.agni.agent.core.llm.OpenAiCompatProvider
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class LlmModule {

    @Binds
    @Singleton
    abstract fun bindLlmProvider(impl: OpenAiCompatProvider): LlmProvider
}
