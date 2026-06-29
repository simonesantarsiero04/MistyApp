package com.example.mistyapp2.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.mistyapp2.MistyConstants
import kotlinx.coroutines.delay
import java.util.UUID

@SuppressLint("MissingPermission")
class AndroidMistyBluetoothConnection(private val context: Context) : MistyBluetoothConnection {
    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val adapter = bluetoothManager.adapter
    private var bluetoothGatt: BluetoothGatt? = null
    private val SERVICE_UUID = UUID.fromString("1562C132-3A0D-4F39-9E67-A9A632E8D6AA")
    private val READ_CHAR_UUID = UUID.fromString("418F52AB-10C6-42A6-9590-58CCCB818F64")
    private val WRITE_CHAR_UUID = UUID.fromString("3EE51024-7FDD-4D37-95AA-0A4B0E2D4F34")
    private var readCharacteristic: BluetoothGattCharacteristic? = null
    private var writeCharacteristic: BluetoothGattCharacteristic? = null
    private val handler = Handler(Looper.getMainLooper())
    private var isPolling = false
    private var bufferDatiRicevuti = ByteArray(0)
    private var onMessageReceivedCallback: ((Int, ByteArray) -> Unit)? = null
    @Volatile
    private var writePending = false

    override fun connect(
        deviceAddress: String,
        onConnectionStateChange: (Boolean) -> Unit,
        onMessageReceived: (Int, ByteArray) -> Unit
    ) {
        this.onMessageReceivedCallback = onMessageReceived
        val device: BluetoothDevice = adapter?.getRemoteDevice(deviceAddress) ?: return

        bluetoothGatt = device.connectGatt(context, false, object : BluetoothGattCallback() {

            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    Log.d("BluetoothConnection", "GATT Connesso! Richiedo MTU espanso a ${MistyConstants.BLE_MTU_SIZE} byte...")
                    gatt.requestMtu(MistyConstants.BLE_MTU_SIZE)
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    onConnectionStateChange(false)
                    gatt.close()
                }
            }

            override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    Log.d("BluetoothConnection", "MTU espanso con successo a: $mtu byte. Cerco i servizi...")
                } else {
                    Log.d("BluetoothConnection", "Espansione MTU fallita, procedo comunque...")
                }
                gatt.discoverServices()
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    val service = gatt.getService(SERVICE_UUID)
                    readCharacteristic = service?.getCharacteristic(READ_CHAR_UUID)
                    writeCharacteristic = service?.getCharacteristic(WRITE_CHAR_UUID)

