package com.anasdev.airslice.di

import com.anasdev.airslice.data.repository.NetworkRepositoryImpl
import com.anasdev.airslice.data.repository.ServerRepositoryImpl
import com.anasdev.airslice.data.repository.SessionRepositoryImpl
import com.anasdev.airslice.data.repository.SettingsRepositoryImpl
import com.anasdev.airslice.domain.repository.NetworkRepository
import com.anasdev.airslice.domain.repository.ServerRepository
import com.anasdev.airslice.domain.repository.SessionRepository
import com.anasdev.airslice.domain.repository.SettingsRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindServerRepository(
        impl: ServerRepositoryImpl
    ): ServerRepository

    @Binds
    @Singleton
    abstract fun bindNetworkRepository(
        impl: NetworkRepositoryImpl
    ): NetworkRepository

    @Binds
    @Singleton
    abstract fun bindSessionRepository(
        impl: SessionRepositoryImpl
    ): SessionRepository

    @Binds
    @Singleton
    abstract fun bindSettingsRepository(
        impl: SettingsRepositoryImpl
    ): SettingsRepository
}
