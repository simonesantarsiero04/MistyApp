package com.example.mistyapp2.repository

import com.example.mistyapp2.MistyConstants
import com.example.mistyapp2.bluetooth.*
import com.example.mistyapp2.command.*
import com.example.mistyapp2.model.*
import com.example.mistyapp2.network.*
import com.example.mistyapp2.ui.state.*

import android.util.Log
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.resume

class MistyRepositoryImpl(
    private val mistyRobotManager: MistyRobotManager,
    private val sensorManager: MistySensorManager = MistySensorManager()
) : MistyRepository {

    private var restClient: MistyRestClient? = null
    private var currentIp: String = ""
    @Volatile private var lastStreamStopTime: Long = 0L

    private data class SkillResponse(
        @SerializedName("name")        val name: String?,
        @SerializedName("uniqueId")    val uniqueId: String?,
        @SerializedName("description") val description: String?
    )

    private data class BatteryResponse(
        @SerializedName("chargePercent") val chargePercent: Float?
    )

    private data class DeviceInfoResponse(
        @SerializedName("robotVersion") val robotVersion: String?,
        @SerializedName("serialNumber") val serialNumber: String?
    )

    private data class TakePictureResponse(
        @SerializedName("base64")      val base64: String?,
        @SerializedName("contentType") val contentType: String?,
        @SerializedName("name")        val name: String?
    )

    // -------------------------------------------------------------------------
    // BLE
    // -------------------------------------------------------------------------

    override fun connect(address: String): Flow<MistyConnectionState> = callbackFlow {
        trySend(MistyConnectionState.Connecting)

        var connected = false
        for (attempt in 1..MistyConstants.BLE_CONNECT_MAX_ATTEMPTS) {
            val success = try {
                withTimeout(MistyConstants.BLE_CONNECT_TIMEOUT_MS) {
                    suspendCancellableCoroutine { cont ->
                        mistyRobotManager.connetti(address) { result ->
                            if (cont.isActive) cont.resume(result)
                        }
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.w("MistyRepository", "Tentativo BLE $attempt/${MistyConstants.BLE_CONNECT_MAX_ATTEMPTS}: timeout")
                false
            }

            if (success) {
                connected = true
                trySend(MistyConnectionState.BluetoothConnected)
                break
            }

            if (attempt < MistyConstants.BLE_CONNECT_MAX_ATTEMPTS) {
                Log.d("MistyRepository", "Tentativo BLE $attempt/${MistyConstants.BLE_CONNECT_MAX_ATTEMPTS} fallito, riprovo...")
                mistyRobotManager.disconnetti()
                delay(MistyConstants.BLE_CONNECT_RETRY_DELAY_MS)
                trySend(MistyConnectionState.Connecting)
            }
        }

        if (!connected) {
            trySend(MistyConnectionState.Disconnected)
            close()
        }

        awaitClose { mistyRobotManager.disconnetti() }
    }

    override suspend fun getIpAddress(): Result<Pair<String, String>> = try {
        withTimeout(MistyConstants.IP_REQUEST_TIMEOUT_MS) {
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
        Result.failure(Exception("Timeout: impossibile ottenere l''IP da Misty"))
    }

    override fun setIpAddress(ip: String) {
        currentIp = ip
        restClient = MistyRestClient(ip)
    }

    @OptIn(FlowPreview::class)
    override suspend fun getWifiNetworks(): Result<List<String>> = try {
        val networks = withTimeout(MistyConstants.WIFI_TIMEOUT_MS) {
            callbackFlow {
                mistyRobotManager.richiediRetiWiFi { list -> trySend(list) }
                awaitClose { }
            }
            .debounce(MistyConstants.BLE_CONNECT_RETRY_DELAY_MS)
            .first()
        }
        Result.success(networks)
    } catch (e: TimeoutCancellationException) {
        Result.failure(Exception("Timeout: scansione Wi-Fi non completata"))
    } catch (e: Exception) {
        Result.failure(Exception("Errore scansione Wi-Fi: ${e.message}", e))
    }

    override suspend fun connectToWifi(ssid: String, password: String): Result<Unit> = try {
        withTimeout(MistyConstants.WIFI_TIMEOUT_MS) {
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

    override fun close() {
        mistyRobotManager.close()
        restClient = null
        currentIp  = ""
        sensorManager.shutdown()
    }

    // -------------------------------------------------------------------------
    // REST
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
            Pair(it.serialNumber ?: "N/A", it.robotVersion ?: "N/A")
        }
    }

    override suspend fun takeRGBPhoto(fileName: String): Result<ByteArray> {
        val client = restClient
            ?: return Result.failure(Exception("IP di Misty non ancora disponibile"))
        return client.execute<TakePictureResponse>(TakeRGBPhotoCommand(fileName)).mapCatching { response ->
            java.util.Base64.getDecoder().decode(response.base64 ?: "")
        }
    }

    // -------------------------------------------------------------------------
    // WebSocket
    // -------------------------------------------------------------------------

    override fun startVideoStream(): Flow<VideoFrame> = channelFlow {
        val client = restClient ?: run {
            send(VideoFrame.StreamError("IP di Misty non ancora disponibile"))
            return@channelFlow
        }

        val cooldownRemaining = MistyConstants.STREAM_COOLDOWN_MS - (System.currentTimeMillis() - lastStreamStopTime)
        if (cooldownRemaining > 0) delay(cooldownRemaining)

        client.execute<Unit>(StopVideoStreamCommand)
        delay(MistyConstants.STREAM_START_DELAY_MS)

        val startResult = client.execute<Boolean>(StartVideoStreamCommand(port = MistyConstants.STREAM_PORT))
        if (startResult.isFailure) {
            val errMsg = startResult.exceptionOrNull()?.message ?: ""
            if (!errMsg.contains("500")) {
                send(VideoFrame.StreamError(errMsg.ifBlank { "Errore avvio stream" }))
                return@channelFlow
            }
        }
        val wsUrl = "ws://$currentIp:${MistyConstants.STREAM_PORT}"

        try {
            val portReady = withContext(Dispatchers.IO) {
                val deadline = System.currentTimeMillis() + MistyConstants.WIFI_TIMEOUT_MS
                var open = false
                while (!open && System.currentTimeMillis() < deadline) {
                    delay(MistyConstants.STREAM_START_DELAY_MS)
                    open = try {
                        java.net.Socket().use { s ->
                            s.connect(java.net.InetSocketAddress(currentIp, MistyConstants.STREAM_PORT), 300)
                        }
                        true
                    } catch (e: Exception) { false }
                }
                open
            }

            if (!portReady) {
                send(VideoFrame.StreamError("Porta $currentIp:${MistyConstants.STREAM_PORT} non raggiungibile"))
                return@channelFlow
            }

            sensorManager.openVideoWebSocket(wsUrl).collect { send(it) }
        } finally {
            withContext(NonCancellable) {
                restClient?.execute<Unit>(StopVideoStreamCommand)
                lastStreamStopTime = System.currentTimeMillis()
            }
        }
    }

    @OptIn(FlowPreview::class)
    override fun startSensorStream(): Flow<SensorData> =
        sensorManager.openSensorWebSocket(currentIp)
            .retryWhen { _, attempt ->
                if (attempt < MistyConstants.SENSOR_RECONNECT_MAX_ATTEMPTS) {
                    Log.d("MistyRepository", "Sensori: connessione persa, tentativo ${attempt + 1}/${MistyConstants.SENSOR_RECONNECT_MAX_ATTEMPTS}")
                    delay(MistyConstants.SENSOR_RECONNECT_BASE_DELAY_MS * (attempt + 1))
                    true
                } else false
            }
            .catch { e -> emit(SensorData.StreamError(e.message ?: "Connessione sensori persa")) }
}