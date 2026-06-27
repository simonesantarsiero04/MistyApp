package com.example.mistyapp2.repository

import com.example.mistyapp2.bluetooth.*
import com.example.mistyapp2.command.*
import com.example.mistyapp2.model.*
import com.example.mistyapp2.network.*
import com.example.mistyapp2.ui.state.*

// Pattern: Repository (architetturale) — implementazione concreta che orchestra
// MistyRobotManager (BLE), MistyRestClient (REST) e MistySensorManager (WebSocket)

import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.resume

class MistyRepositoryImpl(
    private val mistyRobotManager: MistyRobotManager,
    private val sensorManager: MistySensorManager = MistySensorManager()
) : MistyRepository {

    // Creato lazily una volta scoperto l'IP via BLE in getIpAddress()
    private var restClient: MistyRestClient? = null
    // Conserviamo l'IP per costruire gli URL WebSocket
    private var currentIp: String = ""
    // Timestamp dell'ultimo stop dello stream; garantisce il cooldown minimo prima del riavvio
    @Volatile private var lastStreamStopTime: Long = 0L

    // -------------------------------------------------------------------------
    // Modelli privati per la deserializzazione Gson delle risposte REST di Misty
    // -------------------------------------------------------------------------

    private data class SkillResponse(
        @SerializedName("name")        val name: String?,
        @SerializedName("uniqueId")    val uniqueId: String?,
        @SerializedName("description") val description: String?
    )

    private data class BatteryResponse(
        @SerializedName("chargePercent") val chargePercent: Float?
    )

    private data class ImageResponse(
        @SerializedName("name") val name: String?
    )

    private data class DeviceInfoResponse(
        @SerializedName("robotVersion") val robotVersion: String?,
        @SerializedName("serialNumber") val serialNumber: String?
    )

    private data class TakePictureResponse(
        @SerializedName("base64")       val base64: String?,
        @SerializedName("contentType")  val contentType: String?,
        @SerializedName("name")         val name: String?
    )

    private data class ActionResponse(
        @SerializedName("id")       val id: String?,
        @SerializedName("targetId") val targetId: String?,
        @SerializedName("name")     val name: String?,
        @SerializedName("label")    val label: String?
    )

    // -------------------------------------------------------------------------
    // BLE
    // -------------------------------------------------------------------------

    override fun connect(address: String): Flow<MistyConnectionState> = callbackFlow {
        trySend(MistyConnectionState.Connecting)
        mistyRobotManager.connetti(address) { connected ->
            if (connected) {
                trySend(MistyConnectionState.BluetoothConnected)
            } else {
                trySend(MistyConnectionState.Disconnected)
                close()
            }
        }
        // Cleanup: se il collector annulla la raccolta (es. activity distrutta),
        // chiudiamo la connessione BLE per liberare le risorse GATT
        awaitClose { mistyRobotManager.disconnetti() }
    }

    override suspend fun getIpAddress(): Result<Pair<String, String>> = try {
        withTimeout(10_000L) {
            suspendCancellableCoroutine { cont ->
                mistyRobotManager.richiediIndirizzoIp { ip, network ->
                    if (ip != "0.0.0.0" && ip.isNotBlank()) {
                        currentIp = ip
                        restClient = MistyRestClient(ip)
                        cont.resume(Result.success(Pair(ip, network)))
                    } else {
                        cont.resume(Result.success(Pair("0.0.0.0", "")))
                    }
                }
            }
        }
    } catch (e: TimeoutCancellationException) {
        Result.failure(Exception("Timeout: impossibile ottenere l'IP da Misty"))
    }

    override fun setIpAddress(ip: String) {
        currentIp = ip
        restClient = MistyRestClient(ip)
    }

    override suspend fun getWifiNetworks(): Result<List<String>> = try {
        // debounce(2s): restituisce la lista solo dopo 2 secondi dall'ultimo aggiornamento,
        // replicando la logica di timer già presente in MistyRobotManager
        val networks = withTimeout(15_000L) {
            callbackFlow {
                mistyRobotManager.richiediRetiWiFi { list -> trySend(list) }
                awaitClose { }
            }
            .debounce(2_000L)
            .first()
        }
        Result.success(networks)
    } catch (e: TimeoutCancellationException) {
        Result.failure(Exception("Timeout: scansione Wi-Fi non completata"))
    } catch (e: Exception) {
        Result.failure(Exception("Errore scansione Wi-Fi: ${e.message}", e))
    }

    override suspend fun connectToWifi(ssid: String, password: String): Result<Unit> = try {
        withTimeout(15_000L) {
            suspendCancellableCoroutine { cont ->
                mistyRobotManager.connettiAWifi(ssid, password) { success ->
                    if (success) {
                        cont.resume(Result.success(Unit))
                    } else {
                        cont.resume(Result.failure(Exception("Connessione Wi-Fi fallita")))
                    }
                }
            }
        }
    } catch (e: TimeoutCancellationException) {
        Result.failure(Exception("Timeout: Misty non ha risposto alla richiesta Wi-Fi"))
    }

    override fun disconnect() {
        mistyRobotManager.disconnetti()
        restClient = null
        currentIp  = ""
    }

    // Rilascia il thread pool di OkHttp. Chiamato solo da onCleared() del ViewModel.
    override fun close() {
        disconnect()
        sensorManager.shutdown()
    }

    // -------------------------------------------------------------------------
    // REST — ogni metodo controlla che restClient sia pronto (IP già scoperto)
    // -------------------------------------------------------------------------

    override suspend fun sendCommand(command: MistyCommand): Result<Unit> {
        val client = restClient
            ?: return Result.failure(Exception("IP di Misty non ancora disponibile"))
        return client.execute(command)
    }

    override suspend fun getSkills(): Result<List<MistySkill>> {
        val client = restClient
            ?: return Result.failure(Exception("IP di Misty non ancora disponibile"))
        return client.execute<Array<SkillResponse>>(GetSkillsQuery).map { array ->
            array.mapNotNull { r ->
                if (r.name != null && r.uniqueId != null)
                    MistySkill(name = r.name, uniqueId = r.uniqueId, description = r.description)
                else null
            }
        }
    }

    override suspend fun getImages(): Result<List<String>> {
        val client = restClient
            ?: return Result.failure(Exception("IP di Misty non ancora disponibile"))
        return client.execute<Array<ImageResponse>>(GetImagesQuery).map { array ->
            array.mapNotNull { it.name }
        }
    }

    override suspend fun getBatteryLevel(): Result<Float> {
        val client = restClient
            ?: return Result.failure(Exception("IP di Misty non ancora disponibile"))
        return client.execute<BatteryResponse>(GetBatteryQuery).map {
            it.chargePercent ?: 0f
        }
    }

    override suspend fun getDeviceInfo(): Result<Pair<String, String>> {
        val client = restClient
            ?: return Result.failure(Exception("IP di Misty non ancora disponibile"))
        return client.execute<DeviceInfoResponse>(GetDeviceInfoQuery).map {
            Pair(it.serialNumber ?: "—", it.robotVersion ?: "—")
        }
    }

    override suspend fun takePictureBase64(fileName: String): Result<ByteArray> {
        val client = restClient
            ?: return Result.failure(Exception("IP di Misty non ancora disponibile"))
        return client.execute<TakePictureResponse>(TakePictureBase64Query(fileName)).mapCatching { response ->
            java.util.Base64.getDecoder().decode(response.base64 ?: "")
        }
    }

    override suspend fun downloadImageBase64(fileName: String): Result<ByteArray> {
        val client = restClient
            ?: return Result.failure(Exception("IP di Misty non ancora disponibile"))
        return client.execute<TakePictureResponse>(GetImageBase64Query(fileName)).mapCatching { response ->
            java.util.Base64.getDecoder().decode(response.base64 ?: "")
        }
    }

    override suspend fun takeRGBPhoto(fileName: String): Result<ByteArray> {
        val client = restClient
            ?: return Result.failure(Exception("IP di Misty non ancora disponibile"))
        return client.execute<TakePictureResponse>(TakeRGBPhotoCommand(fileName)).mapCatching { response ->
            java.util.Base64.getDecoder().decode(response.base64 ?: "")
        }
    }

    override suspend fun getActions(): Result<List<MistyAction>> {
        val client = restClient
            ?: return Result.failure(Exception("IP di Misty non ancora disponibile"))
        return client.execute<Array<ActionResponse>>(GetActionsQuery).map { array ->
            array.mapNotNull { r ->
                val name = r.name ?: r.id ?: return@mapNotNull null
                val label = r.label ?: name.split(" ").joinToString(" ") { w ->
                    w.replaceFirstChar { it.uppercase() }
                }
                MistyAction(name = name, label = label)
            }
        }
    }

    // -------------------------------------------------------------------------
    // WebSocket — Flow freddi gestiti da MistySensorManager
    // -------------------------------------------------------------------------

    // Invia prima il POST /api/videostreaming/start, poi delega a MistySensorManager il WebSocket.
    // Al termine della raccolta (cancellazione o errore) invia POST /api/videostreaming/stop.
    override fun startVideoStream(): Flow<VideoFrame> = channelFlow {
        val client = restClient ?: run {
            send(VideoFrame.StreamError("IP di Misty non ancora disponibile"))
            return@channelFlow
        }

        // Cooldown: aspetta che siano trascorsi almeno 3s dall'ultimo stop prima di riavviare
        val cooldownRemaining = 3_000L - (System.currentTimeMillis() - lastStreamStopTime)
        if (cooldownRemaining > 0) delay(cooldownRemaining)

        // Ferma un eventuale stream residuo prima di avviarne uno nuovo
        client.execute<Unit>(StopVideoStreamCommand)
        delay(500L)

        val startResult = client.execute<Boolean>(StartVideoStreamCommand(port = MistySensorManager.STREAM_PORT))
        if (startResult.isFailure) {
            val errMsg = startResult.exceptionOrNull()?.message ?: ""
            // HTTP 500 da Misty può indicare che lo stream è già attivo; in quel caso proviamo comunque
            if (!errMsg.contains("500")) {
                send(VideoFrame.StreamError(errMsg.ifBlank { "Errore avvio stream" }))
                return@channelFlow
            }
        }
        val wsUrl = "ws://$currentIp:${MistySensorManager.STREAM_PORT}"

        try {
            // Misty apre il server WebSocket in modo asincrono dopo la risposta HTTP.
            // Fare polling sulla porta TCP ogni 500ms finché non è raggiungibile (max 15s).
            val portReady = withContext(Dispatchers.IO) {
                val deadline = System.currentTimeMillis() + 15_000L
                var open = false
                while (!open && System.currentTimeMillis() < deadline) {
                    delay(500L)
                    open = try {
                        java.net.Socket().use { s ->
                            s.connect(java.net.InetSocketAddress(currentIp, MistySensorManager.STREAM_PORT), 300)
                        }
                        true
                    } catch (e: Exception) { false }
                }
                open
            }

            if (!portReady) {
                send(VideoFrame.StreamError("Porta $currentIp:${MistySensorManager.STREAM_PORT} non raggiungibile"))
                return@channelFlow
            }

            sensorManager.openVideoWebSocket(wsUrl).collect { send(it) }
        } finally {
            // NonCancellable garantisce l'esecuzione del REST stop anche durante la cancellazione
            withContext(NonCancellable) {
                restClient?.execute<Unit>(StopVideoStreamCommand)
                lastStreamStopTime = System.currentTimeMillis()
            }
        }
    }

    override fun startSensorStream(): Flow<SensorData> =
        sensorManager.openSensorWebSocket(currentIp)
}
