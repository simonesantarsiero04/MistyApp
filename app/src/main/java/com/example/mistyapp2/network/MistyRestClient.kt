package com.example.mistyapp2.network

import com.example.mistyapp2.command.*

// Pattern: Facade — nasconde OkHttp, costruzione URL, serializzazione JSON
// e gestione errori HTTP dietro un'unica chiamata execute<T>(command)

import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class MistyRestClient(private val ipAddress: String) {

    private val gson = Gson()

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()

    /**
     * Esegue un MistyCommand e deserializza il campo "result" della risposta JSON nel tipo T.
     * Usa Unit come T per comandi che non restituiscono dati significativi (es. DriveCommand).
     */
    suspend inline fun <reified T> execute(command: MistyCommand): Result<T> =
        executeInternal(command, T::class == Unit::class, T::class.java)

    // @PublishedApi rende la funzione accessibile dalla inline ma non dall'esterno del modulo
    @PublishedApi
    internal suspend fun <T> executeInternal(
        command: MistyCommand,
        isUnit: Boolean,
        type: Class<T>
    ): Result<T> = withContext(Dispatchers.IO) {
        try {
            val url = buildUrl(command)
            val request = buildRequest(command, url)
            val response = httpClient.newCall(request).execute()

            if (!response.isSuccessful) {
                return@withContext Result.failure(
                    Exception("HTTP ${response.code}: ${response.message}")
                )
            }

            // Per comandi fire-and-forget (Unit) non serve deserializzare
            if (isUnit) {
                @Suppress("UNCHECKED_CAST")
                return@withContext Result.success(Unit as T)
            }

            val bodyString = response.body?.string()
                ?: return@withContext Result.failure(Exception("Risposta vuota da Misty"))

            // Misty wrappa sempre le risposte in { "result": ..., "status": "Success" }
            val jsonObject = gson.fromJson(bodyString, JsonObject::class.java)
            val resultElement = jsonObject?.get("result")

            if (resultElement == null || resultElement.isJsonNull) {
                @Suppress("UNCHECKED_CAST")
                Result.success(Unit as T)
            } else {
                val deserialized = gson.fromJson(resultElement, type)
                Result.success(deserialized)
            }
        } catch (e: Exception) {
            Result.failure(Exception("Errore comunicazione con Misty: ${e.message}", e))
        }
    }

    // Per GET: aggiunge i parametri di toBody() come query string (?K=V&...)
    // Per POST: li usa come corpo JSON
    private fun buildUrl(command: MistyCommand): String {
        val base = "http://$ipAddress/${command.endpoint}"
        if (command.method == HttpMethod.GET) {
            val params = command.toBody()
            if (params.isEmpty()) return base
            val query = params.entries.joinToString("&") { (k, v) ->
                "${k.encode()}=${v.toString().encode()}"
            }
            return "$base?$query"
        }
        return base
    }

    private fun buildRequest(command: MistyCommand, url: String): Request =
        when (command.method) {
            HttpMethod.GET -> Request.Builder().url(url).get().build()
            HttpMethod.POST -> {
                val json = gson.toJson(command.toBody())
                val body = json.toRequestBody("application/json; charset=utf-8".toMediaType())
                Request.Builder().url(url).post(body).build()
            }
            HttpMethod.DELETE -> {
                val json = gson.toJson(command.toBody())
                val body = json.toRequestBody("application/json; charset=utf-8".toMediaType())
                Request.Builder().url(url).delete(body).build()
            }
        }

    private fun String.encode(): String =
        java.net.URLEncoder.encode(this, "UTF-8")
}
