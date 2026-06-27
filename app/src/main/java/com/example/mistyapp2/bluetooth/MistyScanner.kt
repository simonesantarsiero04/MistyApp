package com.example.mistyapp2.bluetooth

import com.example.mistyapp2.model.MistyDevice

interface MistyScanner {
    // Avvia la scansione e usa una "callback" (una funzione) per avvisarci quando trova un robot
    fun startScanning(onDeviceFound: (MistyDevice) -> Unit)

    // Ferma la scansione per risparmiare batteria
    fun stopScanning()
}