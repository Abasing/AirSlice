package com.abasing.airslice.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-wide pointer to the port this phone's own host is listening on.
 *
 * GuestActivity is deliberately Hilt-free, so it cannot observe
 * ServerRepository.activePort; the foreground service publishes the bound port
 * here the moment the HTTP engine is up and clears it on every stop path. The
 * guest screen collects it to offer a "My host — this device" preview that
 * browses our own share exactly like a guest would.
 */
object ActiveServerPort {

    private val _port = MutableStateFlow<Int?>(null)

    /** Null when this device is not currently hosting. */
    val port: StateFlow<Int?> = _port.asStateFlow()

    fun set(value: Int) {
        _port.value = value
    }

    fun clear() {
        _port.value = null
    }
}
