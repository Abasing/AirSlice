package com.abasing.airslice.di

import com.abasing.airslice.data.repository.NetworkRepositoryImpl
import com.abasing.airslice.data.repository.ServerRepositoryImpl
import com.abasing.airslice.data.repository.SessionRepositoryImpl
import com.abasing.airslice.data.DeviceDirectory
import com.abasing.airslice.data.repository.SettingsRepositoryImpl
import com.abasing.airslice.domain.repository.NetworkRepository
import com.abasing.airslice.domain.repository.ServerRepository
import com.abasing.airslice.domain.repository.SessionRepository
import com.abasing.airslice.data.DeviceAuditSink
import com.abasing.airslice.domain.repository.SettingsRepository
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

    @Binds
    @Singleton
    abstract fun bindDeviceAuditSink(
        impl: DeviceDirectory
    ): DeviceAuditSink
}