                    if (readCharacteristic != null && writeCharacteristic != null) {
                        Log.d("BluetoothConnection", "Canali trovati. Configuro il Descriptor per la stabilità...")

                        gatt.setCharacteristicNotification(readCharacteristic, true)
                        val descriptor = readCharacteristic?.getDescriptor(UUID.fromString("00002902-0000-1000-8000-00805f9b34fb"))
                        if (descriptor != null) {
                            descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                            gatt.writeDescriptor(descriptor)
                        }

                        onConnectionStateChange(true)
                    } else {
                        Log.e("BluetoothConnection", "Errore: Canali non trovati.")
                        onConnectionStateChange(false)
                    }
                }
            }

            override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
                writePending = false

                if (status == BluetoothGatt.GATT_SUCCESS) {
                    if (!isPolling) {
                        isPolling = true
                        handler.postDelayed({ leggidati(gatt) }, MistyConstants.BLE_POLL_DELAY_MS)
                    }
                }
            }

            @Suppress("DEPRECATION")
            override fun onCharacteristicRead(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS && characteristic.uuid == READ_CHAR_UUID) {
                    elaboraLettura(value, gatt)
                } else {
                    if (isPolling) handler.postDelayed({ leggidati(gatt) }, MistyConstants.BLE_POLL_DELAY_MS)
                }
            }
        })
    }

    override suspend fun inviaComando(comando: ByteArray) {
        val gatt   = bluetoothGatt       ?: return
        val wChar  = writeCharacteristic ?: return

        var pacchettoInviato = false
        var tentativi = 0
        var timeout = 0
        while (writePending && timeout < MistyConstants.BLE_WRITE_WAIT_ITERATIONS) {
            delay(MistyConstants.BLE_WRITE_WAIT_MS)
            timeout++
        }

        writePending = true

        // Tentiamo di inviare. Se il buffer di Android è pieno, insistiamo
        while (!pacchettoInviato && tentativi < MistyConstants.BLE_WRITE_MAX_RETRIES) {

            val risultato = gatt.writeCharacteristic(
                wChar,
                comando,
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            )

            // Il pacchetto è stato accettato solo se il risultato è 0 (SUCCESS)
            pacchettoInviato = (risultato == android.bluetooth.BluetoothStatusCodes.SUCCESS)

            if (!pacchettoInviato) {
                Log.w("BluetoothConnection", "Traffico Bluetooth! Buffer pieno, riprovo...")
                delay(MistyConstants.BLE_WRITE_WAIT_MS)
                tentativi++
            } else {
                Log.d("BluetoothConnection", "Pacchetto accettato dalla coda Bluetooth.")
            }
        }

        if (!pacchettoInviato) {
            Log.e("BluetoothConnection", "Errore critico: Impossibile inviare il pacchetto.")
            writePending = false
        }
    }

    private fun leggidati(gatt: BluetoothGatt) {
        if (readCharacteristic != null && isPolling) {
            @Suppress("DEPRECATION")
            val success = gatt.readCharacteristic(readCharacteristic)
            if (!success) {
                if (isPolling) handler.postDelayed({ leggidati(gatt) }, MistyConstants.BLE_POLL_DELAY_MS)
            }
        }
    }

    private fun elaboraLettura(dati: ByteArray, gatt: BluetoothGatt) {
        if (dati.isEmpty() || dati.size < 3) {
            if (isPolling) handler.postDelayed({ leggidati(gatt) }, MistyConstants.BLE_POLL_DELAY_MS)
            return
        }

        val commandId = (dati[0].toUByte().toInt() shl 8) or dati[1].toUByte().toInt()
        val messageType = dati[2].toInt()

        when (messageType) {
            0 -> { // NoData
                if (commandId == 9) {
                    Log.d("BluetoothConnection", "Misty ha finito la lista Wi-Fi. Fermo il polling.")
                    isPolling = false
                } else if (commandId == 1) {
                    onMessageReceivedCallback?.invoke(commandId, byteArrayOf(0, 0, 0, 0))
                    isPolling = false
                } else {
                    if (isPolling) handler.postDelayed({ leggidati(gatt) }, MistyConstants.BLE_POLL_DELAY_MS)
                }
            }
            1 -> { // Metadata
                bufferDatiRicevuti = ByteArray(0)
                if (isPolling) handler.postDelayed({ leggidati(gatt) }, MistyConstants.BLE_POLL_DELAY_MS)
            }
            2 -> { // Data
                bufferDatiRicevuti += dati.copyOfRange(3, dati.size)

                if (commandId == 8) {
                    onMessageReceivedCallback?.invoke(commandId, bufferDatiRicevuti)
                    bufferDatiRicevuti = ByteArray(0)
                    isPolling = false
                } else {
                    if (isPolling) handler.postDelayed({ leggidati(gatt) }, MistyConstants.BLE_POLL_DELAY_MS)
                }
            }
            3 -> { // End
                bufferDatiRicevuti += dati.copyOfRange(3, dati.size)
                onMessageReceivedCallback?.invoke(commandId, bufferDatiRicevuti)
                bufferDatiRicevuti = ByteArray(0)

                // Se abbiamo ricevuto l'IP (1) o la conferma WiFi (8), abbiamo finito! Spegniamo!
                if (commandId == 1 || commandId == 8) {
                    isPolling = false
                } else {
                    if (isPolling) handler.postDelayed({ leggidati(gatt) }, MistyConstants.BLE_POLL_DELAY_MS)
                }
            }
            else -> if (isPolling) handler.postDelayed({ leggidati(gatt) }, MistyConstants.BLE_POLL_DELAY_MS)
        }
    }

    override fun disconnect() {
        bluetoothGatt?.disconnect()
        bluetoothGatt?.close()
        bluetoothGatt = null
        isPolling = false
        writePending = false
        handler.removeCallbacksAndMessages(null)
    }
}