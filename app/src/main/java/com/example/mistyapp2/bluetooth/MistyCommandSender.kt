package com.example.mistyapp2.bluetooth

import android.util.Log
import kotlin.math.ceil

class MistyCommandSender(private val bluetoothConnection: MistyBluetoothConnection) {

    fun inviaComandoComplesso(commandId: Int, payloadBytes: ByteArray) {
        val maxFrameDataBytes = 17
        val cmdByte1 = ((commandId shr 8) and 0xFF).toByte()
        val cmdByte2 = (commandId and 0xFF).toByte()

        if (payloadBytes.size <= maxFrameDataBytes) {
            val pacchetto = ByteArray(3 + payloadBytes.size)
            pacchetto[0] = cmdByte1
            pacchetto[1] = cmdByte2
            pacchetto[2] = 0x03
            System.arraycopy(payloadBytes, 0, pacchetto, 3, payloadBytes.size)
            bluetoothConnection.inviaComando(pacchetto)
        } else {
            val frameCount = ceil(payloadBytes.size.toDouble() / maxFrameDataBytes).toInt()
            Log.d("MistyCommandSender", "Payload lungo. Divido in $frameCount pacchetti per il comando $commandId.")

            val jsonMetadata = "{}".toByteArray(Charsets.UTF_8)

            val frameCountBytes = ByteArray(4)
            frameCountBytes[0] = ((frameCount shr 24) and 0xFF).toByte()
            frameCountBytes[1] = ((frameCount shr 16) and 0xFF).toByte()
            frameCountBytes[2] = ((frameCount shr 8) and 0xFF).toByte()
            frameCountBytes[3] = (frameCount and 0xFF).toByte()

            val metaPacchetto = ByteArray(3 + 4 + jsonMetadata.size)
            metaPacchetto[0] = cmdByte1
            metaPacchetto[1] = cmdByte2
            metaPacchetto[2] = 0x01 // MessageType.Metadata
            System.arraycopy(frameCountBytes, 0, metaPacchetto, 3, 4)
            System.arraycopy(jsonMetadata, 0, metaPacchetto, 7, jsonMetadata.size)

            Thread {
                bluetoothConnection.inviaComando(metaPacchetto)
                Thread.sleep(100) // Delay ufficiale di Misty

                for (i in 0 until frameCount) {
                    val isEnd = (i == frameCount - 1)
                    val type = if (isEnd) 0x03.toByte() else 0x02.toByte()

                    val startIndex = i * maxFrameDataBytes
                    val endIndex = (startIndex + maxFrameDataBytes).coerceAtMost(payloadBytes.size)
                    val chunk = payloadBytes.copyOfRange(startIndex, endIndex)

                    val chunkPacchetto = ByteArray(3 + chunk.size)
                    chunkPacchetto[0] = cmdByte1
                    chunkPacchetto[1] = cmdByte2
                    chunkPacchetto[2] = type
                    System.arraycopy(chunk, 0, chunkPacchetto, 3, chunk.size)

                    bluetoothConnection.inviaComando(chunkPacchetto)
                    Thread.sleep(100) // Delay ufficiale di Misty
                }
            }.start()
        }
    }
}