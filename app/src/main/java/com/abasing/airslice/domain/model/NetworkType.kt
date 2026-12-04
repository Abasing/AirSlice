package com.abasing.airslice.domain.model

enum class NetworkType(val displayName: String) {
    WIFI("Wi-Fi"),
    HOTSPOT("Hotspot (AP)"),
    USB_TETHERING("USB Tethering"),
    CELLULAR("Cellular Data"),
    ETHERNET("Ethernet"),
    OTHER("Other Network"),
    DISCONNECTED("No Network Connection")
}
