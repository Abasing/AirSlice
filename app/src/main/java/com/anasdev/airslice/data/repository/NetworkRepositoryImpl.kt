package com.anasdev.airslice.data.repository

import com.anasdev.airslice.data.NetworkInfoProvider
import com.anasdev.airslice.domain.model.NetworkState
import com.anasdev.airslice.domain.repository.NetworkRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NetworkRepositoryImpl @Inject constructor(
    private val networkInfoProvider: NetworkInfoProvider
) : NetworkRepository {

    override fun getNetworkState(overridePort: Int?): NetworkState {
        return networkInfoProvider.getNetworkState(overridePort)
    }

    override fun observeNetworkState(): Flow<NetworkState> {
        return networkInfoProvider.observeNetworkState()
    }

    override fun refreshNetworkState() {
        // No-op or trigger network state emission
    }
}
