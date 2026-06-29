package com.example.mistyapp2

object MistyConstants {

    // BLE write — inviaComando busy-wait e retry
    const val BLE_WRITE_WAIT_MS         = 50L
    const val BLE_WRITE_WAIT_ITERATIONS = 100
    const val BLE_WRITE_MAX_RETRIES     = 6
    const val BLE_POLL_DELAY_MS         = 250L
    const val BLE_MTU_SIZE              = 512

    // BLE frame send — delay ufficiale Misty tra pacchetti multi-frame
    const val BLE_FRAME_DELAY_MS        = 100L

    // BLE connection retry
    const val BLE_CONNECT_MAX_ATTEMPTS  = 3
    const val BLE_CONNECT_TIMEOUT_MS    = 10_000L
    const val BLE_CONNECT_RETRY_DELAY_MS = 2_000L

    // Stop command retry
    const val STOP_RETRY_MAX_ATTEMPTS   = 5
    const val STOP_RETRY_DELAY_MS       = 100L

    // Drive throttle
    const val DRIVE_SAMPLE_INTERVAL_MS  = 50L

    // Sensor WebSocket reconnect
    const val SENSOR_RECONNECT_MAX_ATTEMPTS  = 3
    const val SENSOR_RECONNECT_BASE_DELAY_MS = 2_000L

    // Video stream
    const val STREAM_PORT               = 5678
    const val VIDEO_ROTATION            = 90
    const val STREAM_COOLDOWN_MS        = 3_000L
    const val STREAM_START_DELAY_MS     = 500L

    // IP / WiFi timeouts
    const val IP_REQUEST_TIMEOUT_MS     = 10_000L
    const val WIFI_TIMEOUT_MS           = 15_000L
    const val IP_POLLING_INITIAL_DELAY_MS = 3_000L
    const val IP_POLLING_INTERVAL_MS    = 5_000L
    const val IP_POLLING_MAX_ATTEMPTS   = 5

    // Picture sequence timing
    const val CAMERA_SHUTTER_DELAY_MS   = 1_200L
}
