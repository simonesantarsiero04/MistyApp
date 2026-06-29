package com.example.mistyapp2.bluetooth

interface MistyBluetoothConnection {
    fun connect(
        deviceAddress: String,
        onConnectionStateChange: (Boolean) -> Unit,
        onMessageReceived: (Int, ByteArray) -> Unit // (ID Comando, Dati Uniti)
    )
    suspend fun inviaComando(comando: ByteArray)
    fun disconnect()
}