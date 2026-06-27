package com.example.mistyapp2.network

// Pattern: Strategy — incapsula tutti i WebSocket di Misty (stream video e sensori)
// nascondendo completamente OkHttp al di fuori di questa classe.
// Il ciclo di vita di ogni connessione è controllato dalla raccolta del Flow:
// iniziare la raccolta apre il WebSocket, annullare la raccolta lo chiude.

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.util.concurrent.TimeUnit

sealed class VideoFrame {
    // Un singolo frame JPEG decodificato dal WebSocket binario di Misty
    data class Frame(val bitmap: Bitmap) : VideoFrame()
    // Il WebSocket si è chiuso per un errore
    data class StreamError(val message: String) : VideoFrame()
}

sealed class SensorData {
    data class BumpEvent(val sensorId: String, val isContacted: Boolean) : SensorData()
    data class TouchEvent(val sensorPosition: String, val isContacted: Boolean) : SensorData()
    data class StreamError(val message: String) : SensorData()
}

class MistySensorManager {

    companion object {
        const val STREAM_PORT = 5678
        private const val TAG = "MistySensorManager"
    }

    private val gson = Gson()

    // Unico OkHttpClient condiviso: riusa il thread pool per stream video e sensori
    private val httpClient = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    // Flow freddo: ogni raccolta apre un nuovo WebSocket binario e emette frame JPEG.
    // La cancellazione della raccolta chiude automaticamente il WebSocket via awaitClose.
    fun openVideoWebSocket(wsUrl: String): Flow<VideoFrame> = callbackFlow {
        val ws = httpClient.newWebSocket(
            Request.Builder().url(wsUrl).build(),
            object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    val arr = bytes.toByteArray()
                    BitmapFactory.decodeByteArray(arr, 0, arr.size)?.let { bmp ->
                        trySend(VideoFrame.Frame(bmp))
                    }
                }
                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    trySend(VideoFrame.StreamError(t.message ?: "WebSocket error"))
                    close()
                }
                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    close()
                }
            }
        )
        awaitClose { ws.close(1000, null) }
    }

    // Flow freddo: ogni raccolta apre il WebSocket /pubsub e si iscrive a BumpSensor e TouchSensor.
    // La cancellazione della raccolta chiude automaticamente il WebSocket via awaitClose.
    fun openSensorWebSocket(ip: String): Flow<SensorData> = callbackFlow {
        val ws = httpClient.newWebSocket(
            Request.Builder().url("ws://$ip/pubsub").build(),
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    webSocket.send("""{"Operation":"subscribe","Type":"BumpSensor","DebounceMs":100,"EventName":"Bump"}""")
                    webSocket.send("""{"Operation":"subscribe","Type":"TouchSensor","DebounceMs":100,"EventName":"Touch"}""")
                }
                override fun onMessage(webSocket: WebSocket, text: String) {
                    parseSensorMessage(text)?.let { trySend(it) }
                }
                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    trySend(SensorData.StreamError(t.message ?: "WebSocket error"))
                    close()
                }
                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    close()
                }
            }
        )
        awaitClose { ws.close(1000, null) }
    }

    private fun parseSensorMessage(text: String): SensorData? {
        return try {
            val json      = gson.fromJson(text, JsonObject::class.java)
            val eventName = json.get("eventName")?.asString ?: return null
            val msg       = json.getAsJsonObject("message") ?: return null
            val contacted = msg.get("isContacted")?.asBoolean ?: false
            when (eventName) {
                "Bump"  -> {
                    val id = msg.get("sensorId")?.asString ?: return null
                    SensorData.BumpEvent(id, contacted)
                }
                "Touch" -> {
                    val pos = msg.get("sensorPosition")?.asString ?: return null
                    SensorData.TouchEvent(pos, contacted)
                }
                else -> null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Errore parsing messaggio sensore", e)
            null
        }
    }

    // Chiamato da MistyRepositoryImpl.close() quando il ViewModel viene distrutto.
    // Rilascia il thread pool interno di OkHttp.
    fun shutdown() {
        httpClient.dispatcher.executorService.shutdown()
    }
}
