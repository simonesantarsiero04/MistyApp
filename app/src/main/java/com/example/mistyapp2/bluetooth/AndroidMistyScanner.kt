package com.example.mistyapp2.bluetooth

import com.example.mistyapp2.model.MistyDevice

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.util.Log

@SuppressLint("MissingPermission")
class AndroidMistyScanner(context: Context) : MistyScanner {
    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val bluetoothAdapter = bluetoothManager.adapter
    private val scanner = bluetoothAdapter?.bluetoothLeScanner
    private var scanCallback: ScanCallback? = null

    override fun startScanning(onDeviceFound: (MistyDevice) -> Unit) {
        if (scanner == null) {
            Log.e("MistyScanner", "Bluetooth not available")
            return
        }

        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        scanCallback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                super.onScanResult(callbackType, result)

                val device = result.device
                val deviceName = device.name ?: ""

                // Filter: name length 5 and it's all digits
                val isMisty = deviceName.length == 5 && deviceName.all { it.isDigit() }

                if (isMisty) {
                    Log.d("MistyScanner", "FOUND MISTY ROBOT: $deviceName")

                    val mistyDevice = MistyDevice(
                        name = deviceName,
                        address = device.address
                    )

                    onDeviceFound(mistyDevice)
                }
            }
        }

        Log.d("MistyScanner", "Start scanning")
        scanner.startScan(null, settings, scanCallback)
    }

    override fun stopScanning() {
        if (scanCallback != null && scanner != null) {
            Log.d("MistyScanner", "Stop scanning")
            scanner.stopScan(scanCallback)
            scanCallback = null
        }
    }
}