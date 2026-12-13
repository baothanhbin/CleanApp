package com.example.basekotlin.di

import com.example.basekotlin.data.optimizer.MediaCompressor
import com.google.gson.Gson
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object OptimizerModule {

    @Provides
    @Singleton
    fun provideMediaCompressor(): MediaCompressor = MediaCompressor

    @Provides
    @Singleton
    fun provideGson(): Gson = Gson()
}
