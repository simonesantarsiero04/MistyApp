package com.example.mistyapp2.repository

import com.example.mistyapp2.command.MistyCommand
import com.example.mistyapp2.model.MistyAction
import com.example.mistyapp2.model.MistySkill
import com.example.mistyapp2.network.SensorData
import com.example.mistyapp2.network.VideoFrame
import com.example.mistyapp2.ui.state.MistyConnectionState

// Pattern: Repository (architetturale) — astrae le sorgenti dati BLE e REST
// dietro un'unica interfaccia, disaccoppiando ViewModel da MistyRobotManager e MistyRestClient

import kotlinx.coroutines.flow.Flow

interface MistyRepository {

    // --- BLE ---

    // Restituisce un Flow freddo: emette Connecting â†’ BluetoothConnected oppure Disconnected
    fun connect(address: String): Flow<MistyConnectionState>

    // Invia il comando BLE di richiesta IP.
    // Ritorna Pair(ipAddress, networkName); ip = "0.0.0.0" se Misty non ha Wi-Fi
    suspend fun getIpAddress(): Result<Pair<String, String>>

    // Avvia la scansione Wi-Fi via BLE e restituisce la lista reti trovate
    suspend fun getWifiNetworks(): Result<List<String>>

    // Invia le credenziali Wi-Fi a Misty via BLE
    suspend fun connectToWifi(ssid: String, password: String): Result<Unit>

    fun disconnect()

    // Inizializzazione diretta del REST client con IP noto (usato da ControlActivity)
    fun setIpAddress(ip: String)

    // --- REST (richiede che getIpAddress() o setIpAddress() sia stato chiamato) ---

    suspend fun sendCommand(command: MistyCommand): Result<Unit>
    suspend fun getSkills(): Result<List<MistySkill>>
    suspend fun getImages(): Result<List<String>>
    suspend fun getBatteryLevel(): Result<Float>
    // Restituisce Pair(serialNumber, robotVersion)
    suspend fun getDeviceInfo(): Result<Pair<String, String>>
    // Scatta foto e restituisce i byte JPEG (decodificati dal Base64 della risposta)
    suspend fun takePictureBase64(fileName: String): Result<ByteArray>
    // Scarica un'immagine esistente da Misty come byte JPEG
    suspend fun downloadImageBase64(fileName: String): Result<ByteArray>
    // Scatta foto RGB con la camera di Misty e restituisce i byte JPEG
    suspend fun takeRGBPhoto(fileName: String): Result<ByteArray>
    // Recupera le azioni predefinite di Misty
    suspend fun getActions(): Result<List<MistyAction>>

    // --- WebSocket (Flow freddi: la cancellazione della raccolta chiude la connessione) ---

    // Invia POST /api/videostreaming/start, poi apre il WebSocket binario e emette frame JPEG.
    // Annullare la raccolta invia POST /api/videostreaming/stop e chiude il WebSocket.
    fun startVideoStream(): Flow<VideoFrame>

    // Apre il WebSocket /pubsub e si iscrive a BumpSensor e TouchSensor.
    // Annullare la raccolta chiude il WebSocket.
    fun startSensorStream(): Flow<SensorData>

    // Rilascia tutte le risorse non-BLE (OkHttpClient thread pool).
    // Chiamato solo da MistyViewModel.onCleared() — non usato per disconnessioni normali.
    fun close()
}
