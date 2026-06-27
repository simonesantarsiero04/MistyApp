package com.example.mistyapp2.ui.state

// Pattern: Observer — stati emessi dal Repository e osservati da ViewModel e MainActivity

sealed class MistyConnectionState {
    data object Idle : MistyConnectionState()
    data object Connecting : MistyConnectionState()
    data object BluetoothConnected : MistyConnectionState()
    data class IpFound(val ip: String, val network: String) : MistyConnectionState()
    data object WifiSetupRequired : MistyConnectionState()
    data object Disconnected : MistyConnectionState()
    data class Error(val message: String) : MistyConnectionState()
}
