package com.example.mistyapp2.bluetooth

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class MistyRobotManager(private val bluetoothConnection: MistyBluetoothConnection) {

    private val commandSender = MistyCommandSender(bluetoothConnection)
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private var onIpFoundCallback: ((String, String) -> Unit)? = null
    private var onWifiListReceivedCallback: ((List<String>) -> Unit)? = null
    private var onWifiConnectionResultCallback: ((Boolean) -> Unit)? = null
    private val retiWiFiTrovate = mutableListOf<String>()

    fun connetti(deviceAddress: String, onConnectionStateChange: (Boolean) -> Unit) {
        bluetoothConnection.connect(
            deviceAddress = deviceAddress,
            onConnectionStateChange = onConnectionStateChange,
            onMessageReceived = { commandId, payload ->
                gestisciRisposta(commandId, payload)
            }
        )
    }

    fun richiediIndirizzoIp(onIpFound: (String, String) -> Unit) {
        this.onIpFoundCallback = onIpFound
        val comando = byteArrayOf(0x00, 0x01, 0x00)
        scope.launch { bluetoothConnection.inviaComando(comando) }
    }

    fun richiediRetiWiFi(onWifiListReceived: (List<String>) -> Unit) {
        this.onWifiListReceivedCallback = onWifiListReceived
        retiWiFiTrovate.clear()
        val comando = byteArrayOf(0x00, 0x09, 0x00)
        scope.launch { bluetoothConnection.inviaComando(comando) }
    }

    private fun gestisciRisposta(commandId: Int, payload: ByteArray) {
        when (commandId) {
            1 -> {
                if (payload.size >= 4) {
                    val ip = "${payload[0].toUByte()}.${payload[1].toUByte()}.${payload[2].toUByte()}.${payload[3].toUByte()}"
                    var rete = "Nessuna Rete"
                    if (payload.size > 5) {
                        rete = String(payload.copyOfRange(5, payload.size), Charsets.UTF_8)
                    }
                    onIpFoundCallback?.invoke(ip, rete)
                } else {
                    onIpFoundCallback?.invoke("0.0.0.0", "Nessuna Rete")
                }
            }
            8 -> {
                val success = payload.isNotEmpty() && payload[0].toInt() == 1
                Log.d("MistyRobotManager", "Misty ha risposto al Wi-Fi. Successo: $success")
                onWifiConnectionResultCallback?.invoke(success)
            }
            9 -> {
                if (payload.size > 2) {
                    val nomeRete = String(payload.copyOfRange(2, payload.size), Charsets.UTF_8)
                    if (nomeRete.isNotBlank() && !retiWiFiTrovate.contains(nomeRete)) {
                        retiWiFiTrovate.add(nomeRete)
                        onWifiListReceivedCallback?.invoke(retiWiFiTrovate.toList())
                    }
                }
            }
        }
    }

    fun connettiAWifi(ssid: String, password: String, onResult: (Boolean) -> Unit) {
        this.onWifiConnectionResultCallback = onResult
        // 0x00 (null byte) is the official Misty BLE separator between SSID and password
        val payloadBytes = ssid.toByteArray(Charsets.UTF_8) +
                byteArrayOf(0x00.toByte()) +
                password.toByteArray(Charsets.UTF_8)
        commandSender.inviaComandoComplesso(8, payloadBytes)
    }

    fun disconnetti() {
        bluetoothConnection.disconnect()
    }

    fun close() {
        disconnetti()
        scope.cancel()
        commandSender.close()
    }
}
