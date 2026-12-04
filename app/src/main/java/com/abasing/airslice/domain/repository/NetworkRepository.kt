package com.abasing.airslice.domain.repository

import com.abasing.airslice.domain.model.NetworkState
import kotlinx.coroutines.flow.Flow

interface NetworkRepository {
    fun getNetworkState(overridePort: Int? = null): NetworkState
    fun observeNetworkState(): Flow<NetworkState>
    fun refreshNetworkState()
}
